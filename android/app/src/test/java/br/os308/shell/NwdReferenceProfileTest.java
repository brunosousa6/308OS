package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.shell.audio.AudioPolicy;
import br.os308.shell.media.NwdReferenceProfile;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import org.junit.Test;

/** Perfil de referência 308 Active 2015 (VC42/S2-S4): 31 pontos, orientação manual, nunca aplicado automaticamente. */
public class NwdReferenceProfileTest {
    private static final String ASSET = "src/main/assets/audio/perfil_308_active_2015_referencia.json";

    private static String assetText() throws IOException {
        File f = new File(ASSET);
        if (!f.exists()) f = new File("android/app/" + ASSET);   // execução a partir da raiz do repositório
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static NwdReferenceProfile asset() throws IOException {
        NwdReferenceProfile p = NwdReferenceProfile.parse(assetText());
        assertNotNull("asset deve ser válido", p);
        return p;
    }

    /** JSON de {@code n} bandas 20..; {@code hzList}/{@code db} permitem corromper um ponto. */
    private static String json(int n, String autoApply, String badBand) {
        StringBuilder b = new StringBuilder("{\"name\":\"t\",\"native_auto_apply_allowed\":").append(autoApply).append(",\"bands\":[");
        for (int i = 0; i < n; i++) {
            if (i > 0) b.append(',');
            b.append(i == 5 && badBand != null ? badBand : "{\"hz\":" + (20 + i * 100) + ",\"db\":1}");
        }
        return b.append("],\"other_recommendations\":{\"loudness\":\"off\"}}").toString();
    }

    /** Troca um trecho do texto e garante que a troca aconteceu (senão o teste não provaria nada). */
    private static String mutate(String text, String from, String to) {
        assertTrue("trecho não encontrado: " + from, text.contains(from));
        return text.replace(from, to);
    }

    @Test public void assetTem31BandasEmOrdemCrescenteNaFaixa() throws IOException {
        NwdReferenceProfile p = asset();
        assertEquals(31, p.bandCount());
        assertEquals(NwdReferenceProfile.BANDS, p.bandCount());
        assertEquals(20, p.hz(0), 0);
        assertEquals(31.5, p.hz(2), 0);
        assertEquals(20000, p.hz(30), 0);
        for (int i = 0; i < p.bandCount(); i++) {
            assertTrue(p.hz(i) >= 20 && p.hz(i) <= 20000);
            assertTrue(p.db(i) >= NwdReferenceProfile.DB_MIN && p.db(i) <= NwdReferenceProfile.DB_MAX);
            if (i > 0) assertTrue("ordem crescente em " + i, p.hz(i) > p.hz(i - 1));
        }
        assertEquals(-6, p.db(0), 0);
        assertEquals(3, p.db(7), 0);   // 100 Hz
    }

    @Test public void assetCopiaIgualAoPacoteDeAuditoriaQuandoPresente() throws IOException {
        File doc = new File("../../docs/esteira/308OS_PACOTE_AUDITORIA_VC41_PLANO_VC42/308OS_PERFIL_AUDIO_308_ACTIVE_2015_REFERENCIA.json");
        if (!doc.exists()) return;   // pacote pode ter sido arquivado
        NwdReferenceProfile a = asset();
        NwdReferenceProfile d = NwdReferenceProfile.parse(new String(Files.readAllBytes(doc.toPath()), StandardCharsets.UTF_8));
        assertNotNull(d);
        assertEquals(d.bandCount(), a.bandCount());
        for (int i = 0; i < a.bandCount(); i++) {
            assertEquals(d.hz(i), a.hz(i), 0);
            assertEquals(d.db(i), a.db(i), 0);
        }
    }

    @Test public void autoAplicacaoNativaBloqueada() throws IOException {
        NwdReferenceProfile p = asset();
        assertFalse("JSON diz false", p.autoApplyFlag());
        assertFalse(p.canAutoApplyNative());
        // mesmo que um JSON editado diga true, sem contrato confirmado nada é liberado
        NwdReferenceProfile t = NwdReferenceProfile.parse(json(31, "true", null));
        assertNotNull(t);
        assertTrue(t.autoApplyFlag());
        assertFalse(NwdReferenceProfile.NATIVE_CONTRACT_CONFIRMED);
        assertFalse(t.canAutoApplyNative());
        // flag ausente = false
        NwdReferenceProfile s = NwdReferenceProfile.parse(json(31, "null", null));
        assertNotNull(s);
        assertFalse(s.autoApplyFlag());
    }

    @Test public void recomendacoesEAjusteFisico() throws IOException {
        NwdReferenceProfile p = asset();
        List<String> rec = p.recommendationLines();
        assertEquals(6, rec.size());
        assertTrue(rec.contains("Loudness: DESLIGADO"));
        assertTrue(rec.contains("Bass Boost: DESLIGADO"));
        assertTrue(rec.contains("Virtual Bass: DESLIGADO"));
        assertTrue(rec.contains("Surround: DESLIGADO"));
        assertTrue(rec.contains("Balanço: 0 (centro)"));
        assertTrue(rec.contains("Fader: +1 (levemente para a frente)"));
        StringBuilder hw = new StringBuilder();
        for (String l : p.hardwareLines()) hw.append(l).append('\n');
        assertTrue(hw.toString().contains("HPF") && hw.toString().contains("90 Hz") && hw.toString().contains("AJUSTE FÍSICO"));
        assertTrue(hw.toString().contains("Ganho do Taramps"));
    }

    @Test public void rotulosDeBandaSemConversaoPara32() throws IOException {
        NwdReferenceProfile p = asset();
        assertEquals("31,5 Hz: -4 dB", p.bandText(2));
        assertEquals("1k Hz: 0 dB", p.bandText(17));
        assertEquals("12,5k", NwdReferenceProfile.hzLabel(12500));
        assertEquals("+3", NwdReferenceProfile.dbLabel(3));
        String list = p.bandsList(6);
        assertEquals(31, list.split("  ·  |\n", -1).length);
        assertEquals(6, list.split("\n").length);
    }

    @Test public void jsonInvalidoViraPerfilAusenteSemCrash() throws IOException {
        assertNull(NwdReferenceProfile.parse(null));
        assertNull(NwdReferenceProfile.parse(""));
        assertNull(NwdReferenceProfile.parse("não é json"));
        assertNull(NwdReferenceProfile.parse("[]"));
        assertNull(NwdReferenceProfile.parse("{}"));
        assertNull(NwdReferenceProfile.parse("{\"bands\": 5}"));
        String full = assetText();
        assertNull("truncado", NwdReferenceProfile.parse(full.substring(0, full.length() / 2)));
        assertNull("lixo no fim", NwdReferenceProfile.parse(full + " xyz"));
        assertNull("30 bandas", NwdReferenceProfile.parse(json(30, "false", null)));
        assertNull("32 bandas (não converte)", NwdReferenceProfile.parse(json(32, "false", null)));
        assertNotNull("controle: 31 bandas sintéticas válidas", NwdReferenceProfile.parse(json(31, "false", null)));
        assertNull("hz fora de ordem", NwdReferenceProfile.parse(json(31, "false", "{\"hz\":30,\"db\":1}")));
        assertNull("hz abaixo de 20", NwdReferenceProfile.parse(mutate(full, "\"hz\": 20,", "\"hz\": 19,")));
        assertNull("hz acima de 20000", NwdReferenceProfile.parse(mutate(full, "\"hz\": 20000,", "\"hz\": 20001,")));
        assertNull("db acima da faixa no asset", NwdReferenceProfile.parse(mutate(full, "\"db\": -6", "\"db\": -60")));
        assertNull("db fora da faixa", NwdReferenceProfile.parse(json(31, "false", "{\"hz\":520,\"db\":40}")));
        assertNull("db não numérico", NwdReferenceProfile.parse(json(31, "false", "{\"hz\":520,\"db\":\"alto\"}")));
        assertNull("banda sem db", NwdReferenceProfile.parse(json(31, "false", "{\"hz\":520}")));
        assertNull("hz repetido", NwdReferenceProfile.parse(json(31, "false", "{\"hz\":420,\"db\":1}")));
    }

    @Test public void cargaPorFluxoNuloOuQuebrado() throws IOException {
        assertNull(NwdReferenceProfile.load(null));
        assertNull(NwdReferenceProfile.load(new ByteArrayInputStream("{".getBytes(StandardCharsets.UTF_8))));
        InputStream boom = new InputStream() {
            @Override public int read() throws IOException { throw new IOException("falha simulada"); }
            @Override public int read(byte[] b, int o, int l) throws IOException { throw new IOException("falha simulada"); }
        };
        assertNull(NwdReferenceProfile.load(boom));
        File f = new File(ASSET);
        if (!f.exists()) f = new File("android/app/" + ASSET);
        assertNotNull(NwdReferenceProfile.load(new FileInputStream(f)));
    }

    @Test public void statusNuncaDizAtivoNaCentral() {
        for (boolean saved : new boolean[] {false, true}) {
            String s = AudioPolicy.referenceStatus(saved);
            assertFalse(s, s.toLowerCase(java.util.Locale.ROOT).contains("ativo na central"));
            assertTrue(s.contains("Perfil de referência — configure no app NWD"));
        }
        assertEquals("Perfil de referência — configure no app NWD", AudioPolicy.referenceStatus(false));
        assertTrue("com ajuste nativo salvo, padrão = manter", AudioPolicy.referenceStatus(true).startsWith("Manter ajuste atual"));
        assertTrue(AudioPolicy.DSP_SCOPE.contains("rádio FM e Bluetooth nativos não passam por ele"));
    }
}
