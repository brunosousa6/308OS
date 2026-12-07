package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

public class CanLatencyProbeTest {
    private final boolean[] flag = {false};
    private CanLatencyProbe probe() {
        return CanLatencyProbe.forTest(new CanLatencyProbe.FlagSource() { @Override public boolean isOn() { return flag[0]; } });
    }

    @Test public void desligadaNaoGravaNada() {
        CanLatencyProbe p = probe();
        p.onCallback(100); p.onMerge(100, 101, true, true); p.onRead(200); p.onBoard(300);
        assertFalse(p.anyRecorded());
        p.poll(0, 0, 0);                       // flag ausente: segue desligada
        p.onCallback(400);
        assertFalse(p.anyRecorded());
    }

    @Test public void ativaPeloFlagECadeiaT0T3() {
        CanLatencyProbe p = probe();
        flag[0] = true;
        p.poll(0, 1000, 5000);
        assertTrue(p.enabled());
        p.onCallback(1000); p.onCallback(1500);
        p.onMerge(1500, 1502, true, false);
        p.onRead(1900);
        p.onBoard(1950);
        assertEquals(500, p.stats(CanLatencyProbe.CB_GAP)[1]);
        assertEquals(2, p.stats(CanLatencyProbe.T0_T1)[1]);
        assertEquals(400, p.stats(CanLatencyProbe.T0_T2_SPEED)[1]);
        assertEquals(450, p.stats(CanLatencyProbe.T0_T3_SPEED)[1]);
        assertEquals(50, p.stats(CanLatencyProbe.T2_T3)[1]);
        assertTrue(p.summary(1, 2).contains("t0_t3_speed=n1/450/450/450/450/t1"));
        flag[0] = false;
        p.poll(10_000, 0, 0);                  // reavalia a cada 10 s
        assertFalse(p.enabled());
    }

    @Test public void flagSoEReavaliadoACada10s() {
        CanLatencyProbe p = probe();
        p.poll(0, 0, 0);
        flag[0] = true;
        p.poll(5000, 0, 0);
        assertFalse(p.enabled());
        p.poll(10_000, 0, 0);
        assertTrue(p.enabled());
    }

    @Test public void tetoDoAnelEOverrun() {
        CanLatencyProbe p = probe();
        flag[0] = true;
        p.poll(0, 0, 0);
        for (int i = 0; i < 1000; i++) p.onRead(i * 10L);
        assertEquals(999, p.total(CanLatencyProbe.READ_GAP));
        long[] s = p.stats(CanLatencyProbe.READ_GAP);
        assertEquals(CanLatencyProbe.CAP, s[0]);       // teto
        assertEquals(10, s[1]);
        p.onMerge(0, 0, true, false);
        p.onMerge(10, 10, true, false);                // renovação sem T3: overrun
        assertTrue(p.summary(0, 0).contains("overrun=1"));
    }

    @Test public void desligadaNaoConsultaOFlagPorEventoNemGravaTripInfo() {
        final int[] calls = {0};
        CanLatencyProbe p = CanLatencyProbe.forTest(new CanLatencyProbe.FlagSource() {
            @Override public boolean isOn() { calls[0]++; return false; }
        });
        p.poll(0, 0, 0);
        assertEquals(1, calls[0]);
        for (int i = 0; i < 5000; i++) {
            p.onCallback(i); p.onMerge(i, i, true, true); p.onRead(i); p.onBoard(i); p.onModelEnd(i);
            p.onTripLog(0x34, i, i); p.onTripRefused(); p.onLayout(0, -1, i); p.onPixel(0, -1, i);
            p.poll(i, 0, 0);                    // dentro dos 10 s: nenhuma E/S
        }
        assertEquals("o arquivo-flag só é tocado pelo poll de 10 s", 1, calls[0]);
        assertFalse(p.anyRecorded());
    }

    @Test public void cadeiaTripInfoComIdDeSequenciaEDescarte() {
        CanLatencyProbe p = probe();
        flag[0] = true;
        p.poll(0, 0, 0);
        // publicação em t=1000, leitura do log em 31000 (atraso observável 30 s), board em 31200, modelo em 31250
        p.onTripLog(0x34, 1000, 31_000);
        assertEquals(1, p.currentSeq(CanLatencyProbe.CH_T34));
        p.onBoard(31_200);
        p.onModelEnd(31_250);
        assertEquals(30_000, p.stats(CanLatencyProbe.seg(CanLatencyProbe.CH_T34, CanLatencyProbe.ST_READ))[1]);
        assertEquals(30_200, p.stats(CanLatencyProbe.seg(CanLatencyProbe.CH_T34, CanLatencyProbe.ST_BOARD))[1]);
        assertEquals(30_250, p.stats(CanLatencyProbe.seg(CanLatencyProbe.CH_T34, CanLatencyProbe.ST_MODEL))[1]);
        // layout de outra amostra (ID errado) não é pareado; pixel sem layout não existe
        p.onPixel(CanLatencyProbe.CH_T34, 1, 31_300);
        assertEquals(0, p.stats(CanLatencyProbe.seg(CanLatencyProbe.CH_T34, CanLatencyProbe.ST_PIXEL))[0]);
        p.onLayout(CanLatencyProbe.CH_T34, 99, 31_300);
        assertEquals(0, p.stats(CanLatencyProbe.seg(CanLatencyProbe.CH_T34, CanLatencyProbe.ST_LAYOUT))[0]);
        p.onLayout(CanLatencyProbe.CH_T34, 1, 31_320);
        assertEquals(30_320, p.stats(CanLatencyProbe.seg(CanLatencyProbe.CH_T34, CanLatencyProbe.ST_LAYOUT))[1]);
        // amostra superada antes de chegar ao board = descarte
        p.onTripLog(0x35, 2000, 2100);
        p.onTripLog(0x35, 3000, 3100);
        assertEquals(1, p.dropped(CanLatencyProbe.CH_T35));
        String sum = p.summary(0, 0);
        assertTrue(sum, sum.contains("fmt=v2 clk=elapsed"));
        assertTrue(sum, sum.contains("ch_trip35=2/1/0"));
        assertTrue(sum, sum.contains("ch_trip34=1/0/1"));
        assertTrue(sum, sum.contains("trip34_pub_read=n1/30000/30000/30000/30000/t1"));
        assertTrue(sum, sum.contains("trip33_pub_read=n0/0/0/0/0/t0"));   // sem TripInfo 0x33: ausência declarada pelo n=0
    }
}
