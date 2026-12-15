package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;

/** O fluxo principal do 308 Audio não tem botões do app de áudio da NWD; eles ficam só em "Ferramentas de recuperação". */
public class Audio308HomeFlowTest {
    private static File src(String rel) {
        File f = new File("src/main/java/br/os308/shell/" + rel);
        if (!f.isFile()) f = new File("app/src/main/java/br/os308/shell/" + rel);
        assertTrue("fonte não encontrada: " + f.getAbsolutePath(), f.isFile());
        return f;
    }

    private static String read(String rel) throws Exception {
        return new String(Files.readAllBytes(src(rel).toPath()), StandardCharsets.UTF_8);
    }

    @Test public void primaryActionsDoNotOpenTheNwdApp() {
        for (String a : Audio308Texts.PRIMARY_ACTIONS) assertFalse(a, Audio308Texts.opensNwd(a));
        for (String a : Audio308Texts.RECOVERY_TOOLS) assertTrue(a, Audio308Texts.opensNwd(a));
        assertEquals("Som da central (NWD)", Audio308Texts.NWD_SOUND_BUTTON);
        assertEquals("Abrir áudio NWD", Audio308Texts.NWD_OPEN_BUTTON);
    }

    @Test public void nwdLaunchesLiveOnlyInsideTheRecoveryToolsBuilder() throws Exception {
        String eq = read("screens/EqScreen.java");
        int begin = eq.indexOf("// ---- recovery-tools-begin"), end = eq.indexOf("// ---- recovery-tools-end");
        assertTrue(begin > 0 && end > begin);
        int from = 0, hits = 0;
        while ((from = eq.indexOf("Apps.NWD_AUDIO", from)) >= 0) {
            assertTrue("Apps.NWD_AUDIO fora de Ferramentas de recuperação em EqScreen @" + from, from > begin && from < end);
            hits++;
            from++;
        }
        assertEquals(1, hits);                                  // um único ponto de abertura (launchNwdAudio), usado pelos dois botões de recuperação
        assertFalse(read("screens/audio/Audio308Pane.java").contains("NWD_AUDIO"));
        assertFalse(eq.contains("\"Som da central (NWD)\""));   // o texto vem de Audio308Texts, usado só no bloco de recuperação
        int t = eq.indexOf("Audio308Texts.NWD_SOUND_BUTTON");
        assertTrue(t > begin && t < end);
        int o = eq.indexOf("Audio308Texts.NWD_OPEN_BUTTON");
        assertTrue(o > begin && o < end);
    }

    @Test public void oldHeavyBassSliderAndScenesAreGoneFromTheScreen() throws Exception {
        String eq = read("screens/EqScreen.java") + read("screens/audio/Audio308Pane.java");
        assertFalse(eq.contains("CH_NAMES"));
        assertFalse(eq.contains("EqScene.TYPES"));
        assertFalse(eq.contains("\"Bass Boost\""));             // o rótulo antigo do tipo 7
    }
}
