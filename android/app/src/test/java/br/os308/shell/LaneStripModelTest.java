package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.navigation.NavigationSnapshot;
import br.os308.shell.navigation.NavigationSnapshot.Maneuver;
import br.os308.shell.navigation.NavigationSnapshot.Status;
import br.os308.shell.navigation.NavigationUiPolicy;
import br.os308.shell.navigation.NavigationUiPolicy.LaneStripModel;
import br.os308.shell.navigation.NavigationUiPolicy.Model;

/**
 * C20: faixas, chegada e distância total da navegação. O modelo puro (sem android.*) decide tudo; a View só desenha.
 * Sem dado do telefone nada aparece (nada é deduzido) e trocar de manobra derruba a viagem/faixas da manobra anterior
 * na hora. Faixas: números compactos, no máximo 8, recomendada marcada — e só abaixo de 1 km da manobra.
 */
public class LaneStripModelTest {
    private static final long T = 1_000_000L, S = 7L, TRIP_T = T + 50L;
    private static final int REC = LaneStripModel.RECOMMENDED_FLAG;

    private static NavigationSnapshot snap(Status st, Maneuver m, int dist, String road) {
        return new NavigationSnapshot(NavigationSnapshot.Source.ANDROID_AUTO, st, m, dist, "", road, 0, T, S, false);
    }

    private static NavigationSnapshot.Trip trip(String eta, int total, int[] lanes, String maneuverKey) {
        return new NavigationSnapshot.Trip(eta, total, lanes, maneuverKey, TRIP_T, S);
    }

    private static Model render(NavigationSnapshot s, NavigationSnapshot.Trip t, long now) {
        return NavigationUiPolicy.render(s, t, now, S, true, false);
    }

    // ---- faixas (LaneStripModel puro) ----

    @Test public void semFaixasOuSemDistanciaDaManobraFicaOculta() {
        assertFalse(LaneStripModel.of(null, 400).visible());
        assertFalse(LaneStripModel.of(new int[0], 400).visible());
        assertFalse("distância desconhecida: não se adivinha 'perto'", LaneStripModel.of(new int[]{1, 4}, -1).visible());
        assertEquals(LaneStripModel.HIDDEN, LaneStripModel.of(new int[]{1}, 1_000));
    }

    @Test public void faixasSoAparecemAbaixoDeUmQuilometroDaManobra() {
        int[] lanes = {1, 4 | REC, 5};
        assertTrue(LaneStripModel.of(lanes, 0).visible());        // na manobra
        assertTrue(LaneStripModel.of(lanes, 999).visible());
        assertFalse("a partir de 1 km é via que o motorista ainda não vê", LaneStripModel.of(lanes, 1_000).visible());
        assertFalse(LaneStripModel.of(lanes, 1_200).visible());
    }

    @Test public void decodificaDirecoesNaOrdemFisicaDaViaEMarcaARecomendada() {
        LaneStripModel m = LaneStripModel.of(new int[]{1, 4 | REC, 5}, 400);
        assertTrue(m.visible());
        assertEquals(3, m.count());
        assertTrue(java.util.Arrays.equals(new int[]{1, 4, 5}, m.shapes));
        assertFalse(m.recommended[0]);
        assertTrue(m.recommended[1]);
        assertFalse(m.recommended[2]);
        assertEquals("Faixas: frente, esquerda e direita; recomendada: a 2ª", m.contentDescription());
    }

    @Test public void faixaSemDirecaoConhecidaFicaNeutraNaPosicao() {
        LaneStripModel m = LaneStripModel.of(new int[]{0, 4 | REC, 13 | REC}, 300);
        assertEquals("sem direção: neutra, nunca inventada", LaneStripModel.SHAPE_UNKNOWN, m.shapes[0]);
        assertEquals(LaneStripModel.SHAPE_LEFT, m.shapes[1]);
        assertEquals("código fora do contrato: neutra", LaneStripModel.SHAPE_UNKNOWN, m.shapes[2]);
        assertTrue("a marca de recomendada sobrevive sem direção", m.recommended[2]);
        assertEquals("desconhecida", LaneStripModel.shapeName(LaneStripModel.SHAPE_UNKNOWN));
    }

    @Test public void noMaximoOitoFaixas() {
        int[] ten = {1, 1, 1, 1, 1, 1, 1, 1, 1, 1};
        assertEquals(LaneStripModel.MAX_LANES, LaneStripModel.of(ten, 300).count());
    }

    @Test public void duasRecomendadasEntramNaDescricao() {
        LaneStripModel m = LaneStripModel.of(new int[]{1 | REC, 4 | REC, 5}, 300);
        assertEquals("Faixas: frente, esquerda e direita; recomendadas: a 1ª e a 2ª", m.contentDescription());
    }

    // ---- chegada e distância total (linha de cima) ----

    @Test public void chegadaEDistanciaTotalMontamALinhaDeCima() {
        NavigationSnapshot s = snap(Status.CONFIRMED, Maneuver.LEFT, 320, "Av. República");
        assertEquals("Chegada 14:32 · 128 km", render(s, trip("14:32", 128_000, new int[0], s.maneuverKey()), T + 500).tripText);
        assertEquals("Chegada 14:32 · 850 m", render(s, trip("14:32", 850, new int[0], s.maneuverKey()), T + 500).tripText);
        assertEquals("1,2 km", render(s, trip("", 1_240, new int[0], s.maneuverKey()), T + 500).tripText);
        assertEquals("12 km", render(s, trip("", 12_000, new int[0], s.maneuverKey()), T + 500).tripText);
        assertEquals("só a hora que o telefone mandou", "Chegada 9:15", render(s, trip("9:15", -1, new int[0], s.maneuverKey()), T + 500).tripText);
    }

    @Test public void semDadoDoTelefoneNadaDeViagemNemFaixa() {
        NavigationSnapshot s = snap(Status.CONFIRMED, Maneuver.LEFT, 320, "Av. República");
        assertEquals("", render(s, NavigationSnapshot.Trip.NONE, T + 500).tripText);   // evento irmão nunca chegou
        assertFalse(render(s, NavigationSnapshot.Trip.NONE, T + 500).lanes.visible());
        assertEquals("", render(s, null, T + 500).tripText);
        Model vazio = render(s, trip("", -1, new int[0], s.maneuverKey()), T + 500);   // chegou sem dado nenhum
        assertEquals("", vazio.tripText);
        assertFalse(vazio.lanes.visible());
        Model antigo = NavigationUiPolicy.render(s, T + 500, S, true, false);          // render de antes do C20 segue limpo
        assertEquals("", antigo.tripText);
        assertFalse(antigo.lanes.visible());
        assertTrue("a orientação de sempre continua de pé", antigo.visible());
    }

    // ---- aceite: trocar de manobra limpa as faixas antigas na hora ----

    @Test public void trocarDeManobraDerrubaViagemEFaixasNaHora() {
        NavigationSnapshot left = snap(Status.CONFIRMED, Maneuver.LEFT, 400, "Av. República");
        int[] lanes = {1, 4 | REC, 5};
        Model antes = render(left, trip("14:32", 128_000, lanes, left.maneuverKey()), T + 500);
        assertEquals("Chegada 14:32 · 128 km", antes.tripText);
        assertTrue(antes.lanes.visible());

        NavigationSnapshot right = snap(Status.CONFIRMED, Maneuver.RIGHT, 300, "Av. República");
        Model depois = render(right, trip("14:32", 128_000, lanes, left.maneuverKey()), T + 600);
        assertEquals("viagem da manobra anterior não aparece", "", depois.tripText);
        assertFalse("faixas da manobra anterior não aparecem", depois.lanes.visible());

        Model renovada = render(right, trip("14:33", 127_000, new int[]{5 | REC}, right.maneuverKey()), T + 700);
        assertEquals("Chegada 14:33 · 127 km", renovada.tripText);
        assertTrue(renovada.lanes.visible());
        assertTrue(renovada.lanes.recommended[0]);
    }

    @Test public void viagemVelhaDeOutraSessaoOuComRelogioVoltadoSome() {
        NavigationSnapshot s = snap(Status.CONFIRMED, Maneuver.LEFT, 400, "Av.");
        NavigationSnapshot.Trip t = trip("14:32", 128_000, new int[]{1 | REC}, s.maneuverKey());
        long velha = TRIP_T + NavigationUiPolicy.MAX_AGE_MS + 1;
        assertEquals("", render(s, t, velha).tripText);
        assertFalse(render(s, t, velha).lanes.visible());
        NavigationSnapshot.Trip outraSessao = new NavigationSnapshot.Trip("14:32", 128_000, new int[]{1 | REC}, s.maneuverKey(), TRIP_T, S + 1);
        assertEquals("", render(s, outraSessao, T + 500).tripText);
        assertFalse(render(s, outraSessao, T + 500).lanes.visible());
        assertEquals("relógio voltou", "", render(s, t, TRIP_T - 1).tripText);
    }

    @Test public void semSessaoReOuChamadaNemViagemNemFaixa() {
        NavigationSnapshot s = snap(Status.CONFIRMED, Maneuver.LEFT, 400, "Av.");
        NavigationSnapshot.Trip t = trip("14:32", 128_000, new int[]{1 | REC}, s.maneuverKey());
        assertFalse(NavigationUiPolicy.render(s, t, T + 500, S, false, false).visible());   // sessão caiu
        assertFalse(NavigationUiPolicy.render(s, t, T + 500, S, true, true).visible());     // ré/chamada
        assertEquals("", NavigationUiPolicy.render(s, t, T + 500, S, true, true).tripText);
        assertFalse(NavigationUiPolicy.render(s, t, T + 500, S, true, true).lanes.visible());
    }

    @Test public void rotaEncerradaOuRecalculandoDerrubaTudo() {
        NavigationSnapshot ended = snap(Status.ENDED, Maneuver.LEFT, 400, "Av.");
        Model m = render(ended, trip("14:32", 128_000, new int[]{1 | REC}, ended.maneuverKey()), T + 500);
        assertFalse(m.visible());
        assertEquals("", m.tripText);
        assertFalse(m.lanes.visible());
        NavigationSnapshot rerouting = snap(Status.REROUTING, Maneuver.LEFT, 400, "Av.");
        Model r = render(rerouting, trip("14:32", 128_000, new int[]{1 | REC}, rerouting.maneuverKey()), T + 500);
        assertEquals("Recalculando rota", r.title);
        assertEquals("", r.tripText);
        assertFalse(r.lanes.visible());
    }

    @Test public void orientacaoVencidaPerdeTambémViagemEFaixas() {
        NavigationSnapshot s = snap(Status.CONFIRMED, Maneuver.LEFT, 400, "Av.");
        NavigationSnapshot.Trip t = trip("14:32", 128_000, new int[]{1 | REC}, s.maneuverKey());
        Model m = render(s, t, T + NavigationUiPolicy.MAX_AGE_MS + 1);
        assertTrue("rota confirmada sobrevive neutra", m.visible());
        assertTrue(m.stale);
        assertEquals("", m.tripText);
        assertFalse("faixa congelada de giro antigo, nunca", m.lanes.visible());
    }
}
