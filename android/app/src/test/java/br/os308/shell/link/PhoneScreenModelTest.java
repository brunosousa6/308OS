package br.os308.shell.link;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.net.BindException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

import br.os308.shell.link.LinkTestKit.FakeClock;
import br.os308.shell.link.LinkTestKit.MapStore;
import br.os308.shell.link.PhoneScreenModel.PairGate;

/** C13: textos, regra de pareamento e opções da tela Celular (modelo puro). */
public class PhoneScreenModelTest {
    private FakeClock clock;
    private LinkController c;

    @Before public void setUp() {
        clock = new FakeClock();
        c = new LinkController(clock);
    }

    // ---- cada falha tem frase própria, com o que fazer ----

    @Test public void todaMensagemDoPhoneLinkTemFraseEAcaoPropriaESemTextoDeExcecao() throws Exception {
        File src = new File("src/main/java/br/os308/shell/link/PhoneLink.java");   // diretório de trabalho do Gradle = android/app
        Assume.assumeTrue("fonte do PhoneLink não encontrada neste diretório", src.isFile());
        String code = new String(Files.readAllBytes(src.toPath()), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("new IOException\\(\"([^\"]+)\"\\)").matcher(code);
        Set<LinkFailure> seen = new HashSet<>();
        int found = 0;
        while (m.find()) {
            found++;
            LinkFailure f = LinkFailure.of(new IOException(m.group(1)));
            assertNotEquals("mensagem sem frase própria (caiu no genérico): " + m.group(1), LinkFailure.REDE, f);
            assertTrue(f.frase.length() > 10);
            assertTrue("ação: " + f, f.acao.length() > 5);
            seen.add(f);
        }
        assertTrue("achou as mensagens do PhoneLink", found >= 10);
        assertTrue(seen.size() >= 9);
    }

    @Test public void excecoesDeSistemaTambemViramFrasePropria() {
        assertEquals(LinkFailure.TEMPO_ESGOTADO, LinkFailure.of(new SocketTimeoutException("Read timed out")));
        assertEquals(LinkFailure.SEM_PORTA, LinkFailure.of(new BindException("Address already in use")));
        assertEquals(LinkFailure.SEGURANCA, LinkFailure.of(new GeneralSecurityException("x")));
        assertEquals(LinkFailure.SEGURANCA, LinkFailure.of(new javax.net.ssl.SSLHandshakeException("x")));
        assertEquals(LinkFailure.RELOGIO, LinkFailure.of(new IllegalStateException("relógio da central sem hora válida")));
        assertEquals("qualquer outra coisa: rede, sem repetir a exceção", LinkFailure.REDE, LinkFailure.of(new IOException("Connection refused 192.168.0.9")));
        assertEquals(LinkFailure.REDE, LinkFailure.of(new IOException((String) null)));
        assertEquals(LinkFailure.NENHUMA, LinkFailure.of(null));
    }

    @Test public void frasesSaoDiferentesEnaoVazamTextoDeExcecao() {
        Set<String> frases = new HashSet<>();
        for (LinkFailure f : LinkFailure.values()) {
            if (f == LinkFailure.NENHUMA) continue;
            assertTrue(f + " tem frase", !f.frase.isEmpty() && !f.acao.isEmpty());
            assertTrue("frase única: " + f, frases.add(f.frase));
            assertFalse(f.frase.contains("Exception"));
        }
    }

    // ---- estado em português ----

    @Test public void estadoEmPortuguesClaroEmCadaSituacao() {
        assertEquals("Celular desligado", PhoneScreenModel.headline(c));
        assertTrue(PhoneScreenModel.detail(c).contains("Ligue a chave"));
        c.setEnabled(true);
        assertEquals("Nenhum celular pareado", PhoneScreenModel.headline(c));
        assertTrue(PhoneScreenModel.detail(c).contains("Parear"));
        c.setPaired(true);
        assertEquals("Aguardando o Wi-Fi", PhoneScreenModel.headline(c));
        c.setNetwork(7);
        c.tick();
        assertEquals("Conectando ao celular...", PhoneScreenModel.headline(c));
        c.onConnected("Celular SIM");
        assertEquals("Conectado: Celular SIM", PhoneScreenModel.headline(c));
        c.onEnded(new IOException("enlace caiu"));
        assertTrue(PhoneScreenModel.headline(c).startsWith("Celular não encontrado. Tentando de novo em "));
        assertTrue("diz o que houve e o que fazer", PhoneScreenModel.detail(c).contains(LinkFailure.ENLACE_CAIU.acao));
    }

    @Test public void codigoDeOitoCaracteresEmDoisGrupos() {
        c.setEnabled(true);
        c.setNetwork(7);
        assertEquals("", PhoneScreenModel.codeText(c));
        c.requestPairing();
        c.tick();
        c.onPairCode("1A2B3C4D");
        assertEquals("1A2B 3C4D", PhoneScreenModel.codeText(c));
        assertEquals("Pareando com o celular...", PhoneScreenModel.headline(c));
        assertTrue(PhoneScreenModel.detail(c).contains("Compare o código"));
    }

    // ---- parear só com o carro parado ----

    @Test public void parearSoComCarroParadoComChaveLigadaEWifi() {
        assertEquals(PairGate.DESLIGADA, PhoneScreenModel.pairGate(c, false));
        c.setEnabled(true);
        assertEquals(PairGate.SEM_WIFI, PhoneScreenModel.pairGate(c, false));
        c.setNetwork(7);
        assertEquals("em movimento: não", PairGate.EM_MOVIMENTO, PhoneScreenModel.pairGate(c, true));
        assertEquals(PairGate.PODE, PhoneScreenModel.pairGate(c, false));
        assertTrue(c.requestPairing());
        assertEquals(PairGate.EM_CURSO, PhoneScreenModel.pairGate(c, false));
        c.tick();
        c.onConnected("Celular SIM");
        assertEquals(PairGate.JA_PAREADO, PhoneScreenModel.pairGate(c, false));
        for (PairGate g : PairGate.values()) assertFalse(PhoneScreenModel.pairLabel(g).isEmpty());
    }

    // ---- opções e respostas prontas ----

    @Test public void opcoesNascemComPadroesSeguros() {
        MapStore s = new MapStore();
        assertTrue("texto só parado: ligado", PhoneScreenModel.textParked(s));
        assertFalse("voz: desligada", PhoneScreenModel.voice(s));
        assertFalse("celular esquecido: desligado", PhoneScreenModel.forgottenAlert(s));
        assertEquals(4, PhoneScreenModel.replies(s).size());
    }

    @Test public void respostasProntasAte4Com60CaracteresSemControlesEPersistem() {
        MapStore s = new MapStore();
        String longa = "x";
        for (int i = 0; i < 8; i++) longa += longa;   // 256 caracteres
        List<String> in = new ArrayList<>(Arrays.asList("  Ok  ", "", "Chego já\n\u202E", longa, "Terceira", "Quarta", "Quinta"));
        PhoneScreenModel.setReplies(s, in);
        List<String> out = PhoneScreenModel.replies(s);
        assertEquals(4, out.size());
        assertEquals("Ok", out.get(0));
        assertEquals("Chego já", out.get(1));
        assertEquals(60, out.get(2).length());
        assertEquals("Terceira", out.get(3));
        PhoneScreenModel.setReplies(s, new ArrayList<String>());
        assertTrue("o usuário pode apagar todas", PhoneScreenModel.replies(s).isEmpty());
    }

    @Test public void chaveGeralNasceDesligadaEOptionsUsamChavesDocumentadas() {
        MapStore s = new MapStore();
        assertFalse(br.os308.shell.core.Prefs.phoneLinkEnabled(s));
        PhoneScreenModel.setReplies(s, Arrays.asList("A"));
        assertEquals("A", s.getString("phonelink_replies", null));
    }
}
