package br.os308.shell;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import br.os308.shell.screens.DiagScreen;
import br.os308.shell.screens.HistoryScreen;
import br.os308.shell.screens.TripCostChart;
import br.os308.shell.screens.TripCostScreen;
import br.os308.shell.vehicle.TripStats;

/**
 * C34: "Minhas viagens" e "Viagens e Custos" viraram a tela única Viagens; as rotas antigas continuam valendo. Também cobre o
 * deslize que muda o período, a coluna tocada do gráfico e o menu do Diagnóstico (Caixa CAN só com a chave ligada).
 */
public class ViagensRoutesTest {
    @Test public void rotaAntigaTripcostCaiNaTelaViagens() {
        assertEquals("tripcost", TripCostScreen.ROUTE);
        assertEquals("history", TripCostScreen.TARGET_SCREEN);
        assertTrue(HistoryScreen.isOldRoute("tripcost"));
        assertEquals("history", HistoryScreen.routeScreen("tripcost"));
        assertEquals(HistoryScreen.PAGE_CHARTS, HistoryScreen.routePage("tripcost"));   // abria no Diário de 7 barras
    }

    @Test public void historyDiagETripAbSeguemInalteradas() {
        for (String r : new String[] {"history", "diag", "trip", "tripab", "bordo", "calib", "canbox", "home"}) {
            assertFalse(r, HistoryScreen.isOldRoute(r));
            assertEquals(r, HistoryScreen.routeScreen(r));   // Trip A/B (painel) continua tela própria
            assertEquals(r, -1, HistoryScreen.routePage(r));
        }
    }

    @Test public void rotaNulaOuVaziaNaoEOld() {
        assertFalse(HistoryScreen.isOldRoute(null));
        assertFalse(HistoryScreen.isOldRoute(""));
        assertEquals(-1, HistoryScreen.routePage(null));
        assertNull(HistoryScreen.routeScreen(null));
    }

    @Test public void paginasDaTelaUnica() {
        assertArrayEquals(new String[] {"Viagem atual", "Lista", "Resumo", "Gráficos"}, HistoryScreen.PAGES);
        assertEquals(HistoryScreen.PAGES.length, HistoryScreen.PAGE_CHARTS + 1);
    }

    @Test public void paginaDeAberturaPedidoDaHomeVence() {
        assertEquals(HistoryScreen.PAGE_CURRENT, HistoryScreen.openingPage(true, HistoryScreen.PAGE_CHARTS, HistoryScreen.PAGE_SUM));
        assertEquals(HistoryScreen.PAGE_CHARTS, HistoryScreen.openingPage(false, HistoryScreen.PAGE_CHARTS, HistoryScreen.PAGE_LIST));
        assertEquals(HistoryScreen.PAGE_LIST, HistoryScreen.openingPage(false, -1, HistoryScreen.PAGE_LIST));   // sem rota: a última usada
    }

    @Test public void deslizeMudaPeriodoSemDarAVolta() {
        assertEquals(TripStats.Window.DAYS_7, HistoryScreen.stepWindow(TripStats.Window.TODAY, 1));
        assertEquals(TripStats.Window.DAYS_30, HistoryScreen.stepWindow(TripStats.Window.DAYS_7, 1));
        assertEquals(TripStats.Window.ALL, HistoryScreen.stepWindow(TripStats.Window.DAYS_30, 1));
        assertEquals(TripStats.Window.ALL, HistoryScreen.stepWindow(TripStats.Window.ALL, 1));      // ponta: fica
        assertEquals(TripStats.Window.TODAY, HistoryScreen.stepWindow(TripStats.Window.TODAY, -1)); // ponta: fica
        assertEquals(TripStats.Window.DAYS_7, HistoryScreen.stepWindow(TripStats.Window.DAYS_30, -1));
    }

    @Test public void colunaTocadaDoGrafico() {
        assertEquals(0, TripCostChart.slotAt(10f, 10f, 110f, 10));
        assertEquals(4, TripCostChart.slotAt(55f, 10f, 110f, 10));
        assertEquals(9, TripCostChart.slotAt(109.9f, 10f, 110f, 10));
        assertEquals(-1, TripCostChart.slotAt(9f, 10f, 110f, 10));     // antes do eixo
        assertEquals(-1, TripCostChart.slotAt(110f, 10f, 110f, 10));   // depois da última
        assertEquals(-1, TripCostChart.slotAt(50f, 10f, 110f, 0));     // sem colunas
    }

    @Test public void direcaoDoDeslize() {
        float min = 96f;
        assertEquals(1, TripCostChart.swipeDir(-150f, 10f, min));    // para a esquerda: período maior
        assertEquals(-1, TripCostChart.swipeDir(150f, -10f, min));   // para a direita: período menor
        assertEquals(0, TripCostChart.swipeDir(-50f, 0f, min));      // curto: é toque
        assertEquals(0, TripCostChart.swipeDir(-150f, 100f, min));   // mais vertical que horizontal
    }

    @Test public void menuDoDiagnosticoComCaixaCanDesligadaDeFabrica() {
        List<String[]> m = DiagScreen.menu(false);
        assertEquals(8, m.size());
        for (String[] it : m) assertFalse(it[1], "canbox".equals(it[0]) || "Caixa CAN".equals(it[1]));
        assertEquals("Manutenção", m.get(0)[1]);
        assertEquals("Sistema", m.get(m.size() - 1)[1]);
    }

    @Test public void menuDoDiagnosticoComCaixaCanLigada() {
        List<String[]> m = DiagScreen.menu(true);
        String[] titulos = {"Manutenção", "Gráficos", "Calibração", "Elétrica", "Caixa-preta", "Caixa CAN", "Volante", "OBD", "Sistema"};
        assertEquals(titulos.length, m.size());
        for (int i = 0; i < titulos.length; i++) assertEquals(titulos[i], m.get(i)[1]);
        assertEquals("canbox", m.get(5)[0]);
        assertEquals("blackbox", m.get(4)[0]);
        assertEquals(DiagScreen.PAGE_OBD, m.get(7)[0]);
        assertEquals(DiagScreen.PAGE_SYSTEM, m.get(8)[0]);
    }

    @Test public void menuDoDiagnosticoComDesempenhoEKitLigados() {
        List<String[]> m = DiagScreen.menu(false, true, true);
        String[] rotas = {"maint", "charts", "calib", "elechealth", "enginehealth", "perf", "kit", "brakes", "tyres", "climate", "blackbox", "wheelctl", DiagScreen.PAGE_OBD, DiagScreen.PAGE_SYSTEM};
        assertEquals(rotas.length, m.size());
        for (int i = 0; i < rotas.length; i++) assertEquals(rotas[i], m.get(i)[0]);
    }
}
