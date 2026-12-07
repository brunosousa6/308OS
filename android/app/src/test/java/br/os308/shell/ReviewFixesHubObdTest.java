package br.os308.shell;

import static org.junit.Assert.*;

import br.os308.shell.media.CallStateHub;
import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;
import br.os308.shell.vehicle.CallState;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdRequestLog;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import org.junit.Test;

/** Revisão 2026-12-07 (itens 5 e 6): reentrega do hub com idade, contadores atômicos, lastDataAt volátil, máscara do modo 09. */
public class ReviewFixesHubObdTest {
    private static final class Clock implements MonoClock {
        long now;
        @Override public long nowMs() { return now; }
    }

    @Test
    public void reentregaVelhaChegaComIdadeEQualidade_eLeituraNovaNao() {
        Clock c = new Clock();
        CallStateHub hub = new CallStateHub(c);
        c.now = 1_000;
        hub.update(CallState.ACTIVE, 1_000);
        final List<CallStateHub.Snapshot> got = new ArrayList<>();
        CallStateHub.Listener l = new CallStateHub.Listener() {
            @Override public void onCallState(CallStateHub.Snapshot s) { got.add(s); }
        };
        c.now = 61_000;                                          // chamada acabou sem ouvintes e sem OBD: `last` tem 60 s
        hub.addListener(l);
        assertEquals(1, got.size());
        CallStateHub.Snapshot s = got.get(0);
        assertTrue(s.replayed);
        assertEquals(60_000, s.ageMs);
        assertFalse("reentrega velha não é leitura confirmada", s.fresh());
        assertFalse("`last` não é alterado pela reentrega", hub.snapshot().replayed);
        // leitura nova publicada depois: sem marca de reentrega
        got.clear();
        hub.update(CallState.IDLE, 61_500);
        assertEquals(1, got.size());
        assertFalse(got.get(0).replayed);
        assertTrue(got.get(0).fresh());
        // reentrega recente (<= 5 s) vale como confirmada
        hub.removeListener(l);
        got.clear();
        c.now = 63_000;
        hub.addListener(l);
        assertTrue(got.get(0).replayed);
        assertEquals(1_500, got.get(0).ageMs);
        assertTrue(got.get(0).fresh());
    }

    @Test
    public void contadoresDoRoteadorSaoAtomicos() throws Exception {
        final MediaCommandRouter r = new MediaCommandRouter();       // sem sink: todo comando conta como dropped
        final int threads = 8, per = 5_000;
        final CountDownLatch go = new CountDownLatch(1), done = new CountDownLatch(threads);
        for (int i = 0; i < threads; i++) {
            new Thread(new Runnable() {
                @Override public void run() {
                    try { go.await(); } catch (InterruptedException ignored) { }
                    for (int k = 0; k < per; k++) r.dispatch(MediaCommand.aaCard(MediaCommand.Action.NEXT));
                    done.countDown();
                }
            }).start();
        }
        go.countDown();
        done.await();
        // nota: sem a correção (volatile int++) este teste pode não falhar de forma determinística; com AtomicInteger é exato
        assertEquals(threads * per, r.deliveredCount() + r.droppedCount());
    }

    @Test
    public void lastDataAtDoProvedorObdEVolatil() throws Exception {
        assertTrue(Modifier.isVolatile(Obd2VehicleProvider.class.getDeclaredField("lastDataAt").getModifiers()));
    }

    @Test
    public void modo09MascaraVin_porPedido_comESemEspacos_cabecalho_multilinha() {
        // pedido 0902; resposta ISO-TP multiquadro: só o 1º quadro contém 4902
        String multi = "014\r0: 49 02 01 57 56 57\r1: 5A 5A 5A 31 4A 5A\r2: 58 57 33 39 36 37 32 39";
        assertMasked("0902", multi);
        assertMasked("09 02", multi);
        assertMasked("0902", "7E8 10 14 49 02 01 57 56 57\r7E8 21 5A 5A 5A 31 4A 5A");
        assertMasked("0902", "490201575657\r5A5A5A314A5A");
        assertMasked("0902", "1: 5A 5A 5A 31 4A 5A");                   // quadro seguinte sozinho, sem "4902"
        assertMasked("0904", "49 04 01 31 32 33 5A");
        // status do ELM sem payload fica legível
        assertEquals("NO DATA", mask("0902", "NO DATA"));
        assertEquals("?", mask("0902", "?"));
        // outro pedido: resposta normal preservada
        assertEquals("41 0C 1A F8", mask("010C", "41 0C 1A F8"));
        assertEquals("41 00 BE 3F A8 13", mask("0100", "41 00 BE 3F A8 13"));
        // qualquer resposta com 49 02, mesmo a outro pedido, também é mascarada (conservador)
        assertMasked("ATZ", "49 02 01 5A");
        // add() grava mascarado no anel
        ObdRequestLog log = new ObdRequestLog();
        log.add("0902", 0, 10, multi, "ok", "6");
        String shown = log.snapshot().get(0).toString();
        assertFalse(shown, shown.contains("57 56 57"));
        assertFalse(shown, shown.contains("5A 5A"));
    }

    private static String mask(String cmd, String raw) {
        ObdRequestLog log = new ObdRequestLog();
        log.add(cmd, 0, 1, raw, "ok", "6");
        return log.snapshot().get(0).raw;
    }

    private static void assertMasked(String cmd, String raw) {
        String m = mask(cmd, raw);
        assertTrue(cmd + " -> " + m, m.startsWith("[modo 09 omitido"));
        assertFalse(m.contains("5A"));
    }
}
