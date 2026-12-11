package br.os308.shell.vehicle;

/**
 * Cockpit V3 (menu de demonstração, só flavor eval): viagem aberta e referência semanal SIMULADAS, mantidas SÓ em memória.
 * Escrito apenas por {@code SimPanelScreen} (que só é instanciada com {@code BuildConfig.SIM_PANEL}); nada vai ao banco, ao
 * {@code MyTripService} ou ao {@code TripRepository} reais. A Home V3 e o {@code AaTripColumn} leem {@link #openTrip()} no lugar de
 * {@code MyTripService.recorder().current()} e {@link #weekRef()} no lugar da referência lida do banco, e SÓ quando
 * {@code BuildConfig.SIM_PANEL && DemoState.active()}. Os dados são sempre rotulados SIMULADO por quem os consome
 * ({@code WeekRef.simulated == true}; o EcoWeekly só compara mundo simulado com viagem atual simulada).
 * Java puro (testável na JVM). Não altere a viagem devolvida: ela é compartilhada.
 */
public final class DemoTripState {
    private static volatile MyTrip trip;
    private static volatile DailyEconomy.WeekRef week;

    private DemoTripState() {}

    /** Viagem aberta simulada, ou null (usar a real). Não modificar. */
    public static MyTrip openTrip() { return trip; }

    /** Referência semanal SIMULADA (simulated=true), ou null (usar a lida do banco). */
    public static DailyEconomy.WeekRef weekRef() { return week; }

    public static boolean active() { return trip != null || week != null; }

    /** Define (null = não alterar a camada correspondente é decisão de quem chama: aqui null LIMPA). */
    public static void set(MyTrip openTrip, DailyEconomy.WeekRef weekRef) {
        trip = openTrip;
        week = weekRef != null && weekRef.simulated ? weekRef : null;   // referência não simulada é recusada: nunca mistura mundos
    }

    public static void clear() { set(null, null); }

    // ---- fixtures (valores de DEMONSTRAÇÃO, não vêm de carro algum) ----------------------------------------------------------

    /**
     * Viagem aberta sintética com combustível MEDIDO (confiança MEDIUM).
     * @param pricePerL preço R$/L conhecido, ou null = viagem sem preço (custo ausente, nunca inventado)
     */
    public static MyTrip fixtureTrip(long nowMs, double km, double kmPerL, long movingMs, long stoppedMs, Double pricePerL) {
        MyTrip t = new MyTrip();
        t.id = "demo-sim";
        t.simulated = true;
        t.closed = false;
        t.calcVersion = MyTrip.CALC_VERSION;
        t.quality = MyTrip.QUALITY_V2;
        t.startMs = nowMs - movingMs - stoppedMs;
        t.endMs = nowMs;
        t.distKm = km;
        t.movingMs = movingMs;
        t.stoppedMs = stoppedMs;
        t.engineMs = movingMs + stoppedMs;
        t.engineOn = true;
        t.raiseKm = km;
        t.raiseL = km / kmPerL;
        t.fuelKnownMs = movingMs + stoppedMs;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        t.pricedL = 0;
        t.pricedBrl = 0;
        if (pricePerL != null) {
            t.pricePerL = pricePerL;
            t.priceSrc = "manual";
        }
        return t;
    }

    /** Referência semanal SIMULADA de 10 km/L (30 km / 3 L em 3 dias): cobertura mínima atendida. */
    public static DailyEconomy.WeekRef fixtureWeek(long nowMs) {
        long day = 86_400_000L;
        return DailyEconomy.WeekRef.fromTotals(3, 30.0, 3.0, nowMs - 7 * day, nowMs, true);
    }
}
