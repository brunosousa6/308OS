package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * R8: os decodificadores puros (vehicle/psa) e as classes novas de evidencia/precedencia/apresentacao nao usam android.* e nao
 * transmitem (sem socket, stream de saida, transportes de comando nem guarda de TX).
 */
public class R8PureGuardTest {
    private static final String[] FORBIDDEN = {"import android", "android.", "java.net", "OutputStream", "Socket", "CommandTransport",
            "NwdTxGuard", "VehicleCommandExecutor", "BluetoothTransport", "ElmTransport", "TcpTransport", "ObdLink"};

    private static File base() {
        File f = new File("src/main/java/br/os308/shell/vehicle");
        return f.isDirectory() ? f : new File("app/src/main/java/br/os308/shell/vehicle");
    }

    private static List<File> pure() {
        List<File> out = new ArrayList<>();
        File psa = new File(base(), "psa");
        File[] fs = psa.listFiles();
        assertNotNull("pasta psa nao encontrada: " + psa.getAbsolutePath(), fs);
        for (File f : fs) if (f.getName().endsWith(".java")) out.add(f);
        for (String n : new String[] {"SignalEvidence.java", "SignalPrecedence.java", "SignalPresentation.java"}) out.add(new File(base(), n));
        return out;
    }

    @Test public void semAndroidNemTxNosPurosNovos() throws IOException {
        List<File> files = pure();
        assertTrue(files.size() >= 6);
        for (File f : files) {
            assertTrue(f.getPath(), f.isFile());
            String src = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            for (String bad : FORBIDDEN) {
                assertFalse(f.getName() + " contem '" + bad + "'", src.contains(bad));
            }
        }
    }
}
