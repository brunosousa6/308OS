package br.os308.shell.vehicle;

/**
 * Contrato Cockpit V3 (etapa 1): "Minha viagem" agora, já formatada em pt-BR, para a Home V3 e para a coluna do Android Auto
 * dividido ({@code AaTripColumn}). Um só cálculo: vem de {@link TripStats.Current} (MyTripRecorder + CalibrationLedger) e do
 * mesmo {@link EcoWeekly.Result} da Home. Montado por {@code TripNowPresenter}. Campo sem dado = "—" (nunca 0 inventado).
 */
public final class TripNowUiModel {
    /** Há viagem aberta com dados. */
    public final boolean available;
    /** "8,9" km/L, "—". */
    public final String kmPerL;
    /** "32,4" km, "—". */
    public final String km;
    /** "3,6" L, "—"; {@link #litersEstimated} = parte estimada (exibir "~"). */
    public final String liters;
    public final boolean litersEstimated;
    /** "00:42". */
    public final String duration;
    /** "R$ 21,50" só com preço conhecido; null = sem preço (não mostrar custo). */
    public final String cost;
    /** Estado ECO curto ("8,4% melhor", "Na sua média", "Formando sua média"…), mesmo resultado da Home. */
    public final String eco;
    /** Autonomia secundária ("115 km · há 8 min"), null quando indisponível. */
    public final String range;
    /** Uma linha curta de origem/qualidade ("Carro · estimado", "SIMULADO"). */
    public final String source;
    public final boolean simulated;
    // ---- acrescentados pela etapa 4 (a construção de 11 argumentos continua valendo, com estes em valor neutro)
    /** Unidade do consumo: "km/L" ou "L/h" (viagem só em marcha lenta: km/L não se aplica). */
    public final String consumptionUnit;
    /** Parado com motor ligado, sem distância ainda. */
    public final boolean idle;
    /** Dado vencido/sem leitura recente (a UI deve atenuar; os números nunca viram 0). */
    public final boolean stale;
    /** {@link #cost} cobre só parte dos litros (preço conhecido em parte da viagem): exibir "parcial". */
    public final boolean costPartial;
    /** Tom do ECO: "good", "normal", "warn" ou "neutral" (a cor nunca é o único canal: o texto já diz o estado). */
    public final String ecoTone;

    public TripNowUiModel(boolean available, String kmPerL, String km, String liters, boolean litersEstimated, String duration,
                          String cost, String eco, String range, String source, boolean simulated) {
        this(available, kmPerL, km, liters, litersEstimated, duration, cost, eco, range, source, simulated, "km/L", false, false, false, "neutral");
    }

    public TripNowUiModel(boolean available, String kmPerL, String km, String liters, boolean litersEstimated, String duration,
                          String cost, String eco, String range, String source, boolean simulated,
                          String consumptionUnit, boolean idle, boolean stale, boolean costPartial, String ecoTone) {
        this.consumptionUnit = consumptionUnit;
        this.idle = idle;
        this.stale = stale;
        this.costPartial = costPartial;
        this.ecoTone = ecoTone;
        this.available = available;
        this.kmPerL = kmPerL;
        this.km = km;
        this.liters = liters;
        this.litersEstimated = litersEstimated;
        this.duration = duration;
        this.cost = cost;
        this.eco = eco;
        this.range = range;
        this.source = source;
        this.simulated = simulated;
    }
}
