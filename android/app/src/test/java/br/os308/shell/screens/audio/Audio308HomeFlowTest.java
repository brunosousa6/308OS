package br.os308.shell.screens.audio;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;

/** Nenhuma tela do 308 OS abre o app de som da NWD (ADR-019). */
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

    @Test public void primaryActionsDoNotMentionNwdApp() {
        for (String a : Audio308Texts.PRIMARY_ACTIONS) assertFalse(a, a.toLowerCase(java.util.Locale.ROOT).contains("nwd"));
        for (java.lang.reflect.Field f : Audio308Texts.class.getDeclaredFields()) {
            assertFalse("constante de botão do app NWD ressurgiu: " + f.getName(), f.getName().startsWith("NWD_"));
        }
    }

    /** ADR-019: nenhuma tela chama Apps.launch(..., Apps.NWD_AUDIO); a constante só existe em core/Apps.java. */
    @Test public void noScreenLaunchesTheNwdSoundApp() throws Exception {
        File root = new File("src/main/java/br/os308/shell");
        if (!root.isDirectory()) root = new File("app/src/main/java/br/os308/shell");
        assertTrue("diretório de fontes não encontrado: " + root.getAbsolutePath(), root.isDirectory());
        java.util.List<File> all = new java.util.ArrayList<>();
        collect(root, all);
        assertTrue(all.size() > 50);
        for (File f : all) {
            String name = f.getName();
            String body = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            if (name.equals("Apps.java")) continue;
            assertFalse("Apps.NWD_AUDIO usado em " + f, body.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "").contains("NWD_AUDIO"));
            assertFalse("literal com.nwd.audioset em código de " + f, body.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "").contains("\"com.nwd.audioset"));
        }
        String settings = read("screens/SettingsScreen.java");
        assertFalse(settings.contains("Abrir som da central"));
        assertFalse(settings.contains("Áudio do sistema (NWD)"));
    }

    private static void collect(File d, java.util.List<File> out) {
        File[] fs = d.listFiles();
        if (fs == null) return;
        for (File f : fs) { if (f.isDirectory()) collect(f, out); else if (f.getName().endsWith(".java")) out.add(f); }
    }

    @Test public void oldHeavyBassSliderAndScenesAreGoneFromTheScreen() throws Exception {
        String eq = read("screens/EqScreen.java") + read("screens/audio/Audio308Pane.java");
        assertFalse(eq.contains("CH_NAMES"));
        assertFalse(eq.contains("EqScene.TYPES"));
        assertFalse(eq.contains("\"Bass Boost\""));             // o rótulo antigo do tipo 7
    }
}
