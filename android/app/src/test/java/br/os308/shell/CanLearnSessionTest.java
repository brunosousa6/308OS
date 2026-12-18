package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

import br.os308.shell.vehicle.CanLearnSession;

/**
 * C40 — sessão de aprendizado: fases por tempo (10 s) e confirmação, classificação do quadro pelo instante da
 * PUBLICAÇÃO (não pelo refresh), fundo do silêncio separado da janela ativa, candidato só quando o MESMO hex
 * aparece nas 3 repetições e nos dois sentidos em cada uma, veredito "por esta caixa não dá" quando nada é
 * enviado e pistas TX sem eco nunca viram candidato. Puro (JVM, relógio falso); ao vivo na central segue
 * NÃO_TESTADO_CARRO. Os hex de exemplo vêm de código/field confirmados: {@code FD068241C9} e {@code FD06822AA}
 * são os quadros 0x82 derivados do peugeot.raise (docs/research/RAISE_COMANDOS_APRENDIDOS.md §C–D) e
 * {@code FD093400670029003D0A} é o Trip A real do RaiseFrameBookTest (RX da caixa).
 */
public class CanLearnSessionTest {

    private static final CanLearnSession.Direction TX = CanLearnSession.Direction.NWD_TO_BOX;
    private static final CanLearnSession.Direction RX = CanLearnSession.Direction.BOX_TO_NWD;

    private final FakeMono mono = new FakeMono(1_000_000L);
    private final CanLearnSession s = new CanLearnSession(mono);

    private void passSilence() { mono.advance(CanLearnSession.SILENCE_MS); }

    private void feed(String hex, CanLearnSession.Direction d) { s.onFrame(hex, d, mono.nowMs(), false); }

    // ------------------------------------------------------------------ roteiro (tempo + confirmação)

    @Test public void roteiroAvancaComTempoEConfirmacoes() {
        s.start();
        CanLearnSession.Snapshot a = s.snap();
        assertEquals(CanLearnSession.Phase.SILENCE_BEFORE, a.phase);
        assertEquals(1, a.repetition);
        assertEquals("silêncio inteiro por contar", CanLearnSession.SILENCE_MS, a.silenceLeftMs);
        mono.advance(CanLearnSession.SILENCE_MS - 1);
        assertEquals("1 ms antes: ainda silêncio", CanLearnSession.Phase.SILENCE_BEFORE, s.snap().phase);
        mono.advance(1);
        CanLearnSession.Snapshot b = s.snap();
        assertEquals("10 s venceram: janela de mudar", CanLearnSession.Phase.CHANGE, b.phase);
        assertEquals(0L, b.silenceLeftMs);
        assertTrue(s.confirmChange());
        assertEquals(CanLearnSession.Phase.SILENCE_MID, s.snap().phase);
        assertFalse("confirmar de novo fora da fase: ignorado", s.confirmChange());
        assertFalse("desfazer fora da fase: ignorado", s.confirmUndo());
        passSilence();
        assertEquals(CanLearnSession.Phase.UNDO, s.snap().phase);
        assertTrue(s.confirmUndo());
        CanLearnSession.Snapshot r2 = s.snap();
        assertEquals("repetição seguinte", 2, r2.repetition);
        assertEquals(CanLearnSession.Phase.SILENCE_BEFORE, r2.phase);
        passSilence();
        assertTrue(s.confirmChange());
        passSilence();
        assertTrue(s.confirmUndo());
        passSilence();
        assertTrue(s.confirmChange());
        passSilence();
        assertTrue(s.confirmUndo());
        CanLearnSession.Snapshot done = s.snap();
        assertEquals(CanLearnSession.Phase.DONE, done.phase);
        assertEquals(3, done.repetition);
        assertEquals(CanLearnSession.Verdict.NOTHING_SENT, done.verdict);
    }

    @Test public void quadroPertenceAFaseDaPublicacaoNaoDaObservacao() {
        s.start();
        passSilence();   // fase CHANGE
        long pub = mono.nowMs();
        mono.advance(2_000);   // o quadro já saiu; o usuário demora um pouco para confirmar
        assertTrue(s.confirmChange());
        passSilence();   // fase UNDO: o quadro só chega ao refresh DEPOIS disso
        s.onFrame("FD068241C9", TX, pub, false);
        CanLearnSession.Snapshot v = s.snap();
        assertEquals("publicado na janela de mudar: é dela", 1, v.reps.get(0).changeTx.size());
        assertTrue(v.reps.get(0).changeTx.contains("FD068241C9"));
        assertTrue(v.reps.get(0).undoTx.isEmpty());
    }

    @Test public void silencioEFundoJanelaAtivaEObservacao() {
        s.start();
        feed("FD093400670029003D0A", RX);   // silêncio: fundo
        passSilence();
        feed("FD093400670029003D0A", RX);   // janela de mudar: observação
        s.confirmChange();
        CanLearnSession.Snapshot v = s.snap();
        assertEquals("quadro do silêncio fica no fundo", 1, v.reps.get(0).silenceArrivals);
        assertEquals(1, v.reps.get(0).silenceDistinct);
        assertEquals("quadro da janela ativa é observação", 1, v.reps.get(0).changeRx.size());
        passSilence();
        feed("FD068241C9", TX);   // janela de desfazer
        s.confirmUndo();
        v = s.snap();
        assertTrue(v.reps.get(0).undoTx.contains("FD068241C9"));
        assertEquals(2, v.reps.size());   // o undo abriu a repetição 2
    }

    // ------------------------------------------------------------------ candidato (regra do card: nas 3, nos dois sentidos)

    @Test public void candidatoAparecendoNas3ENosDoisSentidos() {
        s.start();
        for (int i = 0; i < 3; i++) {
            passSilence();
            feed("FD068241C9", TX);
            feed("FD068241C9", RX);   // eco da caixa com o MESMO hex
            s.confirmChange();
            passSilence();
            feed("FD068241C9", TX);
            feed("FD068241C9", RX);
            s.confirmUndo();
        }
        CanLearnSession.Snapshot v = s.snap();
        assertEquals(CanLearnSession.Phase.DONE, v.phase);
        assertEquals(CanLearnSession.Verdict.CANDIDATE_FOUND, v.verdict);
        assertEquals(1, v.candidates.size());
        assertEquals("FD068241C9", v.candidates.get(0));
        assertTrue("com eco nas 3 não sobra pista", v.txAlwaysNoEcho.isEmpty());
    }

    @Test public void periodicoSoRxNuncaViraCandidatoERegistraNadaEnviado() {
        s.start();
        for (int i = 0; i < 3; i++) {
            passSilence();
            feed("FD093400670029003D0A", RX);   // o 0x33 periódico chega também na janela ativa
            s.confirmChange();
            passSilence();
            feed("FD093400670029003D0A", RX);
            s.confirmUndo();
        }
        CanLearnSession.Snapshot v = s.snap();
        assertEquals("só caixa → NWD: não é candidato", 0, v.candidates.size());
        assertEquals(CanLearnSession.Verdict.NOTHING_SENT, v.verdict);
        assertTrue(v.txAlwaysNoEcho.isEmpty());
    }

    @Test public void txNas3SemEcoEPistaNuncaCandidato() {
        s.start();
        for (int i = 0; i < 3; i++) {
            passSilence();
            feed("FD068241C9", TX);
            s.confirmChange();
            passSilence();
            s.confirmUndo();
        }
        CanLearnSession.Snapshot v = s.snap();
        assertEquals(0, v.candidates.size());
        assertEquals(CanLearnSession.Verdict.ONE_WAY_ONLY, v.verdict);
        assertEquals("TX nas 3 sem eco fica como pista", 1, v.txAlwaysNoEcho.size());
        assertEquals("FD068241C9", v.txAlwaysNoEcho.get(0));
    }

    @Test public void txSoNumaRepeticaoNaoBastaComoPistaNas3() {
        s.start();
        passSilence();
        feed("FD068241C9", TX);   // só na 1ª
        s.confirmChange();
        passSilence();
        s.confirmUndo();
        passSilence();
        s.confirmChange();
        passSilence();
        s.confirmUndo();
        passSilence();
        s.confirmChange();
        passSilence();
        s.confirmUndo();
        CanLearnSession.Snapshot v = s.snap();
        assertEquals(CanLearnSession.Verdict.ONE_WAY_ONLY, v.verdict);
        assertTrue("não apareceu nas 3: nem candidato nem pista", v.candidates.isEmpty());
        assertTrue(v.txAlwaysNoEcho.isEmpty());
    }

    // ------------------------------------------------------------------ vida da sessão (cancel, fora do roteiro, hex ruim, simulado)

    @Test public void cancelZeraEReiniciaLimpo() {
        s.start();
        passSilence();
        feed("FD068241C9", TX);
        s.cancel();
        CanLearnSession.Snapshot parado = s.snap();
        assertEquals(CanLearnSession.Phase.IDLE, parado.phase);
        assertEquals(0, parado.repetition);
        feed("FD093400670029003D0A", RX);   // sem roteiro: contado fora, nunca registrado
        assertEquals(1, s.snap().outOfSession);
        s.start();
        CanLearnSession.Snapshot v = s.snap();
        assertEquals(1, v.repetition);
        assertEquals(CanLearnSession.Phase.SILENCE_BEFORE, v.phase);
        assertTrue("recomeço limpo: registro antigo não atravessa", v.reps.get(0).changeTx.isEmpty());
        assertEquals("reinício zera o contador de fora", 0, v.outOfSession);
    }

    @Test public void foraDoRoteiroEContadoNuncaRegistrado() {
        feed("FD093400670029003D0A", RX);   // antes do início
        assertEquals(1, s.snap().outOfSession);
        s.start();
        passSilence();
        s.confirmChange();
        passSilence();
        s.confirmUndo();
        passSilence();
        s.confirmChange();
        passSilence();
        s.confirmUndo();
        passSilence();
        s.confirmChange();
        passSilence();
        s.confirmUndo();
        feed("FD093400670029003D0A", RX);   // depois do DONE
        CanLearnSession.Snapshot v = s.snap();
        assertEquals("o start() zerou o contador; só o pós-DONE conta", 1, v.outOfSession);
        assertTrue("nada fora do roteiro vira registro", v.reps.get(0).changeRx.isEmpty());
        assertEquals(CanLearnSession.Verdict.NOTHING_SENT, v.verdict);
    }

    @Test public void hexNuloOuVazioNaoLancaNemRegistra() {
        s.start();
        passSilence();
        s.onFrame(null, TX, mono.nowMs(), false);
        s.onFrame("   ", RX, mono.nowMs(), false);
        CanLearnSession.Snapshot v = s.snap();
        assertTrue(v.reps.get(0).changeTx.isEmpty());
        assertTrue(v.reps.get(0).changeRx.isEmpty());
    }

    @Test public void hexNormalizadoParaComparar() {
        s.start();
        passSilence();
        feed(" fd068241c9 ", TX);
        feed("FD068241C9", TX);
        CanLearnSession.Snapshot v = s.snap();
        assertEquals("mesmo hex com caixa/espaço: uma entrada só", 1, v.reps.get(0).changeTx.size());
    }

    @Test public void quadroSimuladoMarcaOSnapshot() {
        s.start();
        passSilence();
        s.onFrame("FD068241C9", TX, mono.nowMs(), true);
        assertTrue("replay/captura de laboratório: sempre rotulado", s.snap().simulated);
    }

    // ------------------------------------------------------------------ direção conhecida e tipo (a ponte da tela)

    @Test public void direcaoConhecidaEFrameType() {
        assertEquals("0xA6: único TX confirmado em campo", CanLearnSession.Direction.NWD_TO_BOX,
                CanLearnSession.directionOfKnown(0xA6));
        assertEquals("resto entra como caixa → NWD (verdade do leitor atual)", CanLearnSession.Direction.BOX_TO_NWD,
                CanLearnSession.directionOfKnown(0x34));
        assertEquals(0x82, CanLearnSession.frameType("FD068241C9"));
        assertEquals(0xA6, CanLearnSession.frameType("FD08A61A0C0F131C12"));
        assertEquals("2E legado: sem tipo FD confiável", -1, CanLearnSession.frameType("2E340600670029003DF8"));
        assertEquals(-1, CanLearnSession.frameType(null));
        assertEquals(-1, CanLearnSession.frameType("FD0"));
    }

    // ------------------------------------------------------------------ fundo (RepView)

    @Test public void fundoContaChegadasEDistintos() {
        s.start();
        feed("FD093400670029003D0A", RX);
        feed("FD093400670029003D0A", RX);
        feed("FD068241C9", TX);
        CanLearnSession.Snapshot v = s.snap();
        assertEquals(3, v.reps.get(0).silenceArrivals);
        assertEquals(2, v.reps.get(0).silenceDistinct);
        List<String> nowhere = v.candidates;
        assertTrue("antes do DONE não há candidato", nowhere.isEmpty());
        assertEquals(CanLearnSession.Verdict.RUNNING, v.verdict);
    }
}
