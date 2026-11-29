package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.projection.UsbPhone;
import br.os308.shell.projection.UsbPhone.Mode;

/** Lógica pura do estado passivo do atalho Android Auto (IDs só os de ANDROID_AUTO.md: 18d1:4ee1 e 18d1:2d00). */
public class UsbPhoneTest {

    @Test
    public void ids_documentados() {
        assertEquals(Mode.PHONE, UsbPhone.classify(0x18d1, 0x4ee1, 0));       // antes da troca
        assertEquals(Mode.ACCESSORY, UsbPhone.classify(0x18d1, 0x2d00, 0));   // modo acessório
        assertEquals(Mode.PHONE, UsbPhone.classify(0x18d1, 0x1234, 0xEF));    // outro PID do mesmo fabricante
    }

    @Test
    public void outros_fabricantes_e_hubs_nao_sao_celular() {
        assertEquals(Mode.NONE, UsbPhone.classify(0x1f3a, 0x4ee1, 0));        // VID Allwinner (da própria central)
        assertEquals(Mode.NONE, UsbPhone.classify(0x0000, 0x0000, 0));
        assertEquals(Mode.NONE, UsbPhone.classify(0x18d1, 0x2d00, UsbPhone.CLASS_HUB));
    }

    @Test
    public void melhor_modo_entre_varios() {
        assertEquals(Mode.NONE, UsbPhone.best(null, null, null));
        assertEquals(Mode.NONE, UsbPhone.best(new int[0], new int[0], new int[0]));
        assertEquals(Mode.NONE, UsbPhone.best(new int[] {0x1f3a}, new int[] {1}, new int[] {9}));
        assertEquals(Mode.PHONE, UsbPhone.best(new int[] {0x1f3a, 0x18d1}, new int[] {1, 0x4ee1}, new int[] {9, 0}));
        assertEquals(Mode.ACCESSORY, UsbPhone.best(new int[] {0x18d1, 0x18d1}, new int[] {0x4ee1, 0x2d00}, new int[] {0, 0}));
        assertEquals(Mode.NONE, UsbPhone.best(new int[] {0x18d1}, new int[] {0x4ee1}, new int[0]));   // arrays incoerentes: sem afirmar
    }

    @Test
    public void textos_honestos() {
        assertEquals("Headunit Reloaded não instalado", UsbPhone.subtitle(false, Mode.NONE));
        assertEquals("Headunit Reloaded não instalado", UsbPhone.subtitle(false, Mode.PHONE));   // nunca convida a abrir o que não existe
        assertEquals("Toque para abrir o Android Auto", UsbPhone.subtitle(true, Mode.NONE));
        assertEquals("Celular conectado (USB)\nToque para abrir o Android Auto", UsbPhone.subtitle(true, Mode.PHONE));
        assertEquals("Celular conectado (USB)\nToque para abrir o Android Auto", UsbPhone.subtitle(true, Mode.ACCESSORY));
        assertEquals("Nenhum celular detectado por USB", UsbPhone.status(Mode.NONE));
        assertEquals("Celular conectado (USB)", UsbPhone.status(Mode.PHONE));
        assertTrue(UsbPhone.status(Mode.ACCESSORY).contains("provável"));
        // o estado passivo nunca afirma execução/projeção ativa do receptor
        for (Mode m : Mode.values()) {
            assertFalse(UsbPhone.subtitle(true, m).toLowerCase().contains("em execução"));
            assertFalse(UsbPhone.subtitle(true, m).toLowerCase().contains("projetando"));
        }
        assertFalse(UsbPhone.connected(null));
    }
}
