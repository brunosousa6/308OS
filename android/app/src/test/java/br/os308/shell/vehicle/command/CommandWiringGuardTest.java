package br.os308.shell.vehicle.command;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * ROM 0.6 (spec 07 §2.5): nenhuma TX espontânea no boot nem em movimento. Hoje nada fora de vehicle/command constrói o executor ou
 * o transporte, nem chama requestTrio(): a consulta Raise é inalcançável pela UI e pelo boot. Quem ligar isso (CMD02) precisa
 * mudar este teste de propósito e passar RealModeGate.tripQueryPermission(...) (flag da ROM + consentimento do usuário).
 */
public class CommandWiringGuardTest {
    private static final String[] WIRING = {"new VehicleCommandExecutor(", "new NwdTripQueryTransport(", "requestTrio(", "tripQueryPermission("};

    @Test public void consultaRaiseNaoEstaLigadaEmNenhumPontoDoApp() throws IOException {
        List<String> found = new ArrayList<>();
        for (File f : javaFiles(mainSrc())) {
            if (f.getPath().replace('\\', '/').contains("/vehicle/command/")) continue;
            String src = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            for (String w : WIRING) if (src.contains(w)) found.add(f.getName() + ":" + w);
        }
        assertEquals("consulta Raise ligada fora de vehicle/command sem revisão deste teste", new ArrayList<String>(), found);
    }

    /** C41: a tela só pode usar a fachada; construir executor/transporte ou chamar requestTrio fora do pacote segue proibido (teste 1). */
    @Test public void dentroDoPacoteNinguemDisparaRequestTrio() throws IOException {
        File dir = new File(mainSrc(), "br/os308/shell/vehicle/command");
        List<String> callers = new ArrayList<>();
        for (File f : javaFiles(dir)) {
            String src = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            int i = -1;
            while ((i = src.indexOf("requestTrio(", i + 1)) >= 0) {
                String line = src.substring(src.lastIndexOf('\n', i) + 1, Math.max(i, src.indexOf('\n', i)));
                if (line.contains("public synchronized QueryReport requestTrio(") || line.trim().startsWith("*")) continue;
                if (f.getName().equals("TripQueryAction.java")) continue;   // C41/D6: ÚNICO chamador (fachada do botão, atrás da chave)
                callers.add(f.getName());
            }
        }
        assertEquals(new ArrayList<String>(), callers);
    }

    private static File mainSrc() {
        File f = new File("src/main/java");
        if (!f.isDirectory()) f = new File("app/src/main/java");
        assertTrue("fontes do app não encontradas a partir de " + new File(".").getAbsolutePath(), f.isDirectory());
        return f;
    }

    private static List<File> javaFiles(File root) {
        List<File> out = new ArrayList<>();
        File[] ls = root.listFiles();
        if (ls == null) return out;
        for (File f : ls) {
            if (f.isDirectory()) out.addAll(javaFiles(f));
            else if (f.getName().endsWith(".java")) out.add(f);
        }
        return out;
    }
}
