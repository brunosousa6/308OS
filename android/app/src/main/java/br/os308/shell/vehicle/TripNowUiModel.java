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

    public TripNowUiModel(boolean available, String kmPerL, String km, String liters, boolean litersEstimated, String duration,
                          String cost, String eco, String range, String source, boolean simulated) {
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
