package br.os308.shell.vehicle.command;

import br.os308.shell.core.RomFeatures;

import java.util.function.BooleanSupplier;

/**
 * Modo real desligado por padrão. A exceção para consultas TripInfo exige ROM nativeexp, consentimento local e identidade NWD.
 */
public final class RealModeGate {
    private RealModeGate() {}

    /** Flag geral de build. A exceção nativeexp é avaliada em separado. */
    public static final boolean BUILD_ALLOWS_REAL = false;

    /** Permissão local explícita (ex.: chave guardada nas preferências por ação confirmada do usuário). Padrão: negada. */
    public interface LocalPermission {
        boolean explicitlyGranted();
    }

    public static final LocalPermission DENIED = new LocalPermission() {
        @Override public boolean explicitlyGranted() { return false; }
    };

    /**
     * Permissão local da consulta TripInfo: concedida só se a ROM declara {@code raise_trip_query = "pilot"} E o usuário consentiu.
     * Reavaliada a cada pergunta (revogar o consentimento fecha na hora). Sem arquivo da ROM: negada.
     */
    public static LocalPermission tripQueryPermission(final RomFeatures rom, final LocalPermission user) {
        final boolean romAllows = rom != null && "pilot".equals(rom.value(RomFeatures.Feature.RAISE_TRIP_QUERY));
        return new LocalPermission() {
            @Override public boolean explicitlyGranted() { return romAllows && user != null && user.explicitlyGranted(); }
        };
    }

    /** Entrada pública sem String (fronteira do pacote): o chamador informa se ro.308os.rom é a nativeexp. */
    public static LocalPermission nativeExpTripQueryPermission(RomFeatures rom, boolean propIsNativeExp, BooleanSupplier consent,
            VehicleFacts facts) {
        return nativeExpTripQueryPermission(rom, propIsNativeExp && rom != null && RomFeatures.isNativeGocRom(rom.rom) ? rom.rom : null,
                consent, facts);
    }

    static LocalPermission nativeExpTripQueryPermission(RomFeatures rom, String propRom, BooleanSupplier consent,
            VehicleFacts facts) {
        if (rom == null || !rom.enabled(RomFeatures.Feature.RAISE_TRIP_QUERY_REAL) || rom.mismatch(propRom) != null
                || consent == null || facts == null) return DENIED;
        return new NativeExpTripQueryPermission(consent, facts);
    }

    private static final class NativeExpTripQueryPermission implements LocalPermission {
        private final BooleanSupplier consent;
        private final VehicleFacts facts;

        NativeExpTripQueryPermission(BooleanSupplier consent, VehicleFacts facts) {
            this.consent = consent;
            this.facts = facts;
        }

        @Override public boolean explicitlyGranted() {
            try {
                return consent.getAsBoolean() && facts.nwdApkIdentityVerified() == Tri.TRUE;
            } catch (RuntimeException e) {
                return false;
            }
        }
    }

    /**
     * C41/D6: exceção NOMINAL do botão "Atualizar Trip e autonomia" (FD 04 8F 33/34/35). Vale só para o executor do trio: o único
     * caminho real do app é {@link VehicleCommandExecutor#requestTrio()}, que não aceita byte nem comando do chamador; os demais
     * comandos do catálogo não têm maturidade real (ver {@link VehicleCommandCatalog}) nem caminho de execução. Concedida só se a chave
     * de Ajustes está ligada E a identidade do APK da NWD está verificada (TRUE); reavaliada a cada pergunta; erro = negada.
     */
    public static LocalPermission tripButtonPermission(BooleanSupplier switchOn, VehicleFacts facts) {
        if (switchOn == null || facts == null) return DENIED;
        return new TripButtonPermission(switchOn, facts);
    }

    private static final class TripButtonPermission implements LocalPermission {
        private final BooleanSupplier switchOn;
        private final VehicleFacts facts;

        TripButtonPermission(BooleanSupplier switchOn, VehicleFacts facts) {
            this.switchOn = switchOn;
            this.facts = facts;
        }

        @Override public boolean explicitlyGranted() {
            try {
                return switchOn.getAsBoolean() && facts.nwdApkIdentityVerified() == Tri.TRUE;
            } catch (RuntimeException e) {
                return false;
            }
        }
    }

    static boolean open(boolean buildFlag, LocalPermission p) {
        return (buildFlag || p instanceof NativeExpTripQueryPermission || p instanceof TripButtonPermission)
                && p != null && p.explicitlyGranted();
    }
}
