package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * Seleção e resultado da purga do histórico de "Minha viagem" (C29: apagar histórico de consumo). Lógica PURA (nenhum
 * import de android.*), testável na JVM: a tela monta o {@link Spec}, chama {@link #select} sobre
 * {@link TripRepository#listClosed()} para mostrar o {@link Plan} ANTES de confirmar e então executa
 * {@link TripRepository#deleteClosed(List)} em thread de fundo.
 *
 * <p>Regras: no plano só entra viagem FECHADA e REAL — a viagem EM ANDAMENTO ({@code ongoingId}, pode ser null) e as
 * simuladas NUNCA saem, nem por seleção nem pelo filtro {@code closed=1} do repositório. {@link #monthStart} e
 * {@link #dateStart} viram ano/mês/dia LOCAL em ms com {@code Calendar} (nunca aritmética de ms: virada de ano e meses de
 * 28/31 dias) e batem com {@link TripSummaries#periodStart(long, TripSummaries.Period, TimeZone)} do resumo mensal — apagar
 * "o mês 01/2026" remove exatamente o que o resumo daquele mês mostra. Nenhum id, nome, número ou texto de mensagem sai
 * daqui para log, caixa-preta ou exportação (a classe não registra nada).
 */
public final class TripPurge {
    private TripPurge() { }

    /** O que apagar. */
    public static final class Spec {
        public static final int MARKED = 0, BEFORE = 1, MONTH = 2, ALL = 3;
        /** Corte: {@link #MARKED}/{@link #BEFORE}/{@link #MONTH}/{@link #ALL}. */
        public int mode = ALL;
        /** MARKED: ids marcados na lista (ids desconhecidos são ignorados; null = nada marcado). */
        public Set<String> marked;
        /** BEFORE: viagens que COMEÇARAM antes deste instante (início local do dia escolhido; estritamente menor). */
        public long beforeMs;
        /** MONTH: viagens do mês local que começa neste instante (compare com TripSummaries.periodStart(startMs, MONTH, tz)). */
        public long monthStartMs;
    }

    /** Plano: o que sairia (ids na ordem da lista de entrada, a mais recente primeiro) + totais para mostrar ANTES de confirmar. */
    public static final class Plan {
        public final List<String> ids;
        /** Quantas viagens (== ids.size()). */
        public final int trips;
        /** Σ distKm. */
        public final double km;
        /** Σ fuelL(). */
        public final double liters;

        Plan(List<String> ids, int trips, double km, double liters) {
            this.ids = ids;
            this.trips = trips;
            this.km = km;
            this.liters = liters;
        }
    }

    /** Resultado real da purga. */
    public static final class Result {
        /** ids pedidos (distintos, contando os que não existem). */
        public final int requested;
        /** linhas de viagem apagadas de fato. */
        public final int removed;
        /** null = sem falha; a recusa do dono do OBD e o erro de escrita VIRAM falha visível aqui. */
        public final String error;

        private Result(int requested, int removed, String error) {
            this.requested = requested;
            this.removed = removed;
            this.error = error;
        }

        public boolean ok() { return error == null; }

        public static Result done(int requested, int removed) { return new Result(requested, removed, null); }

        /** {@code error} null passaria a parecer "ok": vira "" para manter failed ⇒ !ok(). */
        public static Result failed(int requested, String error) { return new Result(requested, 0, error == null ? "" : error); }
    }

    /**
     * Seleciona: só viagens FECHADAS e REAIS da lista, NUNCA o id em andamento ({@code ongoingId}, pode ser null) nem
     * simuladas. Entrada = {@link TripRepository#listClosed()} (mais recente primeiro; os {@link Plan#ids} seguem esta
     * ordem), mas o filtro é DEFENSIVO: uma linha aberta/simulada que chegue aqui fica de fora do mesmo jeito.
     * {@code s} null = {@link Spec#ALL}; {@code tz} null = {@link TimeZone#getDefault()}. O plano nunca tem lista null
     * (vazio ok) e a lista não é modificável de fora.
     */
    public static Plan select(List<MyTrip> closed, Spec s, TimeZone tz, String ongoingId) {
        Spec spec = s == null ? new Spec() : s;
        TimeZone z = tz == null ? TimeZone.getDefault() : tz;
        List<String> ids = new ArrayList<>();
        double km = 0, liters = 0;
        if (closed != null) {
            for (MyTrip t : closed) {
                if (t == null || t.id == null || !t.closed || t.simulated || t.id.equals(ongoingId)) continue;   // em andamento/simulada nunca saem
                if (spec.mode == Spec.MARKED && (spec.marked == null || !spec.marked.contains(t.id))) continue; // id ausente da lista marcada fica de fora
                if (spec.mode == Spec.MONTH
                        && TripSummaries.periodStart(t.startMs, TripSummaries.Period.MONTH, z) != spec.monthStartMs) continue;
                if (spec.mode == Spec.BEFORE && t.startMs >= spec.beforeMs) continue;   // estritamente menor: exatamente em beforeMs fica
                ids.add(t.id);
                km += t.distKm;
                liters += t.fuelL();
            }
        }
        return new Plan(Collections.unmodifiableList(ids), ids.size(), km, liters);
    }

    /** Início local (ms) do mês ano/mês (mês 1..12) no fuso dado (null = padrão). Virada de ano segura: Calendar, nunca aritmética de ms. */
    public static long monthStart(int year, int month1, TimeZone tz) {
        Calendar c = Calendar.getInstance(zone(tz), Locale.ROOT);
        c.set(Calendar.YEAR, year);
        c.set(Calendar.MONTH, month1 - 1);   // Calendar.MONTH é 0-based; o chamador fala 1..12
        c.set(Calendar.DAY_OF_MONTH, 1);     // dia por último: nenhum clamp de "31 em fevereiro" sobrevive a este set
        return zeroHora(c);
    }

    /** Início local (ms) do dia ano/mês/dia no fuso dado (null = padrão): o limite de "antes de uma data". */
    public static long dateStart(int year, int month1, int day, TimeZone tz) {
        Calendar c = Calendar.getInstance(zone(tz), Locale.ROOT);
        c.set(Calendar.YEAR, year);
        c.set(Calendar.MONTH, month1 - 1);
        c.set(Calendar.DAY_OF_MONTH, day);
        return zeroHora(c);
    }

    private static TimeZone zone(TimeZone tz) { return tz == null ? TimeZone.getDefault() : tz; }

    private static long zeroHora(Calendar c) {
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }
}
