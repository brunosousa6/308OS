package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Análise em memória dos trechos já gravados, com os litros originais. TripSegment não guarda
 * origem por trecho: a distância com combustível é sempre atribuída a ESTIMADO, conforme o
 * gravador OBD. A distância restante fica em SEM_SINAL. OEM agregado em MyTrip não é distribuído
 * entre os trechos. Temperatura e interrupções dentro de um trecho não são recuperáveis.
 */
public final class TripXrayModel {
    public static final String VERSION = "xray/1";
    /** Janela de partida, contada a partir do início registrado. */
    public static final long PARTIDA_MS = 180_000L;
    /** Estrada por velocidade média do trecho, uma aproximação que inclui pausas. */
    public static final double ESTRADA_KMH = 60.0;

    public enum Tipo { PARTIDA, URBANO, ESTRADA, MARCHA_LENTA, SEM_SINAL }

    public static final class Trecho {
        public final TripSegment segmento;
        public final Tipo tipo;
        /** Intervalo entre inícios consecutivos. Null quando o limite final é desconhecido. */
        public final Long duracaoMs;
        public final double kmEstimados;
        /** Usa a distância coberta pelo combustível e a suficiência de TripSegment. */
        public final Double litrosPor100Km;

        private Trecho(TripSegment segmento, Tipo tipo, Long duracaoMs, double kmEstimados) {
            this.segmento = segmento;
            this.tipo = tipo;
            this.duracaoMs = duracaoMs;
            this.kmEstimados = kmEstimados;
            litrosPor100Km = kmEstimados > 0 && !segmento.noData()
                    ? finito(100.0 * (segmento.fuelL / kmEstimados)) : null;
        }
    }

    public final List<Trecho> trechos;
    public final List<Trecho> maioresConsumos;
    public final double distanciaKm;
    /** Tempo da viagem via MyTrip, ou soma dos intervalos inferíveis entre trechos. */
    public final Long tempoMs;
    /** Tempo parado via MyTrip, ou soma dos intervalos identificáveis em marcha lenta. */
    public final Long tempoParadoMs;
    /** Litros estimados contabilizados nos trechos, inclusive quando a cobertura é parcial. */
    public final double litros;
    /** Preço fornecido aplicado aos litros contabilizados. Pode representar custo parcial. */
    public final Double custoBrl;
    /** Média na distância coberta. Null quando não há base para a taxa. */
    public final Double litrosPor100Km;
    /** Cobertura por distância. Sem distância, os três percentuais são zero. */
    public final double percentualOem = 0.0;
    public final double percentualEstimado;
    public final double percentualSemSinal;
    /** Variação em km/L, como em EcoWeekly. Positivo indica melhor economia. */
    public final Double deltaSemanalPct;

    /** Analisa trechos de uma viagem real, como os fornecidos por MyTripRecorder. */
    public TripXrayModel(List<TripSegment> segmentos, Double precoPorLitro, DailyEconomy.WeekRef referencia) {
        this(segmentos, precoPorLitro, referencia, null);
    }

    /**
     * Aceita a viagem correspondente para usar seus contadores existentes de duração e parada.
     * Distância, litros e médias continuam no recorte dos trechos fornecidos. O preço opcional
     * serve apenas para a análise, sem alterar os custos e litros do histórico.
     */
    public TripXrayModel(List<TripSegment> segmentos, Double precoPorLitro,
                         DailyEconomy.WeekRef referencia, MyTrip viagem) {
        List<TripSegment> ordenados = new ArrayList<>(segmentos);
        Collections.sort(ordenados, Comparator.comparingInt(s -> s.idx));
        List<Trecho> analisados = new ArrayList<>();
        List<Trecho> ranking = new ArrayList<>();
        long inicio = viagem == null ? (ordenados.isEmpty() ? 0 : ordenados.get(0).startMs) : viagem.startMs;
        Long tempoConhecido = null;
        Long paradoConhecido = null;
        double distancia = 0;
        double coberta = 0;
        double combustivel = 0;
        double litrosDaMedia = 0;
        for (int i = 0; i < ordenados.size(); i++) {
            TripSegment segmento = ordenados.get(i);
            TripSegment proximo = i + 1 < ordenados.size() ? ordenados.get(i + 1) : null;
            Long duracao = duracao(segmento, proximo);
            double km = quantidade(segmento.km);
            double kmEstimados = Math.min(km, quantidade(segmento.fuelKm));
            double fuel = quantidade(segmento.fuelL);
            boolean indiceAusente = proximo != null && (long) proximo.idx > (long) segmento.idx + 1;
            Tipo tipo = classificar(segmento.startMs - inicio, duracao, km, kmEstimados, fuel, indiceAusente);
            Trecho trecho = new Trecho(segmento, tipo, duracao, kmEstimados);
            analisados.add(trecho);
            if (trecho.litrosPor100Km != null) ranking.add(trecho);
            if (duracao != null) {
                tempoConhecido = (tempoConhecido == null ? 0 : tempoConhecido) + duracao;
                if (tipo == Tipo.MARCHA_LENTA) {
                    paradoConhecido = (paradoConhecido == null ? 0 : paradoConhecido) + duracao;
                }
            }
            distancia += km;
            coberta += kmEstimados;
            combustivel += fuel;
            if (kmEstimados > 0 || km == 0) litrosDaMedia += fuel;
        }
        Collections.sort(ranking, (a, b) -> Double.compare(b.litrosPor100Km, a.litrosPor100Km));
        trechos = Collections.unmodifiableList(analisados);
        maioresConsumos = Collections.unmodifiableList(new ArrayList<>(ranking.subList(0, Math.min(3, ranking.size()))));
        distanciaKm = distancia;
        tempoMs = viagem == null ? tempoConhecido : Long.valueOf(viagem.durationMs());
        tempoParadoMs = viagem == null || viagem.stoppedMs < 0 ? paradoConhecido : Long.valueOf(viagem.stoppedMs);
        litros = combustivel;
        custoBrl = positivo(precoPorLitro) && litros > 0 ? finito(litros * precoPorLitro) : null;
        litrosPor100Km = coberta > 0 ? finito(100.0 * (litrosDaMedia / coberta)) : null;
        percentualEstimado = distancia > 0 ? Math.min(100.0, (coberta / distancia) * 100.0) : 0.0;
        percentualSemSinal = distancia > 0 ? 100.0 - percentualEstimado : 0.0;
        boolean simulada = viagem != null && viagem.simulated;
        deltaSemanalPct = referencia != null && referencia.simulated == simulada
                && positivo(referencia.kmPerL) && positivo(litrosPor100Km)
                ? finito((100.0 / litrosPor100Km / referencia.kmPerL - 1.0) * 100.0) : null;
    }

    private static Long duracao(TripSegment atual, TripSegment proximo) {
        // Pular um índice ou voltar no relógio invalida a duração do trecho anterior.
        if (proximo == null || (long) proximo.idx != (long) atual.idx + 1 || proximo.startMs <= atual.startMs) return null;
        return proximo.startMs - atual.startMs;
    }

    private static Tipo classificar(long desdeInicio, Long duracao, double km, double kmEstimados,
                                    double fuel, boolean indiceAusente) {
        // Combustível positivo sem deslocamento é o indício disponível de marcha lenta.
        if (indiceAusente || (km > 0 && kmEstimados == 0)) return Tipo.SEM_SINAL;
        if (km == 0) return fuel > 0 ? Tipo.MARCHA_LENTA : Tipo.SEM_SINAL;
        if (desdeInicio >= 0 && desdeInicio < PARTIDA_MS) return Tipo.PARTIDA;
        if (duracao == null) return Tipo.SEM_SINAL;
        return km / (duracao / 3_600_000.0) >= ESTRADA_KMH ? Tipo.ESTRADA : Tipo.URBANO;
    }

    private static Double finito(double valor) {
        return Double.isNaN(valor) || Double.isInfinite(valor) ? null : Double.valueOf(valor);
    }

    private static boolean positivo(Double valor) {
        return valor != null && valor > 0.0 && !valor.isInfinite();
    }

    private static double quantidade(double valor) {
        return positivo(valor) ? valor : 0.0;
    }

    public List<Trecho> filtrar(Tipo tipo) {
        List<Trecho> resultado = new ArrayList<>();
        for (Trecho trecho : trechos) {
            if (trecho.tipo == tipo) resultado.add(trecho);
        }
        return Collections.unmodifiableList(resultado);
    }

    public String resumo() {
        if (trechos.isEmpty()) return "Nenhum trecho disponível. A análise depende dos trechos registrados.";
        Locale ptBr = new Locale("pt", "BR");
        String distancia = String.format(ptBr, "Os trechos registrados somam %.2f km.", distanciaKm);
        String consumo = litrosPor100Km == null ? " A média de consumo está indisponível."
                : String.format(ptBr, " A média estimada é de %.2f L/100 km, com %.1f%% da distância coberta.",
                        litrosPor100Km, percentualEstimado);
        String semana = deltaSemanalPct == null ? ""
                : String.format(ptBr, " A variação em km/L frente à referência semanal é de %+.1f%%.", deltaSemanalPct);
        return distancia + consumo + semana;
    }

    /** Exporta os trechos em ordem de índice. Valores indisponíveis ficam em branco. */
    public String exportCsv() {
        StringBuilder csv = new StringBuilder(VERSION)
                .append("\nindice,inicio_ms,tipo,duracao_ms,km,litros_estimados,km_estimados,l_100_km\n");
        for (Trecho trecho : trechos) {
            TripSegment s = trecho.segmento;
            csv.append(s.idx).append(',').append(s.startMs).append(',').append(trecho.tipo).append(',')
                    .append(trecho.duracaoMs == null ? "" : trecho.duracaoMs).append(',')
                    .append(quantidade(s.km)).append(',').append(quantidade(s.fuelL)).append(',')
                    .append(trecho.kmEstimados).append(',')
                    .append(trecho.litrosPor100Km == null ? "" : trecho.litrosPor100Km).append('\n');
        }
        return csv.toString();
    }

    /** Exporta totais e trechos, com números independentes da configuração regional. */
    public String exportJson() {
        StringBuilder json = new StringBuilder("{\"versao\":\"").append(VERSION)
                .append("\",\"km\":").append(distanciaKm).append(",\"tempo_ms\":").append(tempoMs)
                .append(",\"tempo_parado_ms\":").append(tempoParadoMs).append(",\"litros_estimados\":").append(litros)
                .append(",\"custo_brl\":").append(custoBrl).append(",\"l_100_km\":").append(litrosPor100Km)
                .append(",\"pct_oem\":").append(percentualOem).append(",\"pct_estimado\":").append(percentualEstimado)
                .append(",\"pct_sem_sinal\":").append(percentualSemSinal)
                .append(",\"delta_semanal_pct\":").append(deltaSemanalPct).append(",\"trechos\":[");
        for (int i = 0; i < trechos.size(); i++) {
            if (i > 0) json.append(',');
            Trecho trecho = trechos.get(i);
            TripSegment s = trecho.segmento;
            json.append("{\"indice\":").append(s.idx).append(",\"inicio_ms\":").append(s.startMs)
                    .append(",\"tipo\":\"").append(trecho.tipo).append("\",\"duracao_ms\":").append(trecho.duracaoMs)
                    .append(",\"km\":").append(quantidade(s.km)).append(",\"litros_estimados\":").append(quantidade(s.fuelL))
                    .append(",\"km_estimados\":").append(trecho.kmEstimados)
                    .append(",\"l_100_km\":").append(trecho.litrosPor100Km).append('}');
        }
        return json.append("]}").toString();
    }
}
