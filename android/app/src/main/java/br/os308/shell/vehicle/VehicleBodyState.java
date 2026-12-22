package br.os308.shell.vehicle;

import java.util.Arrays;

/**
 * Estado imutável da carroceria para o renderer ({@code widget/VehicleInteractiveView}) e para o
 * {@link VehicleAlertController}. Java puro (testável em JVM), somente leitura (ADR-004).
 *
 * Regra de honestidade: cada abertura, luz e setor de sensor tem um valor UNKNOWN. Ausência de dado
 * nunca significa "fechado", "apagado" ou "sem obstáculo". Para aberturas, o valor só vale quando a
 * qualidade é {@link Quality#OK}; STALE/UNAVAILABLE/NO_DATA tornam o estado efetivo desconhecido.
 * Nada aqui é protocolo NWD/CAN: o mapeamento de fontes reais para este objeto é feito pelo provider.
 */
public final class VehicleBodyState {

    /** Aberturas. Mapeamento esquerda/direita: Peugeot 308 brasileiro é LHD (motorista = frente esquerda). */
    public enum Opening {
        FRONT_LEFT("doors.front_left", "Porta do motorista", "aberta"),
        FRONT_RIGHT("doors.front_right", "Porta do passageiro", "aberta"),
        REAR_LEFT("doors.rear_left", "Porta traseira esquerda", "aberta"),
        REAR_RIGHT("doors.rear_right", "Porta traseira direita", "aberta"),
        TRUNK("doors.trunk", "Tampa traseira", "aberta"),
        HOOD("doors.hood", "Capô", "aberto");

        /** Id do sinal no contrato vehicle-api (usado em stale/unavailable/noData do snapshot). */
        public final String signalId;
        public final String label;
        private final String openWord;

        Opening(String signalId, String label, String openWord) {
            this.signalId = signalId;
            this.label = label;
            this.openWord = openWord;
        }

        public int bit() { return 1 << ordinal(); }

        public boolean isDoor() { return this != TRUNK && this != HOOD; }

        public boolean isLeft() { return this == FRONT_LEFT || this == REAR_LEFT; }

        /** "Porta do motorista aberta" / "Capô aberto". */
        public String openTitle() { return label + " " + openWord; }
    }

    public enum Status { OPEN, CLOSED, UNKNOWN }

    /** Qualidade do dado: só OK é confiável. */
    public enum Quality { OK, STALE, UNAVAILABLE, NO_DATA }

    public enum Light {
        HEADLIGHTS, TURN_LEFT, TURN_RIGHT, BRAKE, REVERSE
    }

    public enum OnOff { ON, OFF, UNKNOWN }

    /** Setores do sensor de estacionamento: 4 frontais e 4 traseiros, da esquerda para a direita (frente para cima). */
    public enum Sector {
        FRONT_1, FRONT_2, FRONT_3, FRONT_4, REAR_1, REAR_2, REAR_3, REAR_4;

        public boolean isFront() { return ordinal() < 4; }
    }

    /**
     * Nível de proximidade (não metros, salvo fonte validada). UNKNOWN = sem dado (nunca "livre");
     * NONE = a fonte afirma explicitamente que não há obstáculo no setor.
     */
    public enum Level { UNKNOWN, NONE, FAR, MID, NEAR, CRITICAL }

    public static final int N_OPEN = Opening.values().length;
    public static final int N_LIGHT = Light.values().length;
    public static final int N_SECTOR = Sector.values().length;
    public static final int ALL_OPENINGS_MASK = (1 << N_OPEN) - 1;

    private static final Opening[] OPENINGS = Opening.values();

    private final Status[] status;
    private final Quality[] quality;
    private final OnOff[] lights;
    private final Level[] sensors;
    private final OnOff doorNotice;
    public final long timestampMs;
    public final String source;
    public final boolean simulated;

    private VehicleBodyState(Status[] st, Quality[] q, OnOff[] l, Level[] s, OnOff notice, long ts, String src, boolean sim) {
        status = st;
        quality = q;
        lights = l;
        sensors = s;
        doorNotice = notice;
        timestampMs = ts;
        source = src;
        simulated = sim;
    }

    public Status status(Opening o) { return status[o.ordinal()]; }

    public Quality quality(Opening o) { return quality[o.ordinal()]; }

    /** Estado efetivo: só confiável com qualidade OK; do contrário UNKNOWN. */
    public Status effective(Opening o) {
        return quality[o.ordinal()] == Quality.OK ? status[o.ordinal()] : Status.UNKNOWN;
    }

    public OnOff light(Light l) { return lights[l.ordinal()]; }

    public Level sensor(Sector s) { return sensors[s.ordinal()]; }

    /**
     * Aviso de portas da NWD (nwd_can): ON = a NWD exibe o aviso de alguma abertura (qual: desconhecida); OFF = sem aviso
     * (NÃO é "tudo fechado"); UNKNOWN = sem dado. Não altera as seis aberturas, que continuam UNKNOWN nessa fonte.
     */
    public OnOff doorNotice() { return doorNotice; }

    /** Máscara de aberturas efetivamente OPEN (qualidade OK). */
    public int openMask() {
        int m = 0;
        for (Opening o : OPENINGS) if (effective(o) == Status.OPEN) m |= o.bit();
        return m;
    }

    /** Máscara de aberturas sem estado confiável. */
    public int unknownMask() {
        int m = 0;
        for (Opening o : OPENINGS) if (effective(o) == Status.UNKNOWN) m |= o.bit();
        return m;
    }

    /**
     * Aberturas que a fonte PODE confirmar: todas, exceto o capô quando a fonte o declara indisponível
     * (qualidade UNAVAILABLE, p.ex. nwd_can: a caixa HiWorld não preenche o capô, ADR-007). Só o capô é dispensável, e só
     * com UNAVAILABLE explícito: fonte inteira ausente (as seis UNAVAILABLE) continua sem poder confirmar as cinco portas.
     */
    public int confirmableMask() {
        return quality[Opening.HOOD.ordinal()] == Quality.UNAVAILABLE ? ALL_OPENINGS_MASK & ~Opening.HOOD.bit() : ALL_OPENINGS_MASK;
    }

    /**
     * Verdadeiro somente se TODAS as aberturas confirmáveis ({@link #confirmableMask()}: as seis, ou as cinco sem o capô
     * quando a fonte o declara indisponível) estão confirmadas fechadas por dado atual (desconhecido impede).
     */
    public boolean allClosedConfirmed() {
        int m = confirmableMask();
        for (Opening o : OPENINGS) if ((m & o.bit()) != 0 && effective(o) != Status.CLOSED) return false;
        return true;
    }

    /** O capô é monitorado por esta fonte? Falso quando a fonte o declara indisponível (mesma regra de {@link #confirmableMask()}). */
    public boolean hoodMonitored() { return (confirmableMask() & Opening.HOOD.bit()) != 0; }

    /**
     * Texto de "tudo fechado" HONESTO. Com as seis aberturas confirmáveis: "Aberturas fechadas" / "Aberturas verificadas".
     * Com o capô não monitorado (nwd_can/HiWorld): nunca afirma o capô. Só chamar com {@link #allClosedConfirmed()}.
     * {@code verified}: usa o verbo "verificadas" (popup global) em vez de "fechadas" (início).
     */
    public static String closedLabel(boolean hoodMonitored, boolean verified) {
        if (hoodMonitored) return verified ? "Aberturas verificadas" : "Aberturas fechadas";
        return verified ? "Portas e porta-malas verificados (capô não monitorado)"
                : "Portas e porta-malas fechados (capô não monitorado)";
    }

    /** Título curto (cabe em 1 linha a 18sp em 1024x600): o capô fica na nota {@link #closedNote(boolean)}. */
    public static String unknownTitleShort(boolean all) {
        return all ? "Portas: sem dados" : "Portas: parcial";   // 18 sp em 1024x600: "Aberturas: sem dados" era cortado
    }

    public static String closedTitleShort(boolean hoodMonitored) {
        return hoodMonitored ? "Aberturas fechadas" : "Portas e mala: ok";   // 18 sp ao lado do aviso dos faróis: o texto longo era cortado
    }

    /** Nota que acompanha o título curto; vazia quando o capô é monitorado. Vai ANTES de outro texto na linha (truncamento). */
    public static String closedNote(boolean hoodMonitored) { return hoodMonitored ? "" : "Capô não monitorado"; }

    public boolean anyStale() {
        for (Quality q : quality) if (q == Quality.STALE) return true;
        return false;
    }

    public boolean anySensorKnown() {
        for (Level l : sensors) if (l != Level.UNKNOWN) return true;
        return false;
    }

    /** Estado totalmente desconhecido (nenhuma fonte). */
    public static VehicleBodyState unknown() { return builder().build(); }

    /**
     * Converte o snapshot do veículo. Boolean nulo = UNKNOWN; ids em stale/unavailable/noData reduzem a
     * qualidade; ALL_SIGNALS (fonte inteira muda) torna tudo NO_DATA. Faróis vêm de lights.headlights;
     * a luz de freio fica UNKNOWN; a ré vem de reverse (broadcast da NWD) e ausente/stale = UNKNOWN; setas e sensores vêm de lights.turn_* e parking.* quando válidos (o snapshot não traz freio/ré; não se infere luz de ré
     * a partir da marcha: isso seria apenas "provável", e não vira dado aqui).
     */
    public static VehicleBodyState fromSnapshot(VehicleSnapshot s) {
        Builder b = builder().timestamp(s.timestampMs).source(s.source).simulated(s.simulated);
        boolean all = s.noData.contains(VehicleSnapshot.ALL_SIGNALS);
        Boolean[] v = {s.doors.frontLeft, s.doors.frontRight, s.doors.rearLeft, s.doors.rearRight, s.doors.trunk, s.doors.hood};
        for (Opening o : OPENINGS) {
            Boolean val = v[o.ordinal()];
            Quality q = Quality.OK;
            if (all || s.noData.contains(o.signalId)) q = Quality.NO_DATA;
            else if (s.unavailable.contains(o.signalId)) q = Quality.UNAVAILABLE;
            else if (s.stale.contains(o.signalId)) q = Quality.STALE;
            else if (val == null) q = Quality.NO_DATA;
            b.opening(o, val == null || q != Quality.OK ? Status.UNKNOWN : (val ? Status.OPEN : Status.CLOSED), q);
        }
        lightFrom(b, s, all, Light.HEADLIGHTS, s.lights.headlights, "lights.headlights");
        lightFrom(b, s, all, Light.TURN_LEFT, s.lights.turnLeft, "lights.turn_left");
        lightFrom(b, s, all, Light.TURN_RIGHT, s.lights.turnRight, "lights.turn_right");
        lightFrom(b, s, all, Light.REVERSE, s.reverse, "reverse");   // ré por broadcast da NWD (confirmado no código); luz de ré = marcha engatada
        if (!all && s.doors.nwdNotice != null) b.doorNotice(s.doors.nwdNotice ? OnOff.ON : OnOff.OFF);
        Sector[] sec = Sector.values();
        for (int i = 0; i < SectorCount.PER_END; i++) {
            sensorFrom(b, s, all, sec[i], s.parking.front[i], "parking.front_" + (i + 1));
            sensorFrom(b, s, all, sec[SectorCount.PER_END + i], s.parking.rear[i], "parking.rear_" + (i + 1));
        }
        return b.build();
    }

    /** Setores por extremidade (frente/traseira) do snapshot. */
    private static final class SectorCount { static final int PER_END = VehicleSnapshot.Parking.SECTORS; }

    private static void lightFrom(Builder b, VehicleSnapshot s, boolean all, Light l, Boolean v, String id) {
        if (all || v == null || s.stale.contains(id) || s.unavailable.contains(id) || s.noData.contains(id)) return;
        b.light(l, v ? OnOff.ON : OnOff.OFF);
    }

    /** Nível 0..4 do snapshot (0 = a fonte afirma sem obstáculo). null/stale/indisponível = UNKNOWN, nunca "livre". */
    private static void sensorFrom(Builder b, VehicleSnapshot s, boolean all, Sector sec, Integer v, String id) {
        if (all || v == null || s.stale.contains(id) || s.unavailable.contains(id) || s.noData.contains(id)) return;
        Level[] lv = {Level.NONE, Level.FAR, Level.MID, Level.NEAR, Level.CRITICAL};
        if (v >= 0 && v < lv.length) b.sensor(sec, lv[v]);
    }

    public static Builder builder() { return new Builder(); }

    /** Copia mutável para derivar um novo estado. */
    public Builder toBuilder() {
        Builder b = new Builder();
        System.arraycopy(status, 0, b.status, 0, N_OPEN);
        System.arraycopy(quality, 0, b.quality, 0, N_OPEN);
        System.arraycopy(lights, 0, b.lights, 0, N_LIGHT);
        System.arraycopy(sensors, 0, b.sensors, 0, N_SECTOR);
        b.notice = doorNotice;
        b.ts = timestampMs;
        b.src = source;
        b.sim = simulated;
        return b;
    }

    /** Construtor mutável; build() devolve a cópia imutável. Padrão de tudo: UNKNOWN / NO_DATA. */
    public static final class Builder {
        private final Status[] status = new Status[N_OPEN];
        private final Quality[] quality = new Quality[N_OPEN];
        private final OnOff[] lights = new OnOff[N_LIGHT];
        private final Level[] sensors = new Level[N_SECTOR];
        private OnOff notice = OnOff.UNKNOWN;
        private long ts;
        private String src = "none";
        private boolean sim;

        private Builder() {
            Arrays.fill(status, Status.UNKNOWN);
            Arrays.fill(quality, Quality.NO_DATA);
            Arrays.fill(lights, OnOff.UNKNOWN);
            Arrays.fill(sensors, Level.UNKNOWN);
        }

        public Builder opening(Opening o, Status st, Quality q) {
            status[o.ordinal()] = st;
            quality[o.ordinal()] = q;
            return this;
        }

        /** Atalho: dado atual (qualidade OK). */
        public Builder opening(Opening o, Status st) { return opening(o, st, Quality.OK); }

        public Builder light(Light l, OnOff v) { lights[l.ordinal()] = v; return this; }

        public Builder sensor(Sector s, Level v) { sensors[s.ordinal()] = v; return this; }

        public Builder doorNotice(OnOff v) { notice = v == null ? OnOff.UNKNOWN : v; return this; }

        public Builder timestamp(long t) { ts = t; return this; }

        public Builder source(String s) { src = s == null ? "none" : s; return this; }

        public Builder simulated(boolean b) { sim = b; return this; }

        public VehicleBodyState build() {
            return new VehicleBodyState(status.clone(), quality.clone(), lights.clone(), sensors.clone(), notice, ts, src, sim);
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof VehicleBodyState)) return false;
        VehicleBodyState b = (VehicleBodyState) o;
        return timestampMs == b.timestampMs && simulated == b.simulated && source.equals(b.source)
                && Arrays.equals(status, b.status) && Arrays.equals(quality, b.quality)
                && Arrays.equals(lights, b.lights) && Arrays.equals(sensors, b.sensors) && doorNotice == b.doorNotice;
    }

    /** Igualdade visual: ignora timestamp (para não redesenhar quando só o relógio mudou). */
    public boolean sameVisual(VehicleBodyState b) {
        return b != null && simulated == b.simulated && Arrays.equals(status, b.status)
                && Arrays.equals(quality, b.quality) && Arrays.equals(lights, b.lights)
                && Arrays.equals(sensors, b.sensors);
    }

    @Override
    public int hashCode() {
        int h = Arrays.hashCode(status);
        h = 31 * h + Arrays.hashCode(quality);
        h = 31 * h + Arrays.hashCode(lights);
        h = 31 * h + Arrays.hashCode(sensors);
        h = 31 * h + doorNotice.ordinal();
        h = 31 * h + (int) (timestampMs ^ (timestampMs >>> 32));
        return 31 * h + (simulated ? 1 : 0);
    }

    /** Título de alerta: uma abertura nomeada, várias contadas. Vazio se nenhuma. */
    public static String title(int openMask) {
        int n = Integer.bitCount(openMask & ALL_OPENINGS_MASK);
        if (n == 0) return "";
        if (n == 1) {
            for (Opening o : OPENINGS) if ((openMask & o.bit()) != 0) return o.openTitle();
        }
        return n + " aberturas abertas";
    }
}
