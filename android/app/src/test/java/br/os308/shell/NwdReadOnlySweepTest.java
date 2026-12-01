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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Varredura estática (JVM) dos .java de vehicle/ e media/ (ADR-004/ADR-006/ADR-007 e ADR-008):
 *  - envio de broadcast SÓ em media/NwdRadioCommands.java (uma única chamada sendBroadcast; os dois broadcasts de rádio do ADR-008);
 *    variantes ordenadas/sticky/AsUser proibidas em todo lugar;
 *  - bindService/transact SÓ nos dois pontos únicos: vehicle/NwdCanBinderLink.java e media/NwdMediaBinderLink.java
 *    (exatamente um .transact( em cada);
 *  - nenhuma escrita em Settings, nenhum startService, nenhuma menção a providers/serviços/ações proibidos da NWD
 *    (troca de fonte, A2DP_CONTROL_COMMAND, teclas, EMU).
 * Os padrões são textuais: também pegam o termo em comentário, então comentários desses pacotes não devem citar estas palavras.
 */
public class NwdReadOnlySweepTest {
    private static final String CAN_LINK = "NwdCanBinderLink.java";
    private static final String MEDIA_LINK = "NwdMediaBinderLink.java";
    private static final String RADIO_SENDER = "NwdRadioCommands.java";
    /** ADR-009: a ação de troca de fonte só pode aparecer (uma vez) no guarda. */
    private static final String GUARD = "NwdMediaGuard.java";
    private static final Pattern SOURCE_CHANGE = Pattern.compile("ACTION_REQUEST_CHANGE_SOURCE");
    /** ADR-014: música BT pelo BTManager da NWD (fonte 0 + tirar mudo + tocar). Só no guarda, como a troca de fonte. */
    private static final Pattern A2DP_CONTROL = Pattern.compile("ACTION_A2DP_CONTROL_COMMAND");

    private static final Pattern SEND_BROADCAST = Pattern.compile("\\bsendBroadcast\\s*\\(");
    private static final Pattern TRANSACT = Pattern.compile("\\.transact\\s*\\(");

    /** Proibidos em qualquer arquivo de vehicle/ e media/ (inclusive os pontos únicos). */
    private static final Pattern[] FORBIDDEN = {
            // qualquer variante de envio EXCETO a forma simples sendBroadcast( (tratada à parte, só em RADIO_SENDER)
            Pattern.compile("\\bsend(?:\\w+Broadcast\\w*|Broadcast\\w+)\\s*\\("),
            Pattern.compile("\\bstartService\\s*\\("),
            Pattern.compile("\\bstartForegroundService\\s*\\("),
            Pattern.compile("Settings\\s*\\.\\s*(System|Global|Secure)\\s*\\.\\s*put\\w*\\s*\\("),
            Pattern.compile(Pattern.quote("com.nwd.bt.provider")),
            Pattern.compile(Pattern.quote("visualframe")),
            Pattern.compile(Pattern.quote("BTService")),
            Pattern.compile(Pattern.quote("RadioService")),
            Pattern.compile("ACTION_APP_IN_OUT"),
            Pattern.compile("ACTION_KEY_VALUE"),
            Pattern.compile("ACTION_TEST_KEY"),
            Pattern.compile("EMU_SEND_DATA_TO_MCU"),
            Pattern.compile("ACTION_CHANGE_SOURCE"),
    };
    /** bindService só nos pontos únicos. */
    private static final Pattern BIND = Pattern.compile("\\bbindService\\w*\\s*\\(");

    private static boolean isLink(String name) { return name.equals(CAN_LINK) || name.equals(MEDIA_LINK); }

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

    private static int count(Pattern p, String src) {
        Matcher m = p.matcher(src);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    /** Violações em um texto-fonte; {@code simpleName} decide as exceções (pontos únicos). */
    static List<String> violations(String name, String simpleName, String src) {
        List<String> v = new ArrayList<>();
        for (Pattern p : FORBIDDEN) if (p.matcher(src).find()) v.add(name + " contém " + p.pattern());
        if (!isLink(simpleName)) {
            if (BIND.matcher(src).find()) v.add(name + " contém bindService fora dos pontos únicos");
            if (TRANSACT.matcher(src).find()) v.add(name + " contém .transact( fora dos pontos únicos");
        }
        if (!simpleName.equals(GUARD) && SOURCE_CHANGE.matcher(src).find()) v.add(name + " contém ACTION_REQUEST_CHANGE_SOURCE fora do guarda");
        if (!simpleName.equals(GUARD) && A2DP_CONTROL.matcher(src).find()) v.add(name + " contém ACTION_A2DP_CONTROL_COMMAND fora do guarda");
        if (!simpleName.equals(RADIO_SENDER) && SEND_BROADCAST.matcher(src).find()) {
            v.add(name + " contém sendBroadcast( fora de " + RADIO_SENDER);
        }
        return v;
    }

    private static String read(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void vehicleEMediaSoEnviamOsDoisBroadcastsDeRadioNemEscrevemSettingsNemCitamProibidos() throws IOException {
        List<String> all = new ArrayList<>();
        int scanned = 0;
        for (String pk : new String[] {"vehicle", "media"}) {
            List<File> files = javaFiles(pkg(pk));
            assertTrue(pk + " sem arquivos .java (caminho errado?)", !files.isEmpty());
            for (File f : files) {
                scanned++;
                all.addAll(violations(pk + "/" + f.getName(), f.getName(), read(f)));
            }
        }
        assertTrue("arquivos varridos: " + scanned, scanned > 10);
        assertEquals("violações: " + all, 0, all.size());
    }

    @Test
    public void ligacaoEEnvioBinderSoExistemNosPontosUnicosComUmTransactCada() throws IOException {
        for (File link : new File[] {new File(pkg("vehicle"), CAN_LINK), new File(pkg("media"), MEDIA_LINK)}) {
            String src = read(link);
            assertTrue(link.getName() + " deve ligar", BIND.matcher(src).find());
            assertEquals(link.getName() + " deve ter exatamente um .transact(", 1, count(TRANSACT, src));
        }
    }

    @Test
    public void umUnicoSendBroadcastEmNwdRadioCommandsEUsaOGuarda() throws IOException {
        String src = read(new File(pkg("media"), RADIO_SENDER));
        assertEquals("exatamente um sendBroadcast(", 1, count(SEND_BROADCAST, src));
        assertTrue("o envio exige veredito do NwdMediaGuard", src.contains("NwdMediaGuard.Verdict") && src.contains("v.allowed"));
        // nenhum literal de ação "com.nwd..." fora do guarda: as ações vêm das constantes aprovadas
        assertFalse(Pattern.compile("\"com\\.nwd").matcher(src).find());
        int all = 0;
        for (String pk : new String[] {"vehicle", "media"}) {
            for (File f : javaFiles(pkg(pk))) all += count(SEND_BROADCAST, read(f));
        }
        assertEquals("sendBroadcast( em todo vehicle/ e media/", 1, all);
    }

    @Test
    public void trocaDeFonteSoNoGuardaUmaVezEComPacoteDoKernel() throws IOException {
        String src = read(new File(pkg("media"), GUARD));
        assertEquals("ADR-009: uma única menção à ação de troca de fonte", 1, count(SOURCE_CHANGE, src));
        // Pacote real (pm list packages); "com.nwd.kernel.setting" é só o nome do processo e não recebe nada (campo 2026-12-01).
        assertTrue("ADR-009: destino fixo no pacote com.nwd.kernel", src.contains("KERNEL_PACKAGE = \"com.nwd.kernel\";"));
        assertEquals("ADR-014: uma única menção ao comando A2DP", 1, count(A2DP_CONTROL, src));
        assertTrue("ADR-014: destino fixo no pacote com.bt.bc03", src.contains("BT_PACKAGE = \"com.bt.bc03\";"));
    }

    @Test
    public void oLinkDeMidiaSoAceitaVereditoAprovadoESemAutoCreate() throws IOException {
        String src = read(new File(pkg("media"), MEDIA_LINK));
        assertTrue(src.contains("v.allowed") && src.contains("NwdMediaGuard.Verdict"));
        assertTrue("bindService com flags 0", Pattern.compile("bindService\\([^;]*,\\s*0\\)").matcher(src).find());
    }

    @Test
    public void oDetectorPegaOsPadroesProibidos() {
        assertFalse(violations("x", "x.java", "ctx.sendBroadcast(i);").isEmpty());
        assertTrue(violations("x", RADIO_SENDER, "app.sendBroadcast(i);").isEmpty());
        assertFalse(violations("x", RADIO_SENDER, "ctx.sendOrderedBroadcast(i, null);").isEmpty());
        assertFalse(violations("x", RADIO_SENDER, "ctx.sendStickyBroadcast(i);").isEmpty());
        assertFalse(violations("x", RADIO_SENDER, "ctx.sendBroadcastAsUser(i, u);").isEmpty());
        assertFalse(violations("x", "x.java", "Settings.System.putInt(r, k, 1);").isEmpty());
        assertFalse(violations("x", MEDIA_LINK, "Settings . Global . putString(r, k, v);").isEmpty());
        assertFalse(violations("x", MEDIA_LINK, "Settings.Secure.putInt(r, k, 1)").isEmpty());
        assertFalse(violations("x", MEDIA_LINK, "\"content://com.nwd.bt.provider/x\"").isEmpty());
        assertFalse(violations("x", MEDIA_LINK, "pkg = \"com.visualframe.btphone\";").isEmpty());
        assertFalse(violations("x", MEDIA_LINK, "intent.setClassName(p, \"com.nwd.bt.BTService\");").isEmpty());
        assertFalse(violations("x", MEDIA_LINK, "new ComponentName(p, \"com.nwd.radio.RadioService\")").isEmpty());
        assertFalse(violations("x", MEDIA_LINK, "ctx.startService(i);").isEmpty());
        assertFalse(violations("x", "x.java", "app.bindService(i, c, 0);").isEmpty());
        assertFalse(violations("x", "x.java", "binder.transact(1, a, b, 0);").isEmpty());
        assertFalse(violations("x", RADIO_SENDER, "String a = \"com.nwd.action.ACTION_REQUEST_CHANGE_SOURCE\";").isEmpty());
        assertTrue(violations("x", GUARD, "String a = \"com.nwd.action.ACTION_REQUEST_CHANGE_SOURCE\";").isEmpty());
        assertFalse(violations("x", RADIO_SENDER, "String a = \"com.nwd.ACTION_A2DP_CONTROL_COMMAND\";").isEmpty());
        assertTrue(violations("x", GUARD, "String a = \"com.nwd.ACTION_A2DP_CONTROL_COMMAND\";").isEmpty());
        for (String a : new String[] {"ACTION_APP_IN_OUT", "ACTION_KEY_VALUE",
                "ACTION_TEST_KEY", "EMU_SEND_DATA_TO_MCU", "ACTION_CHANGE_SOURCE"}) {
            assertFalse(a, violations("x", RADIO_SENDER, "new Intent(KernelConstant." + a + ");").isEmpty());
        }
        // leitura passiva e os pontos únicos não são violação
        assertTrue(violations("x", "x.java", "Settings.System.getString(r, k); ctx.registerReceiver(r, f);").isEmpty());
        assertTrue(violations("x", MEDIA_LINK, "app.bindService(i, c, 0); remote.transact(1, a, b, 0);").isEmpty());
        assertTrue(violations("x", CAN_LINK, "app.bindService(i, c, 0); remote.transact(1, a, b, 0);").isEmpty());
    }
}
