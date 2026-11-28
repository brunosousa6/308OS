package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Varredura estática (JVM) dos .java de vehicle/ e media/ para a regra SOMENTE LEITURA (ADR-004/ADR-006/ADR-007):
 * nenhum envio de broadcast, nenhuma escrita em Settings, nenhuma menção aos providers/serviços proibidos da NWD,
 * e bindService/transact só em NwdCanBinderLink (o ponto único, com NwdTxGuard). Os padrões são textuais: também pegam
 * o termo em comentário, então comentários desses pacotes não devem citar estas palavras (a lista fica na ADR-007).
 */
public class NwdReadOnlySweepTest {
    private static final String LINK = "NwdCanBinderLink.java";

    /** Proibidos em qualquer arquivo de vehicle/ e media/ (inclusive NwdCanBinderLink). */
    private static final Pattern[] FORBIDDEN = {
            Pattern.compile("\\bsend\\w*Broadcast\\w*\\s*\\("),
            Pattern.compile("Settings\\s*\\.\\s*(System|Global|Secure)\\s*\\.\\s*put\\w*\\s*\\("),
            Pattern.compile(Pattern.quote("com.nwd.bt.provider")),
            Pattern.compile(Pattern.quote("visualframe")),
            Pattern.compile(Pattern.quote("BTService")),
            Pattern.compile(Pattern.quote("RadioService")),
    };
    /** Permitidos somente em NwdCanBinderLink.java. */
    private static final Pattern[] LINK_ONLY = {
            Pattern.compile("\\bbindService\\w*\\s*\\("),
            Pattern.compile("\\.transact\\s*\\("),
    };

    private static File pkg(String name) {
        File f = new File("src/main/java/br/os308/shell/" + name);
        if (!f.isDirectory()) f = new File("app/src/main/java/br/os308/shell/" + name);
        assertTrue("pacote " + name + " não encontrado a partir de " + new File(".").getAbsolutePath(), f.isDirectory());
        return f;
    }

    private static List<File> javaFiles(File dir) throws IOException {
        List<File> out = new ArrayList<>();
        try (Stream<java.nio.file.Path> s = Files.list(dir.toPath())) {
            s.filter(p -> p.toString().endsWith(".java")).forEach(p -> out.add(p.toFile()));
        }
        return out;
    }

    /** Violações em um texto-fonte; {@code isLink} = o arquivo é o ponto único NwdCanBinderLink.java. */
    static List<String> violations(String name, String src, boolean isLink) {
        List<String> v = new ArrayList<>();
        for (Pattern p : FORBIDDEN) if (p.matcher(src).find()) v.add(name + " contém " + p.pattern());
        if (!isLink) for (Pattern p : LINK_ONLY) if (p.matcher(src).find()) v.add(name + " contém " + p.pattern() + " fora de " + LINK);
        return v;
    }

    private static String read(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void vehicleEMediaNaoEnviamBroadcastNemEscrevemSettingsNemCitamProvidersProibidos() throws IOException {
        List<String> all = new ArrayList<>();
        int scanned = 0;
        for (String pk : new String[] {"vehicle", "media"}) {
            List<File> files = javaFiles(pkg(pk));
            assertTrue(pk + " sem arquivos .java (caminho errado?)", !files.isEmpty());
            for (File f : files) {
                scanned++;
                all.addAll(violations(pk + "/" + f.getName(), read(f), f.getName().equals(LINK)));
            }
        }
        assertTrue("arquivos varridos: " + scanned, scanned > 10);
        assertEquals("violações: " + all, 0, all.size());
    }

    @Test
    public void ligacaoEEnvioBinderSoExistemNoPontoUnico() throws IOException {
        File link = new File(pkg("vehicle"), LINK);
        String src = read(link);
        assertTrue(LINK_ONLY[0].matcher(src).find());          // o ponto único liga...
        assertTrue(LINK_ONLY[1].matcher(src).find());          // ...e transmite (sempre após NwdTxGuard.require)
    }

    @Test
    public void oDetectorPegaOsPadroesProibidos() {
        assertFalse(violations("x", "ctx.sendBroadcast(i);", false).isEmpty());
        assertFalse(violations("x", "ctx.sendOrderedBroadcast(i, null);", false).isEmpty());
        assertFalse(violations("x", "ctx.sendStickyBroadcast(i);", false).isEmpty());
        assertFalse(violations("x", "Settings.System.putInt(r, k, 1);", true).isEmpty());
        assertFalse(violations("x", "Settings . Global . putString(r, k, v);", true).isEmpty());
        assertFalse(violations("x", "Settings.Secure.putInt(r, k, 1)", true).isEmpty());
        assertFalse(violations("x", "\"content://com.nwd.bt.provider/x\"", true).isEmpty());
        assertFalse(violations("x", "pkg = \"com.visualframe.btphone\";", true).isEmpty());
        assertFalse(violations("x", "intent.setClassName(p, \"com.nwd.bt.BTService\");", true).isEmpty());
        assertFalse(violations("x", "new ComponentName(p, \"com.nwd.radio.RadioService\")", true).isEmpty());
        assertFalse(violations("x", "app.bindService(i, c, 0);", false).isEmpty());
        assertFalse(violations("x", "binder.transact(1, a, b, 0);", false).isEmpty());
        // leitura passiva e o ponto único não são violação
        assertTrue(violations("x", "Settings.System.getString(r, k); ctx.registerReceiver(r, f);", false).isEmpty());
        assertTrue(violations("x", "app.bindService(i, c, 0); remote.transact(1, a, b, 0);", true).isEmpty());
    }
}
