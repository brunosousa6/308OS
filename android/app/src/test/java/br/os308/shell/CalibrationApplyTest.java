package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.CalibrationLedger;

/**
 * C09: aplicar e desfazer o fator. Uma única operação ({@code BoardFeed.applyVeFactor}) grava o histórico E o
 * fator do cálculo; falha no meio não deixa os dois divergentes; desfazer devolve exatamente o fator anterior.
 * SINTETICO: só números sintéticos, nenhum quadro de carro.
 */
public class CalibrationApplyTest {
    private static final double EPS = 1e-9;

    /** Fake das Prefs em memória; {@code falhaEm} injeta a falha na escrita de UMA chave (falha no meio da operação). */
    private static final class MapStore implements KeyValueStore.Writable {
        private final Map<String, String> values = new HashMap<>();
        String falhaEm;

        @Override public String getString(String key, String def) { String v = values.get(key); return v == null ? def : v; }
        @Override public int getInt(String key, int def) { return def; }
        @Override public boolean getBool(String key, boolean def) { return def; }
        @Override public void putString(String key, String value) {
            if (key.equals(falhaEm)) throw new IllegalStateException("falha injetada em " + key);
            values.put(key, value);
        }
        @Override public void putInt(String key, int value) { }
        @Override public void putBool(String key, boolean value) { }
    }

    /** Uma única operação grava o histórico E o fator usado no cálculo, com as janelas que originaram o fator. */
    @Test
    public void aplicarGravaHistoricoEFatorNaMesmaOperacao() {
        MapStore p = new MapStore();
        int versao = BoardFeed.get().applyVeFactor(p, 1.05, 3);
        assertEquals(1, versao);
        assertEquals("1.050", p.getString(BoardFeed.KEY_VE_FACTOR, ""));   // o cálculo passa a usar 1,05
        assertEquals(1.05, BoardFeed.veFactor(p), EPS);
        List<CalibrationLedger.Entry> es = CalibrationLedger.entries(p);
        assertEquals(1, es.size());
        assertEquals(1, es.get(0).version);
        assertEquals(1.05, es.get(0).factor, EPS);
        assertEquals(3, es.get(0).intervals);
        assertEquals(1, CalibrationLedger.version(p));
    }

    /** Voltar ao padrão na mesma operação: versão nova no histórico e chave do fator limpa. */
    @Test
    public void voltarAoPadraoRegistraVersaoELimpaOFator() {
        MapStore p = new MapStore();
        assertEquals(1, BoardFeed.get().applyVeFactor(p, 1.05, 3));
        assertEquals(2, BoardFeed.get().applyVeFactor(p, null, 0));
        assertEquals("", p.getString(BoardFeed.KEY_VE_FACTOR, "x"));
        assertEquals(1.0, BoardFeed.veFactor(p), EPS);
        assertEquals(2, CalibrationLedger.version(p));
        assertEquals(1.0, CalibrationLedger.entries(p).get(1).factor, EPS);   // a volta ao padrão é uma versão
    }

    /** Aceite: falha no meio (o histórico gravou, o fator não) => o histórico volta ao que era; nada divergente. */
    @Test
    public void falhaNoMeioNaoDeixaHistoricoEFatorDivergentes() {
        MapStore p = new MapStore();
        assertEquals(1, BoardFeed.get().applyVeFactor(p, 1.02, 3));
        String historicoV1 = p.getString(CalibrationLedger.KEY, "");
        String fatorV1 = p.getString(BoardFeed.KEY_VE_FACTOR, "");
        p.falhaEm = BoardFeed.KEY_VE_FACTOR;                                  // a escrita do fator falha agora
        assertEquals(0, BoardFeed.get().applyVeFactor(p, 1.05, 3));           // recusado pela falha
        assertEquals(historicoV1, p.getString(CalibrationLedger.KEY, "x"));  // histórico intacto (sem v2 órfã)
        assertEquals(fatorV1, p.getString(BoardFeed.KEY_VE_FACTOR, "x"));     // fator intacto (continua 1,02)
        assertEquals(1, CalibrationLedger.version(p));
        assertEquals(1.02, BoardFeed.veFactor(p), EPS);
    }

    /** Aceite: desfazer devolve exatamente o fator da versão anterior e registra nova versão. */
    @Test
    public void desfazerDevolveExatamenteOFatorAnterior() {
        MapStore p = new MapStore();
        assertEquals(1, BoardFeed.get().applyVeFactor(p, 1.02, 3));
        assertEquals(2, BoardFeed.get().applyVeFactor(p, 1.05, 3));
        Double anterior = CalibrationLedger.previousFactor(p);
        assertEquals(1.02, anterior.doubleValue(), EPS);
        int versao = BoardFeed.get().applyVeFactor(p, anterior, 0);   // desfazer = nova versão com o fator anterior
        assertEquals(3, versao);
        assertEquals(1.02, BoardFeed.veFactor(p), EPS);
        assertEquals("1.020", p.getString(BoardFeed.KEY_VE_FACTOR, ""));
        CalibrationLedger.Entry ultima = CalibrationLedger.entries(p).get(2);
        assertEquals(3, ultima.version);
        assertEquals(1.02, ultima.factor, EPS);
        assertEquals(0, ultima.intervals);   // desfazer não tem janelas próprias
    }

    /** Desfazer a única versão volta ao padrão 1,0: chave limpa e versão nova registrada. */
    @Test
    public void desfazerUnicaVersaoVoltaAoPadrao() {
        MapStore p = new MapStore();
        assertEquals(1, BoardFeed.get().applyVeFactor(p, 1.05, 3));
        assertNull(CalibrationLedger.previousFactor(p));                 // antes da v1 era o padrão
        assertEquals(2, BoardFeed.get().applyVeFactor(p, null, 0));    // v2 = volta ao padrão
        assertEquals(1.0, BoardFeed.veFactor(p), EPS);
        assertEquals("", p.getString(BoardFeed.KEY_VE_FACTOR, "x"));
        assertEquals(2, CalibrationLedger.version(p));
    }

    /** Fator fora da faixa do perfil (fallback: 0,75 a 1,25): recusado, nada gravado (o cálculo jamais usaria). */
    @Test
    public void fatorForaDaFaixaDoPerfilERecusadoSemGravarNada() {
        MapStore p = new MapStore();
        assertEquals(0, BoardFeed.get().applyVeFactor(p, 1.30, 3));
        assertEquals("", p.getString(BoardFeed.KEY_VE_FACTOR, ""));
        assertEquals(0, CalibrationLedger.version(p));
        assertTrue(p.values.isEmpty());   // nem o histórico nem o fator tocaram o armazenamento
    }

    /** Sobrecarga antiga (FuelLog): continua aplicando com os trechos cheio-a-cheio como intervals. */
    @Test
    public void sobrecargaAntigaMantemOCaminhoDoFuelLog() {
        MapStore p = new MapStore();
        BoardFeed.get().applyVeFactor(p, 1.04);   // sem FuelLog ligado: intervals 0, mesma operação única
        assertEquals(1, CalibrationLedger.version(p));
        assertEquals(0, CalibrationLedger.entries(p).get(0).intervals);
        assertEquals(1.04, BoardFeed.veFactor(p), EPS);
    }

    /** Desfazeres seguidos andam para trás (C→B→A→padrão), não alternam entre os dois últimos. */
    @Test
    public void desfazeresSeguidosVoltamAoFatorAnteriorAoAplicado() {
        MapStore p = new MapStore();
        BoardFeed.get().applyVeFactor(p, 1.02, 3);   // A
        BoardFeed.get().applyVeFactor(p, 1.05, 3);   // B
        BoardFeed.get().applyVeFactor(p, 1.08, 3);   // C
        double[] esperado = {1.05, 1.02, 1.0};
        for (double alvo : esperado) {
            assertTrue(CalibrationLedger.canUndo(p));
            Double anterior = CalibrationLedger.previousFactor(p);
            assertEquals(alvo, anterior == null ? 1.0 : anterior, EPS);
            assertTrue(BoardFeed.get().applyVeFactor(p, anterior, CalibrationLedger.UNDO) > 0);
            assertEquals(alvo, BoardFeed.veFactor(p), EPS);
        }
        assertTrue(!CalibrationLedger.canUndo(p));   // tudo desfeito: nada mais a desfazer
        List<CalibrationLedger.Entry> es = CalibrationLedger.entries(p);
        assertEquals(6, es.size());
        assertTrue(es.get(5).undo);
        assertEquals(0, es.get(5).intervals);

        // aplicar depois de desfazer volta a empilhar
        BoardFeed.get().applyVeFactor(p, 1.04, 3);
        assertEquals(1.0, CalibrationLedger.previousFactor(p) == null ? 1.0 : CalibrationLedger.previousFactor(p), EPS);
    }
}
