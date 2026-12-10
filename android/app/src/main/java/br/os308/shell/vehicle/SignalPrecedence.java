package br.os308.shell.vehicle;

import java.util.Collection;

import br.os308.shell.vehicle.SignalEvidence.OriginClass;

/**
 * R8: precedencia POR SINAL (nao por transporte). Funcao pura, sem estado e sem E/S; NAO esta ligada a nenhuma fonte do app
 * (o BoardModel segue com a selecao atual; esta classe e o contrato testado para a proxima ligacao, quando houver captura real).
 *
 * <p>Regras:
 * <ol>
 *   <li>Sem politica para o sinal, ou nenhuma evidencia elegivel: {@link Choice#NONE} (valor null, nunca 0).</li>
 *   <li>OEM_CAN, OEM_RAISE e ECU_PROPRIETARY so sao elegiveis com {@code vehicleConfirmed=true}. O candidato PSA
 *       ({@link SignalEvidence#fromPsaCandidate}) nunca e confirmado, logo nunca vence.</li>
 *   <li>Nao mistura real com simulado: so entram evidencias com {@code simulated == simulatedMode}.</li>
 *   <li>Estado pelo relogio monotonico da propria evidencia, com os prazos do {@link SignalBank.Level} da politica:
 *       idade &lt;= limite = LIVE; ate limite + {@link SignalBank#STALE_HOLD_MS} = STALE (so se a politica permitir mostrar
 *       vencido); alem disso a evidencia e descartada.</li>
 *   <li>Uma evidencia LIVE de fonte de menor prioridade vence uma STALE de maior prioridade (vencido nunca passa por ao vivo).</li>
 *   <li>ESTIMATED e MANUAL (premissa/digitado) so valem nos sinais cuja politica os lista e nunca envelhecem: sao
 *       "valores permanentes", sempre marcados {@link Choice#estimated}/{@link Choice#manual}.</li>
 * </ol>
 */
public final class SignalPrecedence {
    private SignalPrecedence() { }

    public static final String SPEED = "speed_kmh", RPM = "rpm", MAP = "map_kpa", IAT = "intake_temp_c", TANK = "fuel_level_pct",
            ETHANOL = "ethanol_pct";

    private static final OriginClass[] SPEED_ORDER = {OriginClass.OEM_CAN, OriginClass.OBD_MODE01};
    private static final OriginClass[] OBD_FIRST = {OriginClass.OBD_MODE01, OriginClass.OEM_CAN};
    private static final OriginClass[] TANK_ORDER = {OriginClass.OEM_CAN, OriginClass.OBD_MODE01};
    private static final OriginClass[] ETHANOL_ORDER = {OriginClass.OBD_MODE01, OriginClass.ECU_PROPRIETARY, OriginClass.MANUAL,
            OriginClass.ESTIMATED};
    private static final OriginClass[] NO_ORDER = {};

    /** Ordem de preferencia das classes de origem para o sinal; vazio = sem politica (fail-closed). */
    public static OriginClass[] order(String signalId) {
        if (signalId == null) return NO_ORDER;
        switch (signalId) {
            case SPEED: return SPEED_ORDER;            // CAN validado e fresco complementa; sem ele, OBD
            case RPM: case MAP: case IAT: return OBD_FIRST;   // valores atuais do OBD primeiro
            case TANK: return TANK_ORDER;              // CAN so com barramento bruto validado; nunca estimado/manual
            case ETHANOL: return ETHANOL_ORDER;        // leitura (PID 52 / ECU confirmada), depois premissa
            default: return NO_ORDER;
        }
    }

    /** Nivel de validade (prazo de "ao vivo") do sinal, o mesmo do SignalBank/ObdScheduler. */
    public static SignalBank.Level level(String signalId) {
        if (signalId == null) return SignalBank.Level.SLOW;
        switch (signalId) {
            case SPEED: case RPM: case MAP: return SignalBank.Level.FAST;
            case IAT: return SignalBank.Level.MEDIUM;
            default: return SignalBank.Level.SLOW;
        }
    }

    /** Pode mostrar o ultimo valor VENCIDO (com idade e estado DESATUALIZADO)? Nunca para velocidade/giro/MAP/IAT. */
    public static boolean staleAllowed(String signalId) {
        return TANK.equals(signalId) || ETHANOL.equals(signalId);
    }

    /** ESTIMATED/MANUAL: premissa permanente, nao medicao; nao envelhece. */
    private static boolean standing(OriginClass c) {
        return c == OriginClass.ESTIMATED || c == OriginClass.MANUAL;
    }

    private static boolean needsConfirmation(OriginClass c) {
        return c == OriginClass.OEM_CAN || c == OriginClass.OEM_RAISE || c == OriginClass.ECU_PROPRIETARY;
    }

    /** Resultado da escolha. {@code evidence == null} = sem leitura valida ("—"). */
    public static final class Choice {
        public static final Choice NONE = new Choice(null, SignalBank.State.UNAVAILABLE);

        public final SignalEvidence evidence;
        public final SignalBank.State state;

        Choice(SignalEvidence evidence, SignalBank.State state) {
            this.evidence = evidence;
            this.state = state;
        }

        public boolean present() { return evidence != null; }

        /** Valor para exibir/usar: null sem leitura (nunca 0). Vencido (STALE) tambem devolve o valor: confira {@link #live()}. */
        public Double value() { return evidence == null ? null : evidence.value; }

        /** Valor SO se estiver ao vivo (ou for premissa permanente); para consumo/viagem use este. */
        public Double liveValue() { return live() ? evidence.value : null; }

        public boolean live() { return evidence != null && state == SignalBank.State.LIVE; }

        public boolean stale() { return evidence != null && state == SignalBank.State.STALE; }

        public boolean estimated() { return evidence != null && evidence.originClass == OriginClass.ESTIMATED; }

        public boolean manual() { return evidence != null && evidence.originClass == OriginClass.MANUAL; }

        public boolean simulated() { return evidence != null && evidence.simulated; }

        /** Esta leitura pode alimentar uma VIAGEM REAL? Nao se for simulada ou sem leitura viva do carro (estimativa nao e leitura). */
        public boolean mayFeedRealTrip() {
            return live() && !evidence.simulated && SignalEvidence.readFromVehicle(evidence.originClass);
        }
    }

    /**
     * Escolhe a evidencia do sinal. {@code simulatedMode}: false = so evidencias reais; true = so simuladas (nunca mistura).
     * Candidatos nulos, de outro sinal, de classe fora da politica ou nao confirmados sao ignorados.
     */
    public static Choice select(String signalId, Collection<SignalEvidence> candidates, boolean simulatedMode) {
        OriginClass[] order = order(signalId);
        if (order.length == 0 || candidates == null || candidates.isEmpty()) return Choice.NONE;
        SignalBank.Level level = level(signalId);
        long liveLimit = level.limitMs, staleLimit = level.limitMs + SignalBank.STALE_HOLD_MS;
        SignalEvidence staleBest = null;
        for (OriginClass cls : order) {
            SignalEvidence liveBest = null, staleOfCls = null;
            for (SignalEvidence e : candidates) {
                if (e == null || e.originClass != cls || !signalId.equals(e.signalId) || e.simulated != simulatedMode) continue;
                if (needsConfirmation(cls) && !e.vehicleConfirmed) continue;
                if (standing(cls)) {                      // premissa permanente: sempre "valida", mais recente primeiro
                    if (liveBest == null || e.receivedMonoMs > liveBest.receivedMonoMs) liveBest = e;
                    continue;
                }
                if (e.ageMs <= liveLimit) {
                    if (liveBest == null || e.ageMs < liveBest.ageMs) liveBest = e;
                } else if (e.ageMs <= staleLimit) {
                    if (staleOfCls == null || e.ageMs < staleOfCls.ageMs) staleOfCls = e;
                }
            }
            if (liveBest != null) return new Choice(liveBest, SignalBank.State.LIVE);
            if (staleBest == null && staleOfCls != null) staleBest = staleOfCls;   // a de maior prioridade entre as vencidas
        }
        if (staleBest != null && staleAllowed(signalId)) return new Choice(staleBest, SignalBank.State.STALE);
        return Choice.NONE;
    }
}
