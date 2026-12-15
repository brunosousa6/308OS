package br.os308.shell.keys;

import static org.junit.Assert.*;

import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/**
 * V6 V1/V2 (SINTETICO): mapa de producao vazio, codigo desconhecido e tipo diferente nao geram acao, replay/sintetico nunca vira
 * FIELD, receiver ausente/revogado nao derruba quem o inicia. 8-N6 (radio NWD ja trocou a estacao): nao implementavel sem campo.
 */
public class SteeringV6ProofsTest {
    private static final String ACT = "com.nwd.action.ACTION_KEY_VALUE";
    private final List<MediaCommand> sent = new ArrayList<>();
    private final KeyEventAdapter.Forward fwd = c -> { sent.add(c); return MediaCommandRouter.Result.DELIVERED; };

    @Test public void semCapturaOMapaEstaDesligadoEZeroRoteamentosParaQualquerCodigoETipo() {
        SteeringKeyMap m = SteeringKeyMap.disabled();
        assertFalse(m.enabled());
        KeyEventAdapter a = new KeyEventAdapter(new KeyEventLog(), m, fwd);
        long t = 1000;
        for (int code = -128; code < 128; code++)
            for (int type = 0; type < 4; type++) a.onEvent(t += 1000, ACT, Byte.valueOf((byte) code), Byte.valueOf((byte) type), "", "SESSION");
        assertTrue(sent.isEmpty());
        assertNull(m.lookup(5, 1));
    }

    /** vc49: só os pares vistos em campo (5, 6 e 7 com tipo 2 = volante). Volume, painel e o resto seguem só registrados. */
    @Test public void producaoSoAceitaOsTresParesDeCampo() {
        KeyEventAdapter a = new KeyEventAdapter(new KeyEventLog(), SteeringKeyMap.production(), fwd);
        long t = 1000;
        for (int code = -128; code < 128; code++)
            for (int type = 0; type < 4; type++) a.onEvent(t += 1000, ACT, Byte.valueOf((byte) code), Byte.valueOf((byte) type), "", "AA");
        assertEquals(3, sent.size());
        assertEquals(MediaCommand.Action.NEXT, sent.get(0).action);
        assertEquals(MediaCommand.Action.PREVIOUS, sent.get(1).action);
        assertEquals(MediaCommand.Action.PLAY_PAUSE, sent.get(2).action);
        a.onEvent(t += 1000, ACT, (byte) 5, (byte) 2, "", "AA");
        a.onEvent(t + 30, ACT, (byte) 5, (byte) 2, "", "AA");   // eco da mesma pressão: uma faixa só
        assertEquals(4, sent.size());
    }

    @Test public void codigoDesconhecidoETipoDiferenteSoAceitamOParValidado() {
        SteeringKeyMap m = new SteeringKeyMap().validated(5, 1, MediaCommand.Action.NEXT, null, false);
        KeyEventAdapter a = new KeyEventAdapter(new KeyEventLog(), m, fwd);
        a.onEvent(1000, ACT, Byte.valueOf((byte) 9), Byte.valueOf((byte) 1), "", "SESSION");    // codigo desconhecido
        a.onEvent(3000, ACT, Byte.valueOf((byte) 5), Byte.valueOf((byte) 2), "", "SESSION");    // mesmo codigo, outro tipo
        a.onEvent(5000, ACT, Byte.valueOf((byte) 5), null, "", "SESSION");                      // tipo ausente
        a.onEvent(7000, ACT, null, Byte.valueOf((byte) 1), "", "SESSION");                      // codigo ausente
        a.onEvent(9000, ACT, "5", "1", "", "SESSION");                                          // classes erradas (String)
        assertTrue("nenhuma acao para o que nao foi validado", sent.isEmpty());
        a.onEvent(11000, ACT, Byte.valueOf((byte) 5), Byte.valueOf((byte) 1), "", "SESSION");   // o par validado passa
        assertEquals(1, sent.size());
        assertEquals(MediaCommand.Action.NEXT, sent.get(0).action);
    }

    @Test public void replaySinteticoEDesconhecidoNuncaViramCampoNoCabecalho() {
        KeyEventLog log = new KeyEventLog();
        new KeyEventAdapter(log, SteeringKeyMap.disabled(), fwd).onEvent(0, ACT, Byte.valueOf((byte) 5), Byte.valueOf((byte) 1), "", "");
        for (KeyEventExport.Provenance p : new KeyEventExport.Provenance[] {KeyEventExport.Provenance.REPLAY,
                KeyEventExport.Provenance.SYNTHETIC, KeyEventExport.Provenance.UNKNOWN, null}) {
            String h = KeyEventExport.export(log, p, "t", 1L, 2L, null).split("\n")[0];
            assertFalse(h, h.contains("\"provenance\":\"FIELD\""));
            assertTrue(h, h.contains("\"simulated\":true"));
        }
        assertTrue(KeyEventExport.export(log, "t", 1L, 2L).split("\n")[0].contains("\"provenance\":\"UNKNOWN\""));
        assertFalse("a exportacao nao altera o mapa", SteeringKeyMap.disabled().enabled());
    }

    @Test public void receiverAusenteOuRevogadoNaoLancaENaoDeixaLogFalso() {
        // contexto nulo / registro recusado (SecurityException e RuntimeException): start() absorve e nao instala o receiver
        KeyEventReceiver.start(null, () -> "x");
        KeyEventReceiver.start(null, () -> "x");   // idempotente tambem no caminho de falha
        assertNull("sem receiver registrado nao ha log", KeyEventReceiver.log());
    }
}
