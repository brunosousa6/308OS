package br.os308.shell.vehicle.psa;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Decodificadores CANDIDATOS do PSA-RE AEE2004 (receita R6). Somente replay/captura CAN BRUTA (ID, barramento e DLC
 * conhecidos): NAO recebe quadros "FD..." da caixa Raise (IDs Raise != IDs CAN PSA; GA-06). Sem transporte, sem escrita,
 * sem promocao automatica a VehicleSnapshot/BoardFeed. Nao integrado a NwdCanDecode/SignalBank/TripEstimator/UI.
 *
 * <p>Fonte: {@code vehicle/psa/aee2004ev_signals.json} (PSA-RE, commit 67f7581e..., Apache-2.0). Posicoes do YAML sao
 * "byte.bit" com byte a partir de 1 e ordem de transmissao big endian (tools/psa_re_extract.py::bits_width); no
 * codigo, indice Java = byte do YAML - 1. Todo valor e candidato, nao verificado no carro.
 *
 * <p>Campos que o JSON local lista mas NAO sao decodificados aqui (ficam de fora, sem inventar): 0x161
 * ENGINE_OIL_TEMPERATURE e todo o resto de 0x612/0x161/0x221 (inclusive TRIP_DIST_LEFT, que tem alternativas).
 */
public final class PsaAee2004Candidate {
    private PsaAee2004Candidate() { }

    public static final int ID_612 = 0x612;
    public static final int ID_161 = 0x161;
    public static final int ID_221 = 0x221;
    public static final int DLC_612 = 6;
    public static final int DLC_161 = 7;
    public static final int DLC_221 = 7;

    private static int u8(byte[] b, int i) {
        return b[i] & 0xFF;
    }

    private static int u16be(byte[] b, int i) {
        return (u8(b, i) << 8) | u8(b, i + 1);
    }

    /** HS.IS 0x612 BSI_DATA_3, DLC 6, FUEL_LEVEL 4.7-4.0: byte 4 x 0,5 L; 0xFF invalido. */
    public static Double tankLiters612(byte[] d) {
        if (d == null || d.length != DLC_612) return null;
        int raw = u8(d, 3);
        return raw == 0xFF ? null : Double.valueOf(raw * 0.5);
    }

    /** LS.CONF 0x161 BSI_GAUGES, DLC 7, FILTERED_FUEL_LEVEL 4.7-4.0: byte 4 = 0..100 %; 0xFF/ >100 invalido. */
    public static Double tankPercent161(byte[] d) {
        if (d == null || d.length != DLC_161) return null;
        int raw = u8(d, 3);
        return raw == 0xFF || raw > 100 ? null : Double.valueOf(raw);
    }

    /**
     * LS.CONF 0x221 TRIP_GENERAL_INFOS, DLC 7, TRIP_INSTANT_FUEL_CONSUMPTION 2.7-3.0: u16 BE (bytes 2-3) x 0,1 L/100 km;
     * 0xFFFF invalido, max documentado 30. Respeita CHECK_CONSUMPTION (1.7, mascara 0x80 do byte 1) = consumo invalido.
     */
    public static Double instantL100_221(byte[] d) {
        if (d == null || d.length != DLC_221) return null;
        if ((u8(d, 0) & 0x80) != 0) return null;
        int raw = u16be(d, 1);
        return raw == 0xFFFF || raw > 300 ? null : Double.valueOf(raw * 0.1);
    }

    /** LS.CONF 0x221, AUTONOMY 4.7-5.0: u16 BE (bytes 4-5) x 1 km; 0xFFFF invalido, max 2000; CHECK_AUTONOMY (1.6, 0x40) = invalida. */
    public static Double autonomyKm221(byte[] d) {
        if (d == null || d.length != DLC_221) return null;
        if ((u8(d, 0) & 0x40) != 0) return null;
        int raw = u16be(d, 3);
        return raw == 0xFFFF || raw > 2000 ? null : Double.valueOf(raw);
    }

    /**
     * Decodifica um quadro CAN bruto em evidencias CANDIDATAS (lista vazia se ID desconhecido, DLC errado ou valor
     * invalido). Nunca devolve confirmado: {@code validatedOnVehicle} e sempre false. {@code simulated} deve ser true
     * para fixtures/replays sinteticos.
     */
    public static List<PsaCanEvidence> decodeFrame(int canId, byte[] data, long receivedAtMonoMs, boolean simulated) {
        List<PsaCanEvidence> out = new ArrayList<PsaCanEvidence>(2);
        Double v;
        switch (canId) {
            case ID_612:
                v = tankLiters612(data);
                if (v != null) out.add(new PsaCanEvidence(canId, PsaCanEvidence.BUS_HS_IS, "FUEL_LEVEL", v, "L",
                        receivedAtMonoMs, simulated));
                break;
            case ID_161:
                v = tankPercent161(data);
                if (v != null) out.add(new PsaCanEvidence(canId, PsaCanEvidence.BUS_LS_CONF, "FILTERED_FUEL_LEVEL", v,
                        "%", receivedAtMonoMs, simulated));
                break;
            case ID_221:
                v = instantL100_221(data);
                if (v != null) out.add(new PsaCanEvidence(canId, PsaCanEvidence.BUS_LS_CONF,
                        "TRIP_INSTANT_FUEL_CONSUMPTION", v, "L/100km", receivedAtMonoMs, simulated));
                v = autonomyKm221(data);
                if (v != null) out.add(new PsaCanEvidence(canId, PsaCanEvidence.BUS_LS_CONF, "AUTONOMY", v, "km",
                        receivedAtMonoMs, simulated));
                break;
            default:
                break;
        }
        return Collections.unmodifiableList(out);
    }
}
