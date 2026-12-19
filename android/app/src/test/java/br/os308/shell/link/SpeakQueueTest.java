package br.os308.shell.link;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Before;
import org.junit.Test;

import br.os308.shell.link.LinkTestKit.FakeClock;
import br.os308.shell.link.LinkTestKit.MapStore;

/** C15: fila de leitura em voz alta, com motor de voz FALSO (nenhum áudio, nenhum TTS real: F08 mede na central). Textos fictícios. */
public class SpeakQueueTest {
    private static final class FakeSink implements SpeakQueue.Sink {
        boolean grant = true;
        int requests, abandons, stops;
        final List<Integer> ids = new ArrayList<>();
        final List<String> texts = new ArrayList<>();

        @Override public boolean requestFocus() { requests++; return grant; }
        @Override public void abandonFocus() { abandons++; }
        @Override public void speak(int id, String text) { ids.add(id); texts.add(text); }
        @Override public void stop() { stops++; }
        int last() { return ids.get(ids.size() - 1); }
    }

    private FakeSink sink;
    private FakeClock clock;
    private SpeakQueue q;

    @Before public void setUp() {
        sink = new FakeSink();
        clock = new FakeClock();
        q = new SpeakQueue(sink, clock);
    }

    @Test public void fimNormalDevolveOFoco() {
        assertTrue(q.enqueue("Mensagem SIMULADA"));
        assertEquals(1, sink.requests);
        assertTrue(q.speaking());
        assertTrue(q.holdsFocus());
        q.onDone(sink.last());
        assertFalse(q.speaking());
        assertEquals("foco devolvido no sucesso", sink.requests, sink.abandons);
        assertFalse(q.holdsFocus());
    }

    @Test public void erroDoMotorDevolveOFocoESemRepetir() {
        q.enqueue("Mensagem SIMULADA");
        q.onError(sink.last());
        assertEquals("foco devolvido no erro", sink.requests, sink.abandons);
        assertEquals("não tenta de novo sozinho", 1, sink.texts.size());
        assertFalse(q.speaking());
    }

    @Test public void interrupcaoPorChamadaOuReDevolveOFocoEIgnoraFimTardio() {
        q.enqueue("Primeira SIMULADA");
        q.enqueue("Segunda SIMULADA");
        int old = sink.last();
        q.interrupt();
        assertEquals(1, sink.stops);
        assertEquals("foco devolvido na interrupção", sink.requests, sink.abandons);
        assertEquals("fila esvaziada: a segunda não fala", 1, sink.texts.size());
        assertFalse(q.speaking());
        q.onDone(old);   // o motor avisa tarde do fim da frase interrompida
        q.onError(old);
        assertEquals("fim tardio não devolve foco duas vezes", sink.requests, sink.abandons);
        assertTrue("depois da interrupção volta a falar", q.enqueue("Terceira SIMULADA"));
        assertEquals(2, sink.requests);
        q.onDone(old);   // id velho de novo: não encerra a frase nova
        assertTrue(q.speaking());
        q.onDone(sink.last());
        assertEquals(sink.requests, sink.abandons);
    }

    @Test public void filaMantemOFocoAteAUltimaFrase() {
        q.enqueue("A SIMULADA");
        q.enqueue("B SIMULADA");
        assertEquals("uma frase por vez", 1, sink.texts.size());
        assertEquals(1, q.pending());
        q.onDone(sink.last());
        assertEquals("a segunda começa sem pedir foco de novo", 1, sink.requests);
        assertEquals(0, sink.abandons);
        assertEquals("B SIMULADA", sink.texts.get(1));
        q.onDone(sink.last());
        assertEquals(1, sink.abandons);
    }

    @Test public void filaTemLimiteEDescartaAMaisAntiga() {
        q.enqueue("falando SIMULADA");
        for (int i = 0; i < 6; i++) q.enqueue("na fila " + i);
        assertEquals(SpeakQueue.MAX_PENDING, q.pending());
        q.onDone(sink.last());
        assertEquals("a mais antiga saiu", "na fila 3", sink.texts.get(1));
    }

    @Test public void focoNegadoNaoFalaENaoFicaPendurado() {
        sink.grant = false;
        assertFalse(q.enqueue("Mensagem SIMULADA"));
        assertEquals(0, sink.texts.size());
        assertFalse(q.speaking());
        assertFalse(q.holdsFocus());
        assertEquals(0, sink.abandons);
    }

    @Test public void caoDeGuardaDevolveOFocoQuandoOMotorNuncaTermina() {
        q.enqueue("Mensagem SIMULADA");
        clock.advance(SpeakQueue.WATCHDOG_MS - 1);
        q.tick();
        assertTrue("ainda dentro do prazo", q.speaking());
        clock.advance(1);
        q.tick();
        assertFalse(q.speaking());
        assertEquals(1, sink.stops);
        assertEquals("foco devolvido pelo cão de guarda", sink.requests, sink.abandons);
    }

    @Test public void textoVazioNaoFala() {
        assertFalse(q.enqueue(null));
        assertFalse(q.enqueue("   "));
        assertEquals(0, sink.requests);
    }

    @Test public void identificadorDaFraseEUmContadorNuncaOTexto() {
        q.enqueue("Mensagem SIMULADA");
        q.onDone(sink.last());
        q.enqueue("Outra SIMULADA");
        assertEquals(Integer.valueOf(1), sink.ids.get(0));
        assertEquals(Integer.valueOf(2), sink.ids.get(1));
    }

    @Test public void leituraAutomaticaNasceDesligadaETocarSempreVale() {
        assertFalse("leitura automática desligada de fábrica", PhoneScreenModel.voice(new MapStore()));
        assertFalse("sem toque e sem automática: não fala", MessageCardPolicy.canSpeak(false, false, false, false));
        assertTrue("toque em Ouvir sempre vale", MessageCardPolicy.canSpeak(false, false, true, false));
        assertFalse("ré interrompe até o toque", MessageCardPolicy.canSpeak(true, false, true, true));
        assertFalse("chamada também", MessageCardPolicy.canSpeak(false, true, true, true));
    }

    @Test public void telaCelularDizOQueMediuDoMotorDeVoz() {
        for (MessageSpeaker.Voice v : MessageSpeaker.Voice.values()) {
            String t = PhoneScreenModel.voiceText(v);
            assertTrue(v.name(), t.startsWith("Voz"));
        }
        assertTrue(PhoneScreenModel.voiceText(MessageSpeaker.Voice.SEM_PTBR).contains("Abrir no Android Auto"));
        assertTrue(PhoneScreenModel.voiceText(MessageSpeaker.Voice.SEM_MOTOR).contains("Abrir no Android Auto"));
        assertFalse(PhoneScreenModel.voiceText(MessageSpeaker.Voice.PRONTA).contains("Abrir no Android Auto"));
    }
}
