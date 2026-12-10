package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * C08: espelho somente leitura do perfil Info Car/CAN. A fixture {@code /can/settings_can_20261129.txt} é a leitura REAL de
 * Settings.System da central (2026-11-29, sessão Live); {@code CanRuleConfig_trim.xml} é a estrutura do arquivo de fábrica com
 * comentários reduzidos. Todo o resto é vetor sintético, rotulado como tal.
 */
public class CanProfileTest {
    /** Fonte falsa: mapa de Settings.System, mapa de arquivos, erro e flag de simulado. */
    private static final class Fake implements CanProfile.Source {
        final Map<String, String> settings = new LinkedHashMap<>();
        final Map<String, String> files = new LinkedHashMap<>();
        final List<String> fileCalls = new ArrayList<>();
        String problem;
        boolean simulated;

        @Override public String setting(String key) { return settings.get(key); }

        @Override public String file(String path) {
            fileCalls.add(path);
            return files.get(path);
        }

        @Override public String problem() { return problem; }

        @Override public boolean simulated() { return simulated; }
    }

    private static String res(String name) throws IOException {
        InputStream in = CanProfileTest.class.getResourceAsStream(name);
        assertNotNull(name, in);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        return new String(bo.toByteArray(), "UTF-8");
    }

    private static Fake real() throws IOException {
        Fake f = new Fake();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(CanProfileTest.class.getResourceAsStream("/can/settings_can_20261129.txt"), "UTF-8"))) {
            String l;
            while ((l = br.readLine()) != null) {
                if (l.isEmpty() || l.startsWith("#")) continue;
                int t = l.indexOf('\t');
                f.settings.put(l.substring(0, t), l.substring(t + 1));
            }
        }
        return f;
    }

    // ---- captura real

    @Test public void capturaRealDaCentralVirasPerfilLidoCompleto() throws Exception {
        CanProfile p = CanProfile.read(real(), false);
        assertEquals(CanProfile.State.LIDO, p.state());
        assertEquals("com.nwd.can.service.impl.carcase.peugeot_3008.raise.CanManager", p.value("cartype.canManagerClassName"));
        assertEquals("canprovider_raise_fd", p.value("cartype.canProviderKey"));
        assertEquals("Raise(FD)", p.value("cartype.canProviderName"));
        assertEquals("38400", p.value("cartype.canUartBitrate"));
        assertEquals("Peugeot", p.value("cartype.carBandName"));
        assertEquals("308", p.value("cartype.carTypeName"));
        assertEquals("cartype_peugeot_308", p.value("cartype.carTypeKey"));
        assertEquals("2012~2015 (1Gen.)", p.value("cartype.carYearName"));
        assertEquals("Salvar TELA Pequena", p.value("cartype.carversionName"));
        assertEquals("-1", p.value("cartype.carTypeCmd"));
        assertEquals("false", p.value("cartype.isCommonCarType"));
        assertEquals("true", p.value("cartype.hasAir"));
        assertEquals("carversion_peugeot_308_2012_12_15_keep", p.value("can_carversion_key"));
        assertEquals("Peugeot - 308 - [2012~2015 (1Gen.)] - [Salvar TELA Pequena]", p.value("can_current_car_mode"));
        assertEquals("0", p.value("can_config_speed"));
        assertEquals("2", p.value("can_config_speed_source"));
        assertFalse(p.noCanBox());
        assertFalse(p.simulated());
        assertEquals("Peugeot 308 · 2012~2015 (1Gen.) · Salvar TELA Pequena · Raise(FD) · 38400 bit/s", p.summary());
    }

    @Test public void canappDebugAusenteNaCapturaRealEhAusenteNuncaZeroInventado() throws Exception {
        CanProfile p = CanProfile.read(real(), false);
        CanProfile.Item d = p.get("canapp_debug");
        assertNotNull(d);
        assertNull("ausente na central (null), não zero", d.value);
        assertFalse(d.present());
        assertEquals("ausente", p.logKeyValue());
        Fake f = real();
        f.settings.put("canapp_debug", "1");
        assertEquals("1", CanProfile.read(f, false).logKeyValue());
        f.settings.put("canapp_debug", "0");
        assertEquals("0", CanProfile.read(f, false).logKeyValue());
        f.settings.put("canapp_debug", "ligado");
        assertNull("formato inesperado = sem valor", CanProfile.read(f, false).value("canapp_debug"));
    }

    @Test public void todoItemTemChaveOrigemTipoConfiancaECaminho() throws Exception {
        Fake f = real();
        f.files.put(CanProfile.RULE_PATHS[0], res("/can/CanRuleConfig_trim.xml"));
        CanProfile p = CanProfile.read(f);
        assertTrue(p.items().size() > 40);
        Set<String> keys = new HashSet<>();
        for (CanProfile.Item i : p.items()) {
            assertTrue(i.key, i.key != null && !i.key.isEmpty());
            assertNotNull(i.key, i.origin);
            assertNotNull(i.key, i.type);
            assertNotNull(i.key, i.confidence);
            assertTrue(i.key + " caminho", i.path != null && !i.path.isEmpty());
            assertTrue("chave única " + i.key, keys.add(i.key));
        }
        assertEquals(CanProfile.Confidence.CONFIRMADO, p.get("cartype.canManagerClassName").confidence);
        assertEquals("Settings.System:can_config_app_cartype_json#canManagerClassName", p.get("cartype.canManagerClassName").path);
        assertEquals(CanProfile.Type.INTEIRO, p.get("cartype.canUartBitrate").type);
        assertEquals(CanProfile.Type.BOOLEANO, p.get("cartype.hasAir").type);
        assertEquals("só visto no código decompilado", CanProfile.Confidence.PROVAVEL, p.get("can_provider_key").confidence);
        assertNull("não capturado: ausente, não inventado", p.get("can_provider_key").value);
        assertEquals(CanProfile.Confidence.NAO_VERIFICADO, p.get("can_config_speed_source").confidence);
        assertEquals(CanProfile.Confidence.CONFIRMADO, p.get("canapp_debug").confidence);
    }

    // ---- NAO_SUPORTADO real

    @Test public void semNenhumaChaveCanEhNaoSuportadoComMotivoESemValorInventado() {
        Fake f = new Fake();
        CanProfile p = CanProfile.read(f, false);
        assertEquals(CanProfile.State.NAO_SUPORTADO, p.state());
        assertTrue(p.reason(), p.reason().contains("sem nenhuma chave can_*"));
        assertTrue(p.summary(), p.summary().startsWith("NÃO SUPORTADO"));
        assertEquals("não lido", p.logKeyValue());
        for (CanProfile.Item i : p.items()) assertNull(i.key, i.value);
        assertNull(p.value("cartype.carBandName"));
    }

    @Test public void acessoRecusadoCitaOErroNoMotivo() {
        Fake f = new Fake();
        f.problem = "SecurityException";
        CanProfile p = CanProfile.read(f, false);
        assertEquals(CanProfile.State.NAO_SUPORTADO, p.state());
        assertTrue(p.reason(), p.reason().contains("SecurityException"));
    }

    @Test public void fonteNulaEhNaoSuportada() {
        CanProfile p = CanProfile.read(null);
        assertEquals(CanProfile.State.NAO_SUPORTADO, p.state());
        assertTrue(p.items().isEmpty());
    }

    @Test public void listaOQueNaoEhLegivelSemPrivilegio() {
        CanProfile p = CanProfile.read(new Fake(), false);
        boolean canconfig = false;
        for (String[] u : p.unsupported()) if (u[0].equals("canconfig.xml") && u[1].contains("/data")) canconfig = true;
        assertTrue(canconfig);
        assertTrue(p.snapshot().contains("\"unsupported\""));
    }

    @Test public void jsonIlegivelComTextoDoModeloEhParcialSemEleEhNaoSuportado() throws Exception {
        Fake f = new Fake();
        f.settings.put("can_config_app_cartype_json", "{\"carBandName\":\"Peugeot\"");   // truncado
        f.settings.put("can_current_car_mode", "Peugeot - 308");
        CanProfile p = CanProfile.read(f, false);
        assertEquals(CanProfile.State.PARCIAL, p.state());
        assertNull("JSON truncado não vira valor", p.value("cartype.carBandName"));
        assertEquals("Peugeot - 308", p.value("can_current_car_mode"));
        assertEquals("Peugeot - 308", p.summary());
        f.settings.remove("can_current_car_mode");
        assertEquals(CanProfile.State.NAO_SUPORTADO, CanProfile.read(f, false).state());
    }

    @Test public void soTextoDoModeloSemJsonEhParcial() {
        Fake f = new Fake();
        f.settings.put("can_current_car_mode", "Peugeot - 308");
        CanProfile p = CanProfile.read(f, false);
        assertEquals(CanProfile.State.PARCIAL, p.state());
        assertTrue(p.reason(), p.reason().contains("ausente"));
    }

    @Test public void gerentePadraoEhCarroComumSemCaixaCan() {
        Fake f = new Fake();
        f.settings.put("can_config_app_cartype_json", "{\"canManagerClassName\":\"" + "com.nwd.can.service.impl.carcase.wellcome.impl.WellcomeManager"
                + "\",\"carBandKey\":\"carband_cartype_common\",\"carTypeKey\":\"cartype_no_canbus\",\"isCommonCarType\":true}");
        CanProfile p = CanProfile.read(f, false);
        assertEquals(CanProfile.State.LIDO, p.state());
        assertTrue(p.noCanBox());
        assertEquals("sem caixa CAN selecionada (carro comum)", p.summary());
    }

    @Test public void tipoInesperadoViraAusenteNuncaZero() {
        Fake f = new Fake();
        f.settings.put("can_config_app_cartype_json", "{\"canManagerClassName\":\"X\",\"carBandKey\":\"b\",\"carTypeKey\":\"t\","
                + "\"canUartBitrate\":\"abc\",\"hasAir\":\"talvez\",\"carTypeCmd\":\"\"}");
        f.settings.put("can_config_speed", "rápido");
        CanProfile p = CanProfile.read(f, false);
        assertNull(p.value("cartype.canUartBitrate"));
        assertNull(p.value("cartype.hasAir"));
        assertNull(p.value("cartype.carTypeCmd"));
        assertNull(p.value("can_config_speed"));
        assertEquals("formato inesperado", p.get("can_config_speed").note);
        assertEquals("sem marca, modelo nem bit/s inventados", "perfil sem texto de modelo", p.summary());
    }

    @Test public void simuladoNuncaViraReal() throws Exception {
        Fake f = real();
        f.simulated = true;
        CanProfile p = CanProfile.read(f, false);
        assertTrue(p.simulated());
        assertTrue(p.summary(), p.summary().startsWith("SIMULADO "));
        assertTrue(p.snapshot().contains("\"simulated\": true"));
        assertTrue(CanProfile.read(real(), false).snapshot().contains("\"simulated\": false"));
    }

    // ---- CanRuleConfig.xml (NÃO VERIFICADO)

    @Test public void canRuleConfigComBomEComentariosChinesesEhLido() throws Exception {
        String xml = res("/can/CanRuleConfig_trim.xml");
        assertTrue("fixture traz o BOM do arquivo de fábrica", xml.startsWith("\uFEFF"));
        Map<String, String> m = CanProfile.parseRuleConfig(xml);
        assertNotNull(m);
        assertEquals("65535", m.get("version_settings"));
        assertEquals("0", m.get("can_customer"));
        assertEquals("255", m.get("funtion_time.locktime_settings"));
        assertEquals("1", m.get("funtion_display.door_show_dislay"));
        assertEquals("2", m.get("funtion_onoffs.track_switch"));
        assertEquals("0", m.get("car_display.remote_dislay"));
    }

    @Test public void arquivoDeRegrasEntraComoNaoVerificadoENuncaMudaOEstado() throws Exception {
        Fake f = real();
        f.files.put(CanProfile.RULE_PATHS[1], res("/can/CanRuleConfig_trim.xml"));   // só o 2º caminho candidato existe
        CanProfile p = CanProfile.read(f);
        assertEquals(CanProfile.State.LIDO, p.state());
        assertEquals(Arrays.asList(CanProfile.RULE_PATHS), f.fileCalls.subList(0, 2));
        CanProfile.Item it = p.get("rule.funtion_display.door_show_dislay");
        assertNotNull(it);
        assertEquals("1", it.value);
        assertEquals(CanProfile.Confidence.NAO_VERIFICADO, it.confidence);
        assertEquals(CanProfile.ORIGIN_FILE, it.origin);
        assertTrue(it.path, it.path.startsWith(CanProfile.RULE_PATHS[1] + "#"));
        for (CanProfile.Item i : p.items()) if (i.key.startsWith("rule.")) assertEquals(i.key, CanProfile.Confidence.NAO_VERIFICADO, i.confidence);
    }

    @Test public void arquivoIlegivelDeixaItensDeRegraAusentesEOPerfilIntacto() throws Exception {
        CanProfile p = CanProfile.read(real(), true);
        assertEquals(CanProfile.State.LIDO, p.state());
        assertNull(p.value("rule.version_settings"));
        assertEquals("arquivo ilegível ou inexistente sem privilégio", p.get("rule.version_settings").note);
        assertNull(p.get("rule.funtion_display.door_show_dislay"));
    }

    @Test public void semArquivosNaoFazEntradaESaidaDeDisco() throws Exception {
        Fake f = real();
        CanProfile.read(f, false);
        assertTrue(f.fileCalls.isEmpty());
    }

    @Test public void arquivoDeRegrasMalformadoEhRecusado() {
        assertNull(CanProfile.parseRuleConfig("<html>não é isto</html>"));
        assertNull(CanProfile.parseRuleConfig(null));
    }

    // ---- JSON plano

    @Test public void jsonPlanoEscapesUnicodeNumerosEBooleanos() {
        Map<String, String> m = CanProfile.parseFlatJson("{\"a\":\"x\\\"y\\\\z\\n\", \"b\": 38400, \"c\":true,\"d\":null, \"e\":\"\\u00e7\",\"f\":-1}");
        assertNotNull(m);
        assertEquals("x\"y\\z\n", m.get("a"));
        assertEquals("38400", m.get("b"));
        assertEquals("true", m.get("c"));
        assertFalse(m.containsKey("d"));
        assertEquals("ç", m.get("e"));
        assertEquals("-1", m.get("f"));
        assertTrue(CanProfile.parseFlatJson("{}").isEmpty());
        assertTrue(CanProfile.parseFlatJson("  { }  ").isEmpty());
    }

    @Test public void jsonMalformadoOuAninhadoEhNulo() {
        for (String bad : new String[] {null, "", "x", "{", "{\"a\"}", "{\"a\":}", "{\"a\":1,}", "{\"a\":1} lixo", "{\"a\":{\"b\":1}}", "{\"a\":[1]}",
                "{\"a\":\"\\q\"}", "{\"a\":\"abc}", "{\"a\":\"\\u12\"}", "[1]"}) {
            assertNull(String.valueOf(bad), CanProfile.parseFlatJson(bad));
        }
    }

    // ---- saneamento e snapshot

    @Test public void saneamentoRemoveVinMacImeiEChavesSensiveis() {
        String vin = "VF3LCBHZHFS123456";
        assertEquals(17, vin.length());
        assertEquals("VIN " + CanProfile.REDACTED, CanProfile.sanitize("k", "VIN " + vin));
        assertEquals(CanProfile.REDACTED, CanProfile.sanitize("k", vin.toLowerCase(java.util.Locale.ROOT)));
        assertEquals("a " + CanProfile.REDACTED + " b", CanProfile.sanitize("k", "a AA:BB:CC:11:22:33 b"));
        assertEquals(CanProfile.REDACTED, CanProfile.sanitize("k", "aa-bb-cc-11-22-33"));
        assertEquals("imei " + CanProfile.REDACTED, CanProfile.sanitize("k", "imei 356938035643809"));
        assertEquals(CanProfile.REDACTED, CanProfile.sanitize("vin", "qualquer"));
        assertEquals(CanProfile.REDACTED, CanProfile.sanitize("device.mac", "x"));
        assertEquals(CanProfile.REDACTED, CanProfile.sanitize("bluetooth_address", "x"));
        assertEquals(CanProfile.REDACTED, CanProfile.sanitize("ro.serialno", "x"));
        assertNull(CanProfile.sanitize("k", null));
    }

    @Test public void saneamentoNaoMutilaValoresReaisDoPerfil() throws Exception {
        CanProfile p = CanProfile.read(real(), false);
        for (CanProfile.Item i : p.items()) {
            if (i.value != null) assertEquals(i.key, i.value, CanProfile.sanitize(i.key, i.value));
        }
    }

    @Test public void snapshotNaoVazaVinNemMacMesmoSeOPerfilTrouxer() throws Exception {
        Fake f = real();
        f.settings.put("can_current_car_mode", "Peugeot VF3LCBHZHFS123456 AA:BB:CC:11:22:33 356938035643809");
        f.settings.put("can_config_app_cartype_json", f.settings.get("can_config_app_cartype_json").replace("\"Peugeot\"", "\"Peugeot AA:BB:CC:11:22:33\""));
        String s = CanProfile.read(f, false).snapshot();
        assertFalse(s, s.contains("VF3LCBHZHFS123456"));
        assertFalse(s, s.contains("AA:BB:CC:11:22:33"));
        assertFalse(s, s.contains("356938035643809"));
        assertTrue(s.contains(CanProfile.REDACTED));
    }

    @Test public void snapshotTemEsquemaSomenteLeituraEUmaLinhaPorItem() throws Exception {
        Fake f = real();
        f.files.put(CanProfile.RULE_PATHS[0], res("/can/CanRuleConfig_trim.xml"));
        CanProfile p = CanProfile.read(f);
        String s = p.snapshot();
        assertTrue(s.contains("\"schema\": \"308os.can_profile/1\""));
        assertTrue(s.contains("\"readOnly\": true"));
        assertTrue(s.contains("\"state\": \"LIDO\""));
        assertTrue(s.contains("\"caveat\""));
        int lines = 0;
        for (String l : s.split("\n")) {
            if (!l.startsWith("    {\"key\": ") || l.contains("\"reason\"")) continue;
            lines++;
            for (String field : new String[] {"\"origin\"", "\"type\"", "\"confidence\"", "\"path\"", "\"value\"", "\"note\""}) assertTrue(l, l.contains(field));
        }
        assertEquals(p.items().size(), lines);
        assertTrue("ausente exportado como null", s.contains("\"key\": \"canapp_debug\"") && s.contains("\"value\": null"));
        assertFalse("sem NaN nem valores inventados", s.contains("NaN"));
        int open = 0;
        for (char c : s.toCharArray()) open += c == '{' || c == '[' ? 1 : c == '}' || c == ']' ? -1 : 0;
        assertEquals(0, open);
    }

    @Test public void snapshotDeNaoSuportadoCarregaOMotivoENenhumValor() {
        String s = CanProfile.read(new Fake(), false).snapshot();
        assertTrue(s.contains("\"state\": \"NAO_SUPORTADO\""));
        assertTrue(s.contains("sem nenhuma chave can_*"));
        assertFalse(s.contains("\"value\": \""));
    }

    @Test public void textoDaTelaMostraEstadoMotivoELogCanSemOferecerTroca() throws Exception {
        String t = CanProfile.read(real(), false).text();
        assertTrue(t, t.startsWith("Peugeot 308 · 2012~2015 (1Gen.) · Salvar TELA Pequena · Raise(FD) · 38400 bit/s"));
        assertTrue(t, t.contains("Estado: LIDO"));
        assertTrue(t, t.contains("Chave canapp_debug = ausente"));
        assertTrue(t, t.contains("não prova que o log está ativo"));
        assertFalse("nunca afirma 'ligado/desligado'", t.contains("desligado") || t.contains("ligado)"));
        assertTrue(t, t.contains("Somente leitura"));
        String n = CanProfile.read(new Fake(), false).text();
        assertTrue(n, n.startsWith("NÃO SUPORTADO: "));
        assertTrue(n, n.contains("Estado: NAO_SUPORTADO — "));
        assertTrue("sem perfil o log é 'não lido', nunca inferido", n.contains("Chave canapp_debug = não lido"));
    }

    @Test public void erroDeAcessoComChaveNulaEhNaoLidoNuncaAusenteNemDesligado() throws Exception {
        Fake f = real();
        f.problem = "SecurityException";   // um erro durante a leitura, mesmo com o resto do perfil legível
        CanProfile p = CanProfile.read(f, false);
        assertEquals(CanProfile.State.LIDO, p.state());
        assertEquals("não lido (SecurityException)", p.logKeyValue());
        assertTrue(p.text(), p.text().contains("canapp_debug = não lido (SecurityException)"));
        assertNull(p.value("canapp_debug"));
    }

    @Test public void valorLiteralDaChaveAparecePeloQueEh() throws Exception {
        Fake f = real();
        f.settings.put("canapp_debug", "1");
        String t = CanProfile.read(f, false).text();
        assertTrue(t, t.contains("canapp_debug = 1 "));
        assertTrue(t, t.contains("só a lê ao iniciar o processo"));
    }

    // ---- somente leitura por construção

    @Test public void interfaceDeAcessoSoTemLeituraENaoHaMetodoDeEscritaNoPerfil() {
        Set<String> names = new HashSet<>();
        for (java.lang.reflect.Method m : CanProfile.Source.class.getMethods()) names.add(m.getName());
        assertEquals(new HashSet<>(Arrays.asList("setting", "file", "problem", "simulated")), names);
        for (java.lang.reflect.Method m : CanProfile.class.getMethods()) {
            String n = m.getName().toLowerCase(java.util.Locale.ROOT);
            assertFalse(n, n.startsWith("put") || n.startsWith("write") || n.startsWith("change") || n.startsWith("switch") || n.startsWith("select"));
        }
    }
}
