package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

import br.os308.shell.core.KeyValueStore;

/**
 * Indicadores de manutenção: itens configuráveis (óleo, filtro de ar, velas, correia, pneus, revisão) com intervalo em km
 * e/ou meses e o último serviço (km e/ou data). Lógica pura, persistida como texto numa chave das Prefs.
 *
 * <p>Os intervalos PADRÃO vêm do perfil do veículo ({@code maintenance.<id>.interval_km/interval_months}) e são PREMISSA de
 * projeto, não dado do fabricante: toda tela que os mostra precisa dizer "verificar manual do proprietário". Sem perfil
 * carregado não há padrão (nada é inventado: o item fica sem intervalo até o usuário informar).
 *
 * <p>Honestidade: a parte em km só calcula com hodômetro REAL (CAN) atual e com o último serviço em km; sem hodômetro ela é
 * "indisponível" (a parte em meses segue funcionando pela data); sem nenhum dos dois o item é "sem dados"; último serviço
 * em km maior que o hodômetro é inválido (confira o valor), nunca vira "faltam -X km".
 */
public final class MaintenancePlan {
    public static final String KEY = "maintenance";
    public static final String NOTE = "Intervalos sugeridos: confira no manual do proprietário.";
    /** Faltando menos que isto do intervalo (ou {@link #SOON_DAYS}) o item entra em "em breve". */
    public static final double SOON_FRACTION = 0.10;
    public static final long SOON_DAYS = 30;

    /** Itens: id estável (chave do perfil e do armazenamento) e rótulo. */
    public static final String[][] ITEMS = {
            {"oil", "Óleo e filtro de óleo"}, {"air_filter", "Filtro de ar"}, {"spark_plugs", "Velas"},
            {"timing_belt", "Correia dentada"}, {"tires", "Pneus"}, {"service", "Revisão geral"}};

    public enum Level { UNKNOWN, OK, SOON, DUE, INVALID }

    /** Configuração + último serviço de um item. Intervalos/último serviço opcionais (null = não definido). */
    public static final class Item {
        public final String id, label;
        public final Integer intervalKm, intervalMonths;
        public final Double lastKm;
        /** Data do último serviço (ms desde 1970); 0 = sem registro. */
        public final long lastMs;
        /** true = os intervalos são os padrão do perfil (premissa), false = editados pelo usuário. */
        public final boolean defaults;

        public Item(String id, String label, Integer intervalKm, Integer intervalMonths, Double lastKm, long lastMs, boolean defaults) {
            this.id = id;
            this.label = label;
            this.intervalKm = intervalKm;
            this.intervalMonths = intervalMonths;
            this.lastKm = lastKm;
            this.lastMs = lastMs;
            this.defaults = defaults;
        }

        public Item withInterval(Integer km, Integer months) { return new Item(id, label, km, months, lastKm, lastMs, false); }

        public Item withLast(Double km, long ms) { return new Item(id, label, intervalKm, intervalMonths, km, ms, defaults); }

        /** Motivo da invalidez ou null. */
        public String validate() {
            if (intervalKm != null && (intervalKm < 100 || intervalKm > 500_000)) return "intervalo em km fora de 100 a 500000";
            if (intervalMonths != null && (intervalMonths < 1 || intervalMonths > 240)) return "intervalo em meses fora de 1 a 240";
            if (lastKm != null && !(lastKm >= 0 && lastKm < 10_000_000) ) return "km do último serviço inválido";
            if (lastMs < 0) return "data inválida";
            return null;
        }
    }

    /** Situação calculada de um item. {@code remainingKm}/{@code remainingDays} null = parte indisponível ({@link #kmNote}/{@link #dateNote}). */
    public static final class Status {
        public final Item item;
        public final Level level;
        public final Double remainingKm;
        public final Long remainingDays;
        public final String kmNote, dateNote;

        Status(Item item, Level level, Double remainingKm, Long remainingDays, String kmNote, String dateNote) {
            this.item = item;
            this.level = level;
            this.remainingKm = remainingKm;
            this.remainingDays = remainingDays;
            this.kmNote = kmNote;
            this.dateNote = dateNote;
        }

        /** Texto curto: "faltam 1.200 km · 45 dias", "VENCIDO há 300 km", "hodômetro indisponível · faltam 45 dias"... */
        public String text() {
            switch (level) {
                case INVALID: return "último serviço maior que o hodômetro: confira o valor";
                case UNKNOWN: return item.lastKm == null && item.lastMs <= 0 ? "Registre o último serviço" : kmNote != null && dateNote != null ? "sem dados: " + kmNote + "; " + dateNote
                        : kmNote != null ? kmNote : dateNote != null ? dateNote : "sem dados";
                default: break;
            }
            StringBuilder b = new StringBuilder();
            if (remainingKm != null) b.append(remainingKm <= 0 ? "VENCIDO há " + BoardModel.formatDec(-remainingKm, 0) + " km"
                    : "faltam " + BoardModel.formatDec(remainingKm, 0) + " km");
            else if (kmNote != null && item.intervalKm != null) b.append(kmNote);
            if (remainingDays != null) {
                if (b.length() > 0) b.append(" · ");
                b.append(remainingDays <= 0 ? "VENCIDO há " + (-remainingDays) + " dias" : "faltam " + remainingDays + " dias");
            }
            return b.length() == 0 ? "sem dados" : b.toString();
        }
    }

    private final KeyValueStore.Writable store;
    private final VehicleProfile profile;
    private final List<Item> items = new ArrayList<>();

    public MaintenancePlan(KeyValueStore.Writable store, VehicleProfile profile) {
        this.store = store;
        this.profile = profile;
        reload();
    }

    /** Itens com os padrão do perfil. */
    public static List<Item> defaults(VehicleProfile p) {
        List<Item> out = new ArrayList<>();
        for (String[] it : ITEMS) {
            Double km = p.numOrNull("maintenance." + it[0] + ".interval_km"), mo = p.numOrNull("maintenance." + it[0] + ".interval_months");
            out.add(new Item(it[0], it[1], km == null ? null : Integer.valueOf((int) Math.round(km)),
                    mo == null ? null : Integer.valueOf((int) Math.round(mo)), null, 0, true));
        }
        return out;
    }

    public synchronized void reload() {
        items.clear();
        items.addAll(merge(defaults(profile), parse(store.getString(KEY, ""))));
    }

    public synchronized List<Item> items() { return Collections.unmodifiableList(new ArrayList<>(items)); }

    public synchronized Item item(String id) {
        for (Item i : items) if (i.id.equals(id)) return i;
        return null;
    }

    /** Substitui um item (valida; false se inválido ou id desconhecido). */
    public synchronized boolean update(Item n) {
        if (n.validate() != null) return false;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id.equals(n.id)) {
                items.set(i, n);
                store.putString(KEY, serialize(items));
                return true;
            }
        }
        return false;
    }

    /** Volta o item aos intervalos do perfil (mantém o último serviço). */
    public synchronized boolean resetIntervals(String id) {
        Item cur = item(id);
        if (cur == null) return false;
        for (Item d : defaults(profile)) if (d.id.equals(id)) return update(new Item(id, cur.label, d.intervalKm, d.intervalMonths, cur.lastKm, cur.lastMs, true));
        return false;
    }

    // ---- texto: "1,id,intervalKm|-,intervalMonths|-,lastKm|-,lastMs,defaults" por linha

    static String serialize(List<Item> list) {
        StringBuilder sb = new StringBuilder();
        for (Item i : list) {
            sb.append("1,").append(i.id).append(',').append(i.intervalKm == null ? "-" : i.intervalKm.toString()).append(',')
                    .append(i.intervalMonths == null ? "-" : i.intervalMonths.toString()).append(',')
                    .append(i.lastKm == null ? "-" : i.lastKm.toString()).append(',').append(i.lastMs).append(',')
                    .append(i.defaults ? 1 : 0).append('\n');
        }
        return sb.toString();
    }

    static List<Item> parse(String text) {
        List<Item> out = new ArrayList<>();
        if (text == null) return out;
        for (String line : text.split("\n")) {
            String[] p = line.trim().split(",", -1);
            if (p.length != 7 || !"1".equals(p[0])) continue;
            String label = null;
            for (String[] it : ITEMS) if (it[0].equals(p[1])) label = it[1];
            if (label == null) continue;
            try {
                Item i = new Item(p[1], label, p[2].equals("-") ? null : Integer.valueOf(p[2]), p[3].equals("-") ? null : Integer.valueOf(p[3]),
                        p[4].equals("-") ? null : Double.valueOf(p[4]), Long.parseLong(p[5]), "1".equals(p[6]));
                if (i.validate() == null) out.add(i);
            } catch (NumberFormatException e) {
                // linha ignorada
            }
        }
        return out;
    }

    /** Padrões do perfil + o que o usuário gravou. Item "defaults" salvo acompanha o perfil atual (só o último serviço é do usuário). */
    static List<Item> merge(List<Item> defs, List<Item> saved) {
        List<Item> out = new ArrayList<>();
        for (Item d : defs) {
            Item s = null;
            for (Item x : saved) if (x.id.equals(d.id)) s = x;
            if (s == null) out.add(d);
            else if (s.defaults) out.add(new Item(d.id, d.label, d.intervalKm, d.intervalMonths, s.lastKm, s.lastMs, true));
            else out.add(s);
        }
        return out;
    }

    // ---- cálculo

    /**
     * @param odoKm hodômetro REAL atual (km) ou null (indisponível: parte em km indisponível, nunca 0)
     */
    public static Status evaluate(Item it, Double odoKm, long nowMs) {
        Double remKm = null;
        Long remDays = null;
        String kmNote = null, dateNote = null;
        Level lvl;
        boolean invalid = false;
        if (it.intervalKm == null) {
            kmNote = null;
        } else if (it.lastKm == null) {
            kmNote = "sem km do último serviço";
        } else if (odoKm == null) {
            kmNote = "hodômetro indisponível";
        } else if (it.lastKm > odoKm + 0.5) {
            invalid = true;
            kmNote = "último serviço maior que o hodômetro";
        } else {
            remKm = it.lastKm + it.intervalKm - odoKm;
        }
        if (it.intervalMonths == null) {
            dateNote = null;
        } else if (it.lastMs <= 0) {
            dateNote = "sem data do último serviço";
        } else if (it.lastMs > nowMs) {
            dateNote = "data do último serviço no futuro (relógio da central atrás? sem RTC)"; // nunca dias negativos
            invalid = true;
        } else {
            remDays = daysBetween(nowMs, addMonths(it.lastMs, it.intervalMonths));
        }
        if (invalid) {
            lvl = Level.INVALID;
        } else if (remKm == null && remDays == null) {
            lvl = Level.UNKNOWN;
        } else if ((remKm != null && remKm <= 0) || (remDays != null && remDays <= 0)) {
            lvl = Level.DUE;
        } else if ((remKm != null && it.intervalKm != null && remKm <= it.intervalKm * SOON_FRACTION) || (remDays != null && remDays <= SOON_DAYS)) {
            lvl = Level.SOON;
        } else {
            lvl = Level.OK;
        }
        return new Status(it, lvl, remKm, remDays, kmNote, dateNote);
    }

    /**
     * "Feito agora": data = agora; km = hodômetro REAL atual arredondado. Sem hodômetro real (null) MANTÉM o km do último
     * serviço anterior (nunca apaga com null).
     */
    public static Item markDone(Item cur, Double odoKm, long nowMs) {
        return cur.withLast(odoKm == null ? cur.lastKm : Double.valueOf(Math.round(odoKm)), nowMs);
    }

    /** Todos os itens avaliados. */
    public synchronized List<Status> evaluateAll(Double odoKm, long nowMs) {
        List<Status> out = new ArrayList<>();
        for (Item i : items) out.add(evaluate(i, odoKm, nowMs));
        return out;
    }

    static long addMonths(long ms, int months) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        c.add(Calendar.MONTH, months);
        return c.getTimeInMillis();
    }

    /** Dias inteiros de {@code from} até {@code to} (negativo = já passou; arredonda em direção a zero para não adiantar o vencimento). */
    static long daysBetween(long from, long to) {
        long d = to - from;
        return d >= 0 ? d / 86_400_000L : -((-d + 86_399_999L) / 86_400_000L);
    }

    /** "dd/mm/aaaa" para o ms (fuso do aparelho); "—" se 0. */
    public static String formatDate(long ms) {
        if (ms <= 0) return "—";
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return String.format(java.util.Locale.ROOT, "%02d/%02d/%04d", c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, c.get(Calendar.YEAR));
    }

    /** Lê "dd/mm/aaaa" (ou "dd/mm/aa"); -1 se inválido. Meio-dia local (evita virar o dia por fuso). */
    public static long parseDate(String t) {
        if (t == null) return -1;
        String[] p = t.trim().split("/");
        if (p.length != 3) return -1;
        try {
            int d = Integer.parseInt(p[0].trim()), m = Integer.parseInt(p[1].trim()), y = Integer.parseInt(p[2].trim());
            if (y < 100) y += 2000;
            if (y < 1990 || y > 2100 || m < 1 || m > 12 || d < 1 || d > 31) return -1;
            Calendar c = Calendar.getInstance();
            c.setLenient(false);
            c.clear();
            c.set(y, m - 1, d, 12, 0, 0);
            return c.getTimeInMillis();
        } catch (IllegalArgumentException e) { // inclui NumberFormatException
            return -1;
        }
    }
}
