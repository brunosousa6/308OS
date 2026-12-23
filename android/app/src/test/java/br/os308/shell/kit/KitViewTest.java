package br.os308.shell.kit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

public class KitViewTest {
    @Test public void semModulo() {
        assertEquals("nenhum módulo no ar", KitView.header(true, 0));
        assertEquals("Kit do carro desligado em Ajustes", KitView.header(false, 0));
        assertEquals("kit: —", KitView.kitText(KitSignal.KMH, null, false));
        assertEquals("hoje: —", KitView.todayText(KitSignal.RE, null, false));
    }

    @Test public void oferta() {
        assertEquals("Leitor CAN 1a2b3c. É o seu?", KitView.offer("can", "1a2b3c"));
        assertFalse(KitView.needsConfirm(null, "1a2b3c"));
        assertFalse(KitView.needsConfirm("1a2b3c", "1a2b3c"));
        assertTrue(KitView.needsConfirm("1a2b3c", "ffffff"));
    }

    @Test public void noAr() {
        Map<String, String> st = new HashMap<>();
        st.put("a_kbps", "125");
        st.put("b_kbps", "0");
        String line = KitView.nodeLine("can", true, "1.0", 2, 1, st);
        assertTrue(line.contains("no ar · versão 1.0 · perdidos 2 · religou 1x"));
        assertTrue(line.contains("Rede do conforto: ouvindo a 125 kbps"));
        assertTrue(line.contains("Rede do conector: muda"));
    }

    @Test public void mudoNaoMostraRedeAntiga() {
        Map<String, String> st = new HashMap<>();
        st.put("a_kbps", "125");
        assertEquals("Leitor CAN: mudo, fora do ar", KitView.nodeLine("can", false, "1.0", 0, 0, st));
    }

    @Test public void redeSemDadoNaoAparece() {
        assertFalse(KitView.nodeLine("can", true, "", 0, 0, new HashMap<String, String>()).contains("Rede"));
    }

    @Test public void vereditos() {
        assertEquals("sem com o que comparar", KitView.verdict(KitSignal.OLEO, KitCompare.Verdict.NO_REFERENCE, 0, 0, -1));
        assertEquals("comparando 23 de 60", KitView.verdict(KitSignal.KMH, KitCompare.Verdict.COLLECTING, 23, 0, 0));
        assertEquals("comparando 1 de 3 trocas", KitView.verdict(KitSignal.RE, KitCompare.Verdict.COLLECTING, 9, 1, -1));
        assertEquals("confere, erro até 0,8 km/h", KitView.verdict(KitSignal.KMH, KitCompare.Verdict.MATCH, 60, 0, 0.8));
        assertEquals("não bate", KitView.verdict(KitSignal.KMH, KitCompare.Verdict.DIVERGES, 60, 0, 9));
    }

    @Test public void simulado() {
        assertEquals("kit: 50 km/h (SIMULADO)", KitView.kitText(KitSignal.KMH, 50.0, true));
        assertEquals("kit: —", KitView.kitText(KitSignal.KMH, null, true));
    }

    @Test public void todoSinalTemGrupo() {
        for (KitSignal s : KitSignal.values()) assertTrue(KitView.group(s) >= 0 && KitView.group(s) < KitView.GROUPS.length);
    }
}
