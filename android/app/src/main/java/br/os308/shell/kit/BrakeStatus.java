package br.os308.shell.kit;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * K12: estado dos freios a partir do kit. Puro (sem Android). Sem dado nunca vira "ok"; o kit só vê as rodas de trás,
 * então nada aqui aponta roda da frente. O significado dos bits vem de outro modelo PSA: a confirmar no carro (G08).
 */
public final class BrakeStatus {
    public enum Item {
        ABS("ABS", KitSignal.ABS_FALHA),
        SENSOR_TE("Sensor traseiro esquerdo", KitSignal.RODA_TE),
        SENSOR_TD("Sensor traseiro direito", KitSignal.RODA_TD),
        FLUIDO("Fluido de freio", KitSignal.FLUIDO),
        PASTILHA("Pastilha", KitSignal.PASTILHA);

        public final String label;
        public final KitSignal signal;

        Item(String label, KitSignal signal) {
            this.label = label;
            this.signal = signal;
        }
    }

    public enum State {
        OK("sem aviso"), DEFEITO("com defeito"), SEM_DADO("sem dado");

        public final String label;

        State(String label) { this.label = label; }

        /** bit ligado = defeito; null = sem dado. */
        public static State of(Boolean fault) { return fault == null ? SEM_DADO : fault ? DEFEITO : OK; }
    }

    public static final String NOT_REAR = "O defeito não está nos sensores de trás; veja os da frente ou o módulo";

    private final Map<Item, State> states = new EnumMap<>(Item.class);
    /** true se alguma leitura ainda válida é de pacote simulado. */
    public final boolean simulated;

    private BrakeStatus(boolean simulated) { this.simulated = simulated; }

    public static BrakeStatus of(Boolean abs, Boolean rearLeft, Boolean rearRight, Boolean fluid, Boolean pad,
                                 boolean simulated) {
        BrakeStatus b = new BrakeStatus(simulated);
        b.states.put(Item.ABS, State.of(abs));
        b.states.put(Item.SENSOR_TE, State.of(rearLeft));
        b.states.put(Item.SENSOR_TD, State.of(rearRight));
        b.states.put(Item.FLUIDO, State.of(fluid));
        b.states.put(Item.PASTILHA, State.of(pad));
        return b;
    }

    /** @param store null (kit nunca criado) = tudo sem dado. */
    public static BrakeStatus read(KitStore store, long nowMs) {
        Boolean[] on = new Boolean[Item.values().length];
        boolean sim = false;
        for (Item i : Item.values()) {
            if (store == null) break;
            KitStore.Reading r = store.read(i.signal, nowMs);
            on[i.ordinal()] = r.on();
            if (r.live() && r.simulated) sim = true;
        }
        return of(on[0], on[1], on[2], on[3], on[4], sim);
    }

    public State state(Item i) { return states.get(i); }

    public boolean hasData() {
        for (State s : states.values()) if (s != State.SEM_DADO) return true;
        return false;
    }

    /** Frase principal da tela. */
    public String message() {
        if (!hasData()) return "Sem dado do kit. Nada foi verificado.";
        State left = state(Item.SENSOR_TE), right = state(Item.SENSOR_TD);
        if (left == State.DEFEITO && right == State.DEFEITO) return "Os dois sensores traseiros estão marcados com defeito.";
        if (left == State.DEFEITO) return "Sensor da roda traseira esquerda marcado com defeito.";
        if (right == State.DEFEITO) return "Sensor da roda traseira direita marcado com defeito.";
        if (state(Item.ABS) == State.DEFEITO) {
            if (left == State.OK && right == State.OK) return NOT_REAR;
            return "O ABS acusa defeito, mas falta dado dos sensores de trás: não dá para localizar.";
        }
        for (State s : states.values()) if (s == State.DEFEITO) return "Há aviso de freio: veja a lista.";
        for (State s : states.values()) {
            if (s == State.SEM_DADO) return "Há itens sem dado: não dá para dizer que está tudo certo.";
        }
        return "Nenhum aviso recebido. Estes sinais ainda não foram confirmados neste carro.";
    }

    /** Há quanto tempo e em quantas viagens cada defeito aparece. Só dado real. Thread-safe. */
    public static final class History {
        public interface Persistence {
            String load();
            void save(String text);
        }

        /** Sem leitura por mais que isto = a próxima é outra viagem. */
        public static final long TRIP_GAP_MS = 5 * 60_000L;
        /** Intervalo maior que isto entre duas leituras não soma tempo de defeito. */
        static final long STEP_MAX_MS = 5_000L;
        static final long SAVE_EVERY_MS = 60_000L;

        public static final class Record {
            public long activeMs, firstWallMs, lastWallMs;
            public int episodes, faultTrips, seenTrips;
            private long seenTrip, faultTrip;
            private boolean lastFault;
            /** instante monotônico da leitura de defeito anterior; -1 = não emendar (não é persistido). */
            private long faultMono = -1;
        }

        private final Persistence persistence;
        private final Map<Item, Record> records = new EnumMap<>(Item.class);
        private long trip, lastDataWallMs;
        private long savedMono = -1;
        /** não persistido: dentro do processo a lacuna é medida pelo relógio monotônico (a hora civil pode saltar). */
        private long lastDataMono = -1;

        public History(Persistence persistence) {
            this.persistence = persistence;
            for (Item i : Item.values()) records.put(i, new Record());
            restore(persistence.load());
        }

        public synchronized Record record(Item i) { return records.get(i); }

        public synchronized void observe(BrakeStatus status, long wallMs, long monoMs) {
            if (status == null || status.simulated || !status.hasData()) return;
            boolean changed = false;
            long gap = lastDataMono < 0 ? Math.abs(wallMs - lastDataWallMs) : monoMs - lastDataMono;
            if (trip == 0 || gap > TRIP_GAP_MS) {
                trip++;
                changed = true;
                for (Record r : records.values()) r.faultMono = -1;
            }
            lastDataWallMs = wallMs;
            lastDataMono = monoMs;
            for (Item i : Item.values()) {
                Record r = records.get(i);
                State s = status.state(i);
                if (s == State.SEM_DADO) {
                    r.faultMono = -1;
                    continue;
                }
                if (r.seenTrip != trip) {
                    r.seenTrip = trip;
                    r.seenTrips++;
                    changed = true;
                }
                boolean fault = s == State.DEFEITO;
                if (fault) {
                    if (r.faultTrip != trip) {
                        r.faultTrip = trip;
                        r.faultTrips++;
                        if (r.lastFault) changed = true;
                    }
                    if (!r.lastFault) {
                        r.episodes++;
                        changed = true;
                    }
                    if (r.firstWallMs == 0) r.firstWallMs = wallMs;
                    r.lastWallMs = wallMs;
                    long step = r.faultMono < 0 ? 0 : monoMs - r.faultMono;
                    if (step > 0 && step <= STEP_MAX_MS) r.activeMs += step;
                    r.faultMono = monoMs;
                } else {
                    r.faultMono = -1;
                    if (r.lastFault) changed = true;
                }
                r.lastFault = fault;
            }
            if (changed || savedMono < 0 || monoMs - savedMono >= SAVE_EVERY_MS) {
                savedMono = monoMs;
                persistence.save(serialize());
            }
        }

        private String serialize() {
            StringBuilder b = new StringBuilder("v1;").append(trip).append(';').append(lastDataWallMs);
            for (Item i : Item.values()) {
                Record r = records.get(i);
                b.append(';').append(i.name()).append(',').append(r.activeMs).append(',').append(r.firstWallMs)
                        .append(',').append(r.lastWallMs).append(',').append(r.episodes).append(',').append(r.faultTrips)
                        .append(',').append(r.seenTrips).append(',').append(r.seenTrip).append(',').append(r.faultTrip)
                        .append(',').append(r.lastFault ? 1 : 0);
            }
            return b.toString();
        }

        /** Texto ausente, de outra versão ou corrompido = histórico vazio. */
        private void restore(String text) {
            if (text == null || !text.startsWith("v1;")) return;
            try {
                String[] parts = text.split(";");
                long savedTrip = Long.parseLong(parts[1]), savedWall = Long.parseLong(parts[2]);
                Map<Item, Record> read = new EnumMap<>(Item.class);
                for (int p = 3; p < parts.length; p++) {
                    String[] f = parts[p].split(",");
                    Record r = new Record();
                    r.activeMs = Long.parseLong(f[1]);
                    r.firstWallMs = Long.parseLong(f[2]);
                    r.lastWallMs = Long.parseLong(f[3]);
                    r.episodes = Integer.parseInt(f[4]);
                    r.faultTrips = Integer.parseInt(f[5]);
                    r.seenTrips = Integer.parseInt(f[6]);
                    r.seenTrip = Long.parseLong(f[7]);
                    r.faultTrip = Long.parseLong(f[8]);
                    r.lastFault = "1".equals(f[9]);
                    read.put(Item.valueOf(f[0]), r);
                }
                records.putAll(read);
                trip = savedTrip;
                lastDataWallMs = savedWall;
            } catch (RuntimeException corrupt) {
                // fica vazio
            }
        }

        /** Texto para a tela: só itens que já apareceram com defeito. */
        public synchronized String describe() {
            StringBuilder b = new StringBuilder();
            SimpleDateFormat date = new SimpleDateFormat("dd/MM HH:mm", new Locale("pt", "BR"));
            for (Item i : Item.values()) {
                Record r = records.get(i);
                if (r.faultTrips == 0) continue;
                if (b.length() > 0) b.append('\n');
                b.append(i.label).append(": defeito em ").append(r.faultTrips).append(" de ").append(r.seenTrips)
                        .append(r.seenTrips == 1 ? " viagem" : " viagens").append(" · ")
                        .append(r.episodes).append(r.episodes == 1 ? " vez" : " vezes").append(" · ")
                        .append(duration(r.activeMs)).append(" no total · desde ").append(date.format(new Date(r.firstWallMs)))
                        .append(" · última ").append(date.format(new Date(r.lastWallMs)));
                if ((i == Item.SENSOR_TE || i == Item.SENSOR_TD) && (r.episodes > 1 || r.faultTrips < r.seenTrips)) {
                    b.append("\n  Falha que vai e volta costuma ser cabo ou conector (a confirmar na oficina).");
                }
            }
            return b.length() == 0 ? "Nenhum defeito registrado." : b.toString();
        }

        static String duration(long ms) {
            long s = ms / 1000;
            if (s < 60) return s + " s";
            if (s < 3600) return s / 60 + " min " + s % 60 + " s";
            return s / 3600 + " h " + s % 3600 / 60 + " min";
        }
    }
}
