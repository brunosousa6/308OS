package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import org.junit.Test;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.NwdTripFrame;
import br.os308.shell.vehicle.NwdTripStore;
import br.os308.shell.vehicle.TripCalibrationMath;
import br.os308.shell.vehicle.TripCalibrationSampler;

/**
 * C08: persistência das janelas de calibração — 3 janelas em 3 processos chegam a CANDIDATO; arquivo corrompido não
 * quebra a abertura; mudança do fator VE invalida as amostras antigas. SINTETICO: só números sintéticos (nenhum quadro
 * de carro).
 */
public class TripCalibrationPersistenceTest {
    private static final double EPS = 1e-9;
    /** Monos crescentes (o TTL é por quadro, não por janela): t0 = T0 + i*PASSO e t1 = t0 + DURACAO. */
    private static final long T0 = 1_000_000, PASSO = 3_000_000, DURACAO = 2_000_000;

    /** Fake key-aware (diferente do MemoryLedger antigo, que ignorava a chave): HashMap real por chave. */
    private static final class MapStore implements KeyValueStore.Writable {
        private final Map<String, String> values = new HashMap<>();

        @Override public String getString(String key, String def) {
            String v = values.get(key);
            return v == null ? def : v;
        }
        @Override public int getInt(String key, int def) { return def; }
        @Override public boolean getBool(String key, boolean def) { return def; }
        @Override public void putString(String key, String value) { values.put(key, value); }
        @Override public void putInt(String key, int value) { }
        @Override public void putBool(String key, boolean value) { }
    }

    /** Aceite 1 do cartão C08: 3 janelas em 3 processos diferentes resultam em CANDIDATO. */
    @Test
    public void tresJanelasEmTresProcessosDistintosChegamACandidato() {
        MapStore ledger = new MapStore();
        TripCalibrationSampler processo1 = new TripCalibrationSampler(ledger);
        coleta(processo1, "0", 0);
        processo1.save();

        TripCalibrationSampler processo2 = new TripCalibrationSampler(ledger);   // processo 2: releu o gravado
        assertEquals(1, processo2.aggregate().n);
        coleta(processo2, "1", 1);
        processo2.save();

        TripCalibrationSampler processo3 = new TripCalibrationSampler(ledger);   // processo 3: releu de novo
        assertEquals(2, processo3.aggregate().n);
        coleta(processo3, "2", 2);

        TripCalibrationMath.Result r = processo3.aggregate();
        assertEquals(3, r.n);
        assertEquals(TripCalibrationMath.Status.CANDIDATO, r.status);
        assertEquals(1.0, r.factor, EPS);
    }

    /** Aceite 2 do cartão C08: arquivo corrompido não quebra a abertura (a linha válida sobrevive ao lixo). */
    @Test
    public void arquivoCorrompidoNaoQuebraAAbertura() {
        MapStore ledger = new MapStore();
        String misto = "lixo sem separador\n"                     // lixo total (sem ';')
                + "1;20;2.0000\n"                                 // campos a menos
                + "9;20;2.0000;1.0000;5000000;\n"                 // versão futura
                + "1;20;2.0000;1.0000;0;\n"                       // sem data civil
                + "1;vinte;dois;1.0000;5000000;\n"                // letras no lugar de números
                + "1;20;2.0000;1.0000;5000000;";                  // a única válida (regime "" atual)
        ledger.putString(TripCalibrationSampler.SAMPLES_KEY, misto);
        TripCalibrationSampler sampler = new TripCalibrationSampler(ledger);   // não pode lançar
        assertEquals(1, sampler.aggregate().n);

        MapStore soLixo = new MapStore();
        soLixo.putString(TripCalibrationSampler.SAMPLES_KEY, "sem separador\noutra linha sem formato");
        TripCalibrationSampler zerado = new TripCalibrationSampler(soLixo);
        assertEquals(0, zerado.aggregate().n);   // só lixo: nada volta...
        coleta(zerado, "0", 0);                   // ...mas a coleta segue normal
        assertEquals(1, zerado.aggregate().n);
    }

    /** Fator VE mudou => as amostras do regime antigo não valem mais (no arquivo e no processo vivo). */
    @Test
    public void mudancaDoFatorVEInvalidaAsAmostrasAntigas() {
        MapStore ledger = new MapStore();
        TripCalibrationSampler sampler = new TripCalibrationSampler(ledger);
        coleta(sampler, "0", 0);
        coleta(sampler, "1", 1);
        sampler.save();

        ledger.putString(BoardFeed.KEY_VE_FACTOR, "0.950");
        assertEquals(0, new TripCalibrationSampler(ledger).aggregate().n);

        TripCalibrationSampler regimeNovo = new TripCalibrationSampler(ledger);
        coleta(regimeNovo, "2", 2);
        coleta(regimeNovo, "3", 3);
        coleta(regimeNovo, "4", 4);
        regimeNovo.save();

        ledger.putString(BoardFeed.KEY_VE_FACTOR, "1.020");
        assertEquals(0, new TripCalibrationSampler(ledger).aggregate().n);

        // caminho DENTRO do processo: o BoardFeed chama invalidate() logo após gravar o fator novo
        TripCalibrationSampler vivo = new TripCalibrationSampler(ledger);
        coleta(vivo, "5", 5);
        vivo.save();
        ledger.putString(BoardFeed.KEY_VE_FACTOR, "1.100");
        vivo.invalidate();
        assertEquals(0, vivo.aggregate().n);
        assertEquals("", ledger.getString(TripCalibrationSampler.SAMPLES_KEY, "nao-limpo"));
        coleta(vivo, "6", 6);   // as próximas janelas persistem no regime novo
        vivo.save();
        assertEquals(1, new TripCalibrationSampler(ledger).aggregate().n);
    }

    /** No máximo 24 amostras: ficam as mais recentes (no arquivo restaurado e no sampler vivo). */
    @Test
    public void gravaNoMaximoVinteEQuatroAmostras() {
        MapStore ledger = new MapStore();
        StringBuilder trinta = new StringBuilder();
        for (int i = 0; i < 30; i++) {
            double fator = i < 6 ? 1.5 : 1.0;   // as 6 primeiras são de outro fator; as 24 últimas, de 1,0
            double oem = i < 6 ? 3.0 : 2.0;
            if (i > 0) trinta.append('\n');
            trinta.append(String.format(Locale.ROOT, "%d;%d;%.4f;%.4f;%d;",
                    TripCalibrationSampler.FORMAT_VERSION, 20, oem, fator, 1_000_000L + i * 1_000_000L));
        }
        ledger.putString(TripCalibrationSampler.SAMPLES_KEY, trinta.toString());
        TripCalibrationSampler sampler = new TripCalibrationSampler(ledger);
        assertEquals(24, sampler.aggregate().n);
        assertEquals(1.0, sampler.aggregate().factor, EPS);   // ficaram as mais recentes

        MapStore vivoLedger = new MapStore();
        TripCalibrationSampler vivo = new TripCalibrationSampler(vivoLedger);
        for (int i = 0; i < 25; i++) coleta(vivo, "w" + i, i);
        vivo.save();
        String blob = vivoLedger.getString(TripCalibrationSampler.SAMPLES_KEY, "");
        assertEquals(24, blob.split("\n").length);
        assertTrue(blob.contains(";" + dataDe(24) + ";"));   // a janela mais recente ficou
        assertFalse(blob.contains(";" + dataDe(0) + ";"));   // a mais antiga caiu
    }

    /** Amostra aceita mas sem data civil (wallMs = 0) fica na memória e não é gravada. */
    @Test
    public void amostraSemDataCivilNaoEGravada() {
        MapStore ledger = new MapStore();
        TripCalibrationSampler sampler = new TripCalibrationSampler(ledger);
        assertTrue(sampler.begin("sem-data", 1_000_000, 0, 0, tripASemData(1_000_000, 0, 0)));
        assertTrue(sampler.end("sem-data", 3_000_000, 2, 20, tripASemData(3_000_000, 20, 100)).accepted());
        assertEquals(1, sampler.aggregate().n);   // na memória vale
        sampler.save();
        assertEquals("", ledger.getString(TripCalibrationSampler.SAMPLES_KEY, ""));   // no arquivo, não
        assertEquals(0, new TripCalibrationSampler(ledger).aggregate().n);
    }

    /** Janela válida: aceita com km 20, litros OEM 2,0, base 2,0 L e fator 1,0 (CANDIDATO com 3). */
    private static void coleta(TripCalibrationSampler sampler, String id, int indice) {
        long t0 = T0 + indice * PASSO, t1 = t0 + DURACAO;
        assertTrue(sampler.begin(id, t0, 0, 0, tripA(t0, 0, 0)));
        assertTrue(sampler.end(id, t1, 2, 20, tripA(t1, 20, 100)).accepted());
    }

    /** Hora civil (wallMs) da janela de índice informado: a data do quadro OEM que fechou a janela. */
    private static long dataDe(int indice) {
        return T0 + indice * PASSO + DURACAO;
    }

    /** Quadro FD 0x34 sintético, no padrão do TripCalibrationSamplerTest (mesma soma de conferência). */
    private static NwdTripFrame frame(int km, int rawL100) {
        int checksum = (9 + 0x34 + (rawL100 >> 8) + (rawL100 & 255) + (km >> 8) + (km & 255)) & 255;
        String hex = String.format(Locale.ROOT, "FD0934%04X0000%04X%02X", rawL100, km, checksum);
        NwdTripFrame frame = NwdTripFrame.parse(hex);
        assertNotNull(frame);
        return frame;
    }

    /** Carimba o quadro pela API pública do store (fora do pacote vehicle o Stamped não se constrói direto). */
    private static NwdTripStore.Stamped tripA(long mono, int km, int rawL100) {
        NwdTripStore st = new NwdTripStore(() -> 0);
        st.put(frame(km, rawL100), mono);   // hora civil = mono: monos crescentes => datas distintas
        NwdTripStore.Stamped s = st.latest(NwdTripFrame.TRIP_A);
        assertNotNull(s);
        return s;
    }

    /** Quadro SEM data civil: só o put público de 5 argumentos consegue carimbar wallMs = 0. */
    private static NwdTripStore.Stamped tripASemData(long mono, int km, int rawL100) {
        NwdTripStore st = new NwdTripStore(() -> 0);
        assertTrue(st.put(frame(km, rawL100), mono, 0, 0, false));
        NwdTripStore.Stamped s = st.latest(NwdTripFrame.TRIP_A);
        assertNotNull(s);
        return s;
    }
}
