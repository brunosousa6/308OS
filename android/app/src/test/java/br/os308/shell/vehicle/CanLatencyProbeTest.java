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
        assertTrue(p.summary(1, 2).contains("t0_t3_speed=n1/450/450/450"));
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
}
