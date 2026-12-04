package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import br.os308.shell.core.KeyValueStore;

/**
 * Histórico de viagens (início/fim, km, duração, consumo médio, litros, custo, origem dos dados), persistido como texto numa
 * chave das Prefs. Lógica pura. Regras: viagem SIMULADA nunca é gravada (recusa na entrada, além do filtro do gravador);
 * no máximo {@link #MAX_ENTRIES} (a mais antiga sai); campo sem dado é null (nunca 0): sem estimativa de combustível =
 * consumo/litros/custo "—". Combustível é SEMPRE estimativa do 308 OS (vazão de ar -> litros, premissa do perfil).
 */
public final class TripHistory {
    public static final String KEY = "trip_history";
    public static final int MAX_ENTRIES = 200;
    /** Piso para gravar: abaixo disso não é viagem (manobra, estacionar). */
    public static final double MIN_KM = 0.5;
    public static final long MIN_ACTIVE_MS = 60_000;
    /** Km com estimativa de combustível necessários para exibir o consumo médio. */
    public static final double MIN_FUEL_KM = 1.0;
    /** Fração da distância coberta pela estimativa para exibir os litros totais (senão são parciais e ficam ocultos). */
    public static final double MIN_COVERAGE = 0.9;

    public static final String SRC_CAN = "can", SRC_OBD = "obd", SRC_MIXED = "misto", SRC_OTHER = "outra";

    /** Uma viagem concluída. Campos opcionais são null. */
    public static final class Entry {
        public final long startMs, endMs, activeMs;
        public final double km;
        /** Litros estimados nos trechos com vazão de ar válida; null = nenhuma estimativa. */
        public final Double fuelL;
        /** Km com estimativa de combustível (cobertura); null junto com fuelL. */
        public final Double fuelKm;
        /** Preço por litro (R$) do último abastecimento com preço no momento do fim; null = sem preço. */
        public final Double pricePerL;
        /** Origem da velocidade/distância: can, obd, misto, outra. */
        public final String distSrc;

        public Entry(long startMs, long endMs, long activeMs, double km, Double fuelL, Double fuelKm, Double pricePerL, String distSrc) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.activeMs = activeMs;
            this.km = km;
            this.fuelL = fuelL;
            this.fuelKm = fuelKm;
            this.pricePerL = pricePerL;
            this.distSrc = distSrc == null ? SRC_OTHER : distSrc;
        }

        /** Cópia com o preço por litro informado (null = sem preço). */
        public Entry withPrice(Double price) { return new Entry(startMs, endMs, activeMs, km, fuelL, fuelKm, price, distSrc); }

        private static boolean fin(Double d) { return d != null && !d.isNaN() && !d.isInfinite(); }

        /** Motivo da invalidez ou null. */
        public String validate() {
            if (startMs <= 0 || endMs <= startMs) return "datas inválidas";
            if (!(km > 0 && km < 5000) || Double.isNaN(km)) return "distância inválida";
            if (activeMs <= 0 || activeMs > endMs - startMs + 5000) return "tempo inválido";
            if ((fuelL == null) != (fuelKm == null)) return "combustível incoerente";
            if (fuelL != null && !(fin(fuelL) && fin(fuelKm) && fuelL >= 0 && fuelL < 1000 && fuelKm >= 0 && fuelKm <= km + 0.05))
                return "combustível inválido";
            if (pricePerL != null && !(fin(pricePerL) && pricePerL >= 0.5 && pricePerL <= 30)) return "preço inválido";
            if (distSrc.isEmpty() || distSrc.indexOf(',') >= 0 || distSrc.indexOf('\n') >= 0) return "origem inválida";
            return null;
        }

        public long durationMs() { return endMs - startMs; }

        /** Velocidade média (km/h) contando as paradas (distância / duração total). */
        public double avgSpeedKmh() { return km / (durationMs() / 3_600_000.0); }

        /** Consumo médio estimado (km/L); null sem cobertura mínima ou valor inválido. */
        public Double avgKmPerL() {
            if (fuelL == null || fuelKm == null || fuelKm < MIN_FUEL_KM || fuelL <= 0) return null;
            return Consumption.kmPerL(100.0 * fuelL / fuelKm);
        }

        /** Cobertura da estimativa (0..1); null sem estimativa. */
        public Double coverage() { return fuelKm == null || km <= 0 ? null : Double.valueOf(Math.min(1.0, fuelKm / km)); }

        /** Litros da viagem inteira (estimados); null se a estimativa cobriu menos que {@link #MIN_COVERAGE} (litros parciais não se exibem). */
        public Double liters() {
            Double c = coverage();
            return fuelL == null || c == null || c < MIN_COVERAGE ? null : fuelL;
        }

        /** Custo estimado (R$) = litros estimados x preço do último abastecimento com preço; null se faltar qualquer um. */
        public Double cost() {
            Double l = liters();
            return l == null || pricePerL == null ? null : Double.valueOf(l * pricePerL);
        }
    }

    public enum AddResult { OK, SIMULATED, INVALID, TOO_SHORT, DUPLICATE }

    private final KeyValueStore.Writable store;
    private final List<Entry> entries = new ArrayList<>();   // cronológico (a mais recente por último)

    public TripHistory(KeyValueStore.Writable store) {
        this.store = store;
        reload();
    }

    public synchronized void reload() {
        entries.clear();
        entries.addAll(parse(store.getString(KEY, "")));
    }

    /** Cronológico; use {@link #recent()} para a ordem de exibição. */
    public synchronized List<Entry> entries() { return Collections.unmodifiableList(new ArrayList<>(entries)); }

    /** Mais recente primeiro. */
    public synchronized List<Entry> recent() {
        List<Entry> out = new ArrayList<>(entries);
        Collections.reverse(out);
        return out;
    }

    public synchronized int size() { return entries.size(); }

    /**
     * Acrescenta uma viagem. {@code simulated}: a viagem usou dado simulado => recusada (simulado nunca vira histórico).
     * Repetir o mesmo início (restauração de viagem aberta) é ignorado.
     */
    public synchronized AddResult add(Entry e, boolean simulated) {
        if (simulated) return AddResult.SIMULATED;
        if (e.km < MIN_KM || e.activeMs < MIN_ACTIVE_MS) return AddResult.TOO_SHORT;
        if (e.validate() != null) return AddResult.INVALID;
        for (Entry x : entries) if (x.startMs == e.startMs) return AddResult.DUPLICATE;
        entries.add(e);
        while (entries.size() > MAX_ENTRIES) entries.remove(0);
        persist();
        return AddResult.OK;
    }

    public synchronized void clear() {
        entries.clear();
        persist();
    }

    private void persist() { store.putString(KEY, serialize(entries)); }

    // ---- texto: "1,start,end,active,km,fuelL|-,fuelKm|-,price|-,src" por linha

    static String serialize(List<Entry> list) {
        StringBuilder sb = new StringBuilder();
        for (Entry e : list) {
            sb.append("1,").append(e.startMs).append(',').append(e.endMs).append(',').append(e.activeMs).append(',').append(e.km)
                    .append(',').append(e.fuelL == null ? "-" : e.fuelL.toString()).append(',')
                    .append(e.fuelKm == null ? "-" : e.fuelKm.toString()).append(',')
                    .append(e.pricePerL == null ? "-" : e.pricePerL.toString()).append(',').append(e.distSrc).append('\n');
        }
        return sb.toString();
    }

    /** Linhas inválidas são ignoradas (nunca exceção); excesso além de {@link #MAX_ENTRIES} descarta as mais antigas. */
    static List<Entry> parse(String text) {
        List<Entry> out = new ArrayList<>();
        if (text == null) return out;
        for (String line : text.split("\n")) {
            String[] p = line.trim().split(",", -1);
            if (p.length != 9 || !"1".equals(p[0])) continue;
            try {
                Entry e = new Entry(Long.parseLong(p[1]), Long.parseLong(p[2]), Long.parseLong(p[3]), Double.parseDouble(p[4]),
                        p[5].equals("-") ? null : Double.valueOf(p[5]), p[6].equals("-") ? null : Double.valueOf(p[6]),
                        p[7].equals("-") ? null : Double.valueOf(p[7]), p[8]);
                if (e.validate() == null) out.add(e);
            } catch (NumberFormatException ex) {
                // linha ignorada
            }
        }
        while (out.size() > MAX_ENTRIES) out.remove(0);
        return out;
    }

    /** "misto" etc. para exibição. */
    public static String srcLabel(String src) {
        if (SRC_CAN.equals(src)) return "velocidade CAN";
        if (SRC_OBD.equals(src)) return "velocidade OBD-II";
        if (SRC_MIXED.equals(src)) return "velocidade CAN+OBD-II";
        return "velocidade (outra fonte)";
    }
}
