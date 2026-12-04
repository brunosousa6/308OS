package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.shell.player.AudioFiles;
import br.os308.shell.player.PlayQueue;
import br.os308.shell.player.PlayQueue.Repeat;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

public class PlayQueueTest {
    private static PlayQueue q(int n) {
        PlayQueue p = new PlayQueue(new Random(42));
        List<String> l = new ArrayList<>();
        for (int i = 0; i < n; i++) l.add("/m/" + i + ".mp3");
        p.set(l, 0);
        return p;
    }

    @Test public void filaVazia() {
        PlayQueue p = new PlayQueue(new Random(1));
        assertTrue(p.isEmpty());
        assertNull(p.current());
        assertNull(p.next());
        assertNull(p.previous(0));
        assertNull(p.onTrackEnded());
        p.setShuffle(true);
        p.set(null, 0);
        assertEquals(-1, p.currentIndex());
    }

    @Test public void proximoEFimSemRepetir() {
        PlayQueue p = q(3);
        assertEquals("/m/1.mp3", p.next());
        assertEquals("/m/2.mp3", p.next());
        assertNull(p.next());
        assertEquals("/m/2.mp3", p.current());   // não anda além do fim
        assertNull(p.onTrackEnded());
    }

    @Test public void repetirTudoDaVolta() {
        PlayQueue p = q(2);
        p.setRepeat(Repeat.ALL);
        p.next();
        assertEquals("/m/0.mp3", p.next());
        assertEquals("/m/1.mp3", p.previous(0));   // dá a volta para trás
    }

    @Test public void repetirUmaSoNoFimNaturalNaoNoBotao() {
        PlayQueue p = q(3);
        p.setRepeat(Repeat.ONE);
        assertEquals("/m/0.mp3", p.onTrackEnded());
        assertEquals("/m/0.mp3", p.onTrackEnded());
        assertEquals("/m/1.mp3", p.next());
    }

    @Test public void anteriorDepoisDe3sReiniciaSenaoVolta() {
        PlayQueue p = q(3);
        p.next();
        p.next();
        assertEquals("/m/2.mp3", p.previous(3001));
        assertEquals("/m/1.mp3", p.previous(1000));
        assertEquals("/m/0.mp3", p.previous(0));
        assertEquals("/m/0.mp3", p.previous(0));   // primeira sem repetir: reinicia
        p.setRepeat(Repeat.ALL);
        assertEquals("/m/2.mp3", p.previous(0));
    }

    @Test public void aleatorioCobreTodasUmaVezComAtualPrimeiro() {
        PlayQueue p = q(8);
        p.jumpTo(3);
        p.setShuffle(true);
        assertEquals("/m/3.mp3", p.current());
        Set<String> vistas = new HashSet<>();
        vistas.add(p.current());
        for (int i = 0; i < 7; i++) vistas.add(p.next());
        assertEquals(8, vistas.size());
        assertNull(p.next());
        assertEquals(8, p.tracks().size());   // lista visível intocada
    }

    @Test public void desligarAleatorioMantemAtual() {
        PlayQueue p = q(6);
        p.setShuffle(true);
        p.next();
        p.next();
        String cur = p.current();
        p.setShuffle(false);
        assertEquals(cur, p.current());
        int i = p.currentIndex();
        if (i < 5) assertEquals("/m/" + (i + 1) + ".mp3", p.next());
    }

    @Test public void saltarEIndicesInvalidos() {
        PlayQueue p = q(4);
        assertTrue(p.jumpTo(2));
        assertEquals(2, p.currentIndex());
        assertFalse(p.jumpTo(9));
        assertFalse(p.jumpTo(-1));
        p.set(Arrays.asList("a", "b"), 99);   // início inválido -> 0
        assertEquals("a", p.current());
        assertEquals(Repeat.ALL, p.cycleRepeat());
        assertEquals(Repeat.ONE, p.cycleRepeat());
        assertEquals(Repeat.OFF, p.cycleRepeat());
    }

    @Test public void filtrosDeArquivo() {
        assertTrue(AudioFiles.isAudio("a.MP3"));
        assertTrue(AudioFiles.isAudio("x.m4a"));
        assertTrue(AudioFiles.isAudio("x.flac"));
        assertFalse(AudioFiles.isAudio("capa.jpg"));
        assertFalse(AudioFiles.isAudio(".oculto.mp3"));
        assertFalse(AudioFiles.isAudio("mp3"));
        assertFalse(AudioFiles.isAudio("fim."));
        assertFalse(AudioFiles.isAudio(null));
        assertTrue(AudioFiles.skipDir(".thumbnails"));
        assertTrue(AudioFiles.skipDir("Android"));
        assertFalse(AudioFiles.skipDir("Músicas"));
        assertEquals("03 - Nome", AudioFiles.titleOf("/storage/usb/Rock/03 - Nome.mp3"));
        assertEquals("sem_ext", AudioFiles.titleOf("sem_ext"));
        assertEquals("1:05", AudioFiles.clock(65000));
        assertEquals("—", AudioFiles.clock(-1));
    }
}
