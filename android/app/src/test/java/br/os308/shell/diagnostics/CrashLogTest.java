package br.os308.shell.diagnostics;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Registro de fechamentos: o que conta como fechamento e o que nunca entra no texto. */
public class CrashLogTest {
    private static final String NOW = "boot1|100|22";

    @Test public void processoQueSumiuNaMesmaPartidaConta() {
        String t = CrashLog.killedText("boot1|100|11|1|history\n", NOW, "1.0 (121)");
        assertTrue(t, t.startsWith("Encerrado com o app aberto"));
        assertTrue(t, t.contains("tela history"));
        assertTrue(CrashLog.killedText("boot1|100|11|0|home", NOW, "v").startsWith("Encerrado em segundo plano"));
    }

    @Test public void reinicioDaCentralAtualizacaoEMarcaRuimNaoContam() {
        assertNull(CrashLog.killedText("boot0|100|11|1|home", NOW, "v"));   // a central reiniciou
        assertNull(CrashLog.killedText("boot1|99|11|1|home", NOW, "v"));    // o app foi atualizado
        assertNull(CrashLog.killedText("boot1|100|22|1|home", NOW, "v"));   // o mesmo processo
        assertNull(CrashLog.killedText("|100|11|1|home", NOW, "v"));        // sem identidade da partida
        assertNull(CrashLog.killedText("lixo", NOW, "v"));
    }

    @Test public void erroTrazTelaPilhaECausaComMensagemRedigida() {
        Exception e = new IllegalStateException("falha", new RuntimeException("aparelho 02:00:00:00:00:01"));
        String t = CrashLog.crashText("br.os308.shell", "1.0 (121)", "history", "main", e);
        assertTrue(t, t.startsWith("IllegalStateException\n"));
        assertTrue(t, t.contains("tela history") && t.contains("causa: java.lang.RuntimeException") && t.contains("CrashLogTest"));
        assertFalse("endereço de aparelho nunca vai ao registro", t.contains("02:00:00:00:00:01"));
        assertTrue(CrashLog.crashText("br.os308.shell:aa", "v", "", "t", e).startsWith("IllegalStateException no Android Auto"));
    }
}
