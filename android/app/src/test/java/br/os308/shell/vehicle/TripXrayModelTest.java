package br.os308.shell.vehicle;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import static br.os308.shell.vehicle.TripXrayModel.Tipo.*;
import static org.junit.Assert.*;

public class TripXrayModelTest {
    private static final double EPS = 1e-9;

    @Test public void classificaOsCincoTiposPeloInicioECobertura() {
        TripXrayModel model = model(
                segmento(0, 0, 1, 0.1, 1),
                segmento(1, 180_000, 1, 0.1, 1),
                segmento(2, 270_000, 1, 0.1, 1),
                segmento(3, 330_000, 0, 0.02, 0),
                segmento(4, 350_000, 1, 0, 0));
        assertEquals(PARTIDA, model.trechos.get(0).tipo);
        assertEquals(URBANO, model.trechos.get(1).tipo);
        assertEquals(ESTRADA, model.trechos.get(2).tipo);
        assertEquals(MARCHA_LENTA, model.trechos.get(3).tipo);
        assertEquals(SEM_SINAL, model.trechos.get(4).tipo);
        assertEquals(Long.valueOf(350_000), model.tempoMs);
        assertEquals(Long.valueOf(20_000), model.tempoParadoMs);
        assertNull(model.trechos.get(4).duracaoMs);
        assertEquals(Collections.singletonList(model.trechos.get(2)), model.filtrar(ESTRADA));
    }

    @Test public void lacunaDeIndicesNaoViraDuracaoNemApagaCoberturaConhecida() {
        TripXrayModel model = model(segmento(0, 0, 1, 0.1, 1), segmento(2, 600_000, 1, 0, 0));
        assertEquals(2, model.filtrar(SEM_SINAL).size());
        assertNull(model.tempoMs);
        assertNull(model.tempoParadoMs);
        assertEquals(50.0, model.percentualEstimado, EPS);
    }

    @Test public void ordenaTopTresPelaTaxaNaDistanciaCoberta() {
        TripXrayModel model = model(
                segmento(4, 400_000, 1, 0, 0),
                segmento(3, 300_000, 1, 0.2, 0.5),
                segmento(0, 0, 1, 0.07, 1),
                segmento(1, 100_000, 1, 0.15, 1),
                segmento(2, 200_000, 1, 0.2, 1));
        List<TripXrayModel.Trecho> top = model.maioresConsumos;
        assertEquals(3, top.size());
        assertEquals(3, top.get(0).segmento.idx);
        assertEquals(40, top.get(0).litrosPor100Km, EPS);
        assertEquals(2, top.get(1).segmento.idx);
        assertEquals(1, top.get(2).segmento.idx);
    }

    @Test public void somaCoberturaPonderadaECalculaCustoDosLitrosContabilizados() {
        TripXrayModel model = new TripXrayModel(Arrays.asList(
                segmento(0, 0, 3, 0.3, 2), segmento(1, 300_000, 1, 0, 0)), 5.0, null);
        assertEquals(4.0, model.distanciaKm, EPS);
        assertEquals(0.3, model.litros, EPS);
        assertEquals(1.5, model.custoBrl, EPS);
        assertEquals(15.0, model.litrosPor100Km, EPS);
        assertEquals(0.0, model.percentualOem, EPS);
        assertEquals(50.0, model.percentualEstimado, EPS);
        assertEquals(100.0, model.percentualOem + model.percentualEstimado + model.percentualSemSinal, EPS);
    }

    @Test public void usaContadoresExistentesEComparaComReferenciaDoMesmoMundo() {
        MyTrip viagem = new MyTrip();
        viagem.movingMs = 180_000;
        viagem.stoppedMs = 30_000;
        viagem.gapMs = 15_000;
        List<TripSegment> trechos = Collections.singletonList(segmento(0, 0, 2, 0.1, 2));
        DailyEconomy.WeekRef real = DailyEconomy.WeekRef.fromTotals(3, 45, 4.5, 0, 10, false);
        DailyEconomy.WeekRef simulada = DailyEconomy.WeekRef.fromTotals(3, 45, 4.5, 0, 10, true);
        TripXrayModel model = new TripXrayModel(trechos, null, real, viagem);
        assertEquals(Long.valueOf(225_000), model.tempoMs);
        assertEquals(Long.valueOf(30_000), model.tempoParadoMs);
        assertEquals(100.0, model.deltaSemanalPct, EPS);
        assertTrue(model.resumo().contains("+100,0%"));
        assertNull(new TripXrayModel(trechos, null, simulada).deltaSemanalPct);
    }

    @Test public void exportacoesSaoEstaveisComLocalePtBr() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("pt", "BR"));
            TripXrayModel model = model(segmento(0, 0, 1, 0.125, 1));
            assertEquals("xray/1\nindice,inicio_ms,tipo,duracao_ms,km,litros_estimados,km_estimados,l_100_km\n"
                    + "0,0,PARTIDA,,1.0,0.125,1.0,12.5\n", model.exportCsv());
            assertEquals("{\"versao\":\"xray/1\",\"km\":1.0,\"tempo_ms\":null,\"tempo_parado_ms\":null,"
                    + "\"litros_estimados\":0.125,\"custo_brl\":null,\"l_100_km\":12.5,\"pct_oem\":0.0,"
                    + "\"pct_estimado\":100.0,\"pct_sem_sinal\":0.0,\"delta_semanal_pct\":null,\"trechos\":["
                    + "{\"indice\":0,\"inicio_ms\":0,\"tipo\":\"PARTIDA\",\"duracao_ms\":null,\"km\":1.0,"
                    + "\"litros_estimados\":0.125,\"km_estimados\":1.0,\"l_100_km\":12.5}]}", model.exportJson());
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test public void viagemVaziaPreservaDadosIndisponiveis() {
        TripXrayModel model = model();
        assertTrue(model.trechos.isEmpty());
        assertTrue(model.maioresConsumos.isEmpty());
        assertEquals(0.0, model.distanciaKm, EPS);
        assertEquals(0.0, model.percentualSemSinal, EPS);
        assertNull(model.litrosPor100Km);
        assertNull(model.custoBrl);
        assertNull(model.tempoMs);
        assertTrue(model.resumo().contains("Nenhum trecho"));
        assertTrue(model.exportCsv().startsWith("xray/1\n"));
        assertTrue(model.exportJson().endsWith("\"trechos\":[]}"));
    }

    private static TripSegment segmento(int idx, long inicio, double km, double litros, double kmCobertos) {
        return new TripSegment(idx, inicio, km, litros, kmCobertos);
    }

    private static TripXrayModel model(TripSegment... trechos) {
        return new TripXrayModel(Arrays.asList(trechos), null, null);
    }
}
