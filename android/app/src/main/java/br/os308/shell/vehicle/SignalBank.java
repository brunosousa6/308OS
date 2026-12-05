package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Leitura POR VARIÁVEL (2026-12-05). Cada sinal guarda o valor, o instante da última TENTATIVA de leitura
 * ({@code readAtElapsed}), o instante da última resposta VÁLIDA ({@code lastValidAtElapsed}), a origem, a qualidade e o
 * nível de validade. O estado (LIVE/STALE/UNAVAILABLE) é calculado SEMPRE a partir do relógio monotônico: um PID novo
 * nunca renova o carimbo de outro, e uma tentativa sem resposta válida ({@link #miss}) nunca renova o carimbo do valor.
 * Puro (sem Android); seguro entre threads (o provedor OBD escreve na thread de coleta; a UI lê).
 */
public final class SignalBank {
    /** Nível de validade: o limite de "ao vivo" acompanha a cadência com que o agendador consulta o sinal. */
    public enum Level {
        /** Consultado a cada passada (~2 s medidos): rotação, velocidade, MAP. */
        FAST(5_000),
        /** A cada 3 passadas (~6 s): admissão, carga, borboleta. */
        MEDIUM(15_000),
        /** A cada 10 passadas (~20 s; a vazão medida de ~2,3 PIDs/s não deixa menos): temp. do motor, correções, avanço, status. */
        SLOW(45_000);

        public final long limitMs;

        Level(long limitMs) { this.limitMs = limitMs; }
    }

    public enum State { LIVE, STALE, UNAVAILABLE }

    public enum Origin { CAN, OBD, ESTIMATED, ORIGINAL }

    /** Depois de vencido ("LIVE" acabou) o valor ainda é mostrado como VENCIDO por este tempo; depois, UNAVAILABLE. */
    public static final long STALE_HOLD_MS = 30_000;

    public static final String Q_OK = "ok", Q_NO_DATA = "no_data", Q_TIMEOUT = "timeout", Q_ERROR = "error",
            Q_UNSUPPORTED = "unsupported", Q_NONE = "none";

    /** Cópia imutável de um sinal. */
    public static final class Sig {
        public final String id;
        /** Último valor VÁLIDO (null = nunca houve). */
        public final Float value;
        /** Instante (monotônico, ms) da última tentativa de leitura, com ou sem resposta válida; {@link #NEVER} se nunca. */
        public final long readAtElapsed;
        /** Instante (monotônico, ms) da última resposta válida; {@link #NEVER} se nunca. */
        public final long lastValidAtElapsed;
        public final Level level;
        public final Origin origin;
        /** Qualidade da ÚLTIMA tentativa (ok, no_data, timeout, error, unsupported). */
        public final String quality;

        Sig(String id, Float value, long readAt, long validAt, Level level, Origin origin, String quality) {
            this.id = id;
            this.value = value;
            this.readAtElapsed = readAt;
            this.lastValidAtElapsed = validAt;
            this.level = level;
            this.origin = origin;
            this.quality = quality;
        }

        /** Idade do último valor válido; Long.MAX_VALUE se nunca houve. */
        public long ageMs(long nowElapsed) {
            return lastValidAtElapsed == NEVER ? Long.MAX_VALUE : Math.max(0, nowElapsed - lastValidAtElapsed);
        }

        public State state(long nowElapsed) {
            if (value == null || lastValidAtElapsed == NEVER) return State.UNAVAILABLE;
            long age = ageMs(nowElapsed);
            if (age <= level.limitMs) return State.LIVE;
            if (age <= level.limitMs + STALE_HOLD_MS) return State.STALE;
            return State.UNAVAILABLE;
        }
    }

    /** Marca "nunca" nos instantes (o relógio monotônico pode ter qualquer origem, inclusive negativa). */
    public static final long NEVER = Long.MIN_VALUE;

    private final Map<String, Sig> map = new LinkedHashMap<>();

    /** Resposta VÁLIDA do sinal: renova só ESTE sinal. Valor NaN/infinito é tratado como erro (nunca vira dado). */
    public synchronized void valid(String id, float v, Level level, long nowElapsed, Origin origin) {
        if (Float.isNaN(v) || Float.isInfinite(v)) { miss(id, level, nowElapsed, Q_ERROR, origin); return; }
        map.put(id, new Sig(id, v, nowElapsed, nowElapsed, level, origin, Q_OK));
    }

    /** Tentativa sem resposta válida (NO DATA, timeout, erro): guarda valor, carimbo e origem válidos; só atualiza a tentativa. */
    public synchronized void miss(String id, Level level, long nowElapsed, String quality, Origin origin) {
        Sig o = map.get(id);
        // a origem descreve o valor GUARDADO: uma tentativa falha não a troca (só vale a da tentativa se nunca houve valor)
        Origin keep = o != null && o.value != null ? o.origin : origin;
        map.put(id, new Sig(id, o == null ? null : o.value, nowElapsed, o == null ? NEVER : o.lastValidAtElapsed, level, keep,
                quality));
    }

    public synchronized Sig get(String id) { return map.get(id); }

    public synchronized List<Sig> all() { return new ArrayList<>(map.values()); }

    public synchronized void clear() { map.clear(); }

    public synchronized boolean isEmpty() { return map.isEmpty(); }
}
