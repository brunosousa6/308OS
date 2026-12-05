package br.os308.audiodsp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DspConfigTest {

    @Test public void padraoConservador() {
        DspConfig c = DspConfig.defaults();
        assertFalse(c.bypass());
        assertEquals(0.0, c.preampDb(), 0);
        assertTrue(c.limiterOn());
        assertEquals(-1.0, c.ceilingDb(), 0);
        assertEquals(0.0, c.bassBoostDb(), 0);
        assertTrue(c.autoPreamp());
        for (int i = 0; i < 10; i++) assertEquals(0.0, c.graphicDb(i), 0);
        DspDesign d = DspDesign.of(c, 48000);
        assertEquals(0.0, d.totalGainDb(), 1e-12);
        assertEquals(0.0, d.magnitudeDb(1000), 1e-9);
    }

    @Test public void limitesDuros() {
        DspConfig c = new DspConfig.Builder().setBassBoost(20, 20).setGraphicDb(0, 99).setPreampDb(50)
                .setHighPass(5, 3).setLowPass(100, 9).setLimiter(true, 3).addParametric(5, 50, 100).build();
        assertEquals(DspConfig.BASS_MAX_DB, c.bassBoostDb(), 0);
        assertEquals(40.0, c.bassFreqHz(), 0);
        assertEquals(12.0, c.graphicDb(0), 0);
        assertEquals(6.0, c.preampDb(), 0);
        assertEquals(20.0, c.hpfHz(), 0);
        assertEquals(2, c.hpfOrder());
        assertEquals(2000.0, c.lpfHz(), 0);
        assertEquals(-0.1, c.ceilingDb(), 0);
        assertEquals(20.0, c.parametricFreq(0), 0);
        assertEquals(12.0, c.parametricGainDb(0), 0);
        assertEquals(10.0, c.parametricQ(0), 0);
    }

    @Test public void jsonRoundTrip() {
        DspConfig c = new DspConfig.Builder().setName("Bruno").setPreampDb(-3).setBassBoost(80, 4)
                .setGraphicDb(new double[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10}).setHighPass(70, 4).setLowPass(15000, 4)
                .addParametric(3000, -4, 2).addParametric(120, 3, 0.8).setLimiter(true, -2).setLimiterTimes(1, 120)
                .setAutoPreamp(false).setBypass(true).build();
        String j = c.toJson();
        DspConfig r = DspConfig.fromJson(j);
        assertEquals(j, r.toJson());
        assertEquals("Bruno", r.name());
        assertEquals(2, r.parametricCount());
        assertEquals(4, r.hpfOrder());
        assertTrue(r.bypass());
        assertFalse(r.autoPreamp());
    }

    @Test public void jsonInvalidoOuAusenteVoltaAoPadrao() {
        assertEquals(DspConfig.defaults().toJson(), DspConfig.fromJson("isto nao e json").toJson());
        assertEquals(DspConfig.defaults().toJson(), DspConfig.fromJson(null).toJson());
        assertEquals(DspConfig.defaults().toJson(), DspConfig.fromJson("{}").toJson());
        DspConfig c = DspConfig.fromJson("{\"preamp\":999,\"graphic\":[100,-100],\"bass\":50}");
        assertEquals(6.0, c.preampDb(), 0);
        assertEquals(12.0, c.graphicDb(0), 0);
        assertEquals(-12.0, c.graphicDb(1), 0);
        assertEquals(6.0, c.bassBoostDb(), 0);
    }

    @Test public void presetsExistemEFicamNoHeadroom() {
        assertEquals(6, DspPresets.COUNT);
        for (int i = 0; i < DspPresets.COUNT; i++) {
            DspConfig c = DspPresets.get(i);
            assertEquals(DspPresets.name(i), c.name());
            assertTrue(c.limiterOn());
            assertEquals(c.toJson(), DspConfig.fromJson(c.toJson()).toJson());
            for (int fs : new int[]{44100, 48000}) {
                DspDesign d = DspDesign.of(c, fs);
                double peak = -99;
                for (double f = 20; f <= 20000; f *= 1.02) peak = Math.max(peak, d.magnitudeDb(f));
                // pré-amp automática: nenhum ponto da curva passa de ~0 dB (margem de 0,15 dB p/ a grade de busca)
                assertTrue(DspPresets.name(i) + " pico " + peak, peak <= 0.15);
                assertTrue(d.autoPreampDb() <= 0.0);
            }
        }
        assertEquals(0.0, DspDesign.of(DspPresets.get(DspPresets.PLANO), 48000).autoPreampDb(), 1e-9);
        assertTrue(DspDesign.of(DspPresets.get(DspPresets.ROCK), 48000).autoPreampDb() < -3.5);
        assertEquals(DspPresets.get(DspPresets.ROCK).toJson(), DspPresets.byName("Rock").toJson());
        assertEquals("Plano", DspPresets.byName("???").name());
    }

    @Test public void analiticoBandaGraficaNoCentro() {
        for (int i = 0; i < 10; i++) {
            DspConfig c = new DspConfig.Builder().setAutoPreamp(false).setGraphicDb(i, 6).build();
            DspDesign d = DspDesign.of(c, 48000);
            assertEquals(6.0, d.magnitudeDb(DspConfig.GRAPHIC_FREQS[i]), 0.02);
        }
    }

    @Test public void butterworthAnaliticoNaCadeia() {
        for (int order : new int[]{2, 4}) {
            DspDesign h = DspDesign.of(new DspConfig.Builder().setHighPass(100, order).build(), 48000);
            DspDesign l = DspDesign.of(new DspConfig.Builder().setLowPass(5000, order).build(), 48000);
            assertEquals(-3.0103, h.magnitudeDb(100), 0.03);
            assertEquals(-3.0103, l.magnitudeDb(5000), 0.03);
            assertEquals(0.0, h.magnitudeDb(5000), 0.1);
            assertEquals(0.0, l.magnitudeDb(100), 0.1);
        }
    }

    @Test public void preAmpAutomaticaNaoPerdePicoDeBandaEstreita() {
        java.util.Random r = new java.util.Random(11);
        double worst = -99;
        for (int t = 0; t < 60; t++) {
            double f0 = 25 * Math.pow(700, r.nextDouble());          // 25 Hz .. ~17 kHz, inclusive pontos entre nós de grade
            DspConfig c = new DspConfig.Builder().addParametric(f0, 12, 10).addParametric(f0 * 1.9, 9, 6).build();
            for (int fs : new int[]{44100, 48000}) {
                DspDesign d = DspDesign.of(c, fs);
                double peak = -99;
                for (double f = 10; f <= 20000; f *= 1.0005) peak = Math.max(peak, d.magnitudeDb(f));
                worst = Math.max(worst, peak);
                assertTrue("f0=" + f0 + " pico liquido " + peak, peak <= 0.05);
            }
        }
        System.out.println("[audiodsp] pre-amp automatica: pior pico liquido (Q=10, +12 dB, 60 frequencias sorteadas) = " + worst + " dB");
    }
}
