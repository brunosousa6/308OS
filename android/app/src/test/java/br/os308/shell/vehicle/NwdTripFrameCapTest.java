package br.os308.shell.vehicle;

import static org.junit.Assert.*;

import org.junit.Test;

/** V6F-02: o ramo FD tem o mesmo teto de plausibilidade (300 L/100 km) do ramo 2E. */
public class NwdTripFrameCapTest {
    private static String fd(int raw) {
        int[] b = {0x09, 0x34, raw >> 8, raw & 255, 0x00, 0x32, 0x00, 0x3D};
        int sum = 0;
        for (int v : b) sum += v;
        StringBuilder sb = new StringBuilder("FD");
        for (int v : b) sb.append(String.format("%02X", v));
        return sb.append(String.format("%02X", sum & 255)).toString();
    }

    private static String e2(int raw) {
        int[] b = {0x34, 0x06, raw >> 8, raw & 255, 0x00, 0x32, 0x00, 0x3D};
        int sum = 0;
        for (int i = 0; i < b.length; i++) sum += b[i];
        // 2E tipo(1) len(PAYLOAD) payload ck = ~soma & 0xFF
        StringBuilder sb = new StringBuilder("2E");
        for (int v : b) sb.append(String.format("%02X", v));
        return sb.append(String.format("%02X", (sum & 255) ^ 255)).toString();
    }

    @Test public void fdCapIs300() {
        assertEquals(300.0f, NwdTripFrame.fromLog("SourceFile--distribution--1------" + fd(3000)).oil, 0.001f);
        assertNull(NwdTripFrame.fromLog("SourceFile--distribution--1------" + fd(3001)).oil);
        assertNull(NwdTripFrame.fromLog("SourceFile--distribution--1------" + fd(0x1000)).oil);   // 409,6
        assertNull(NwdTripFrame.fromLog("SourceFile--distribution--1------" + fd(0x1999)).oil);   // sentinela PROVÁVEL
        assertEquals(8.3f, NwdTripFrame.fromLog("SourceFile--distribution--1------" + fd(83)).oil, 0.001f);
    }

    @Test public void twoEBranchKeepsSameCap() {
        NwdTripFrame ok = NwdTripFrame.fromLog("DataHandler.java SourceFile--distribution--1------" + e2(3000));
        NwdTripFrame bad = NwdTripFrame.fromLog("DataHandler.java SourceFile--distribution--1------" + e2(3001));
        if (ok != null) assertEquals(300.0f, ok.oil, 0.001f);
        if (bad != null) assertNull(bad.oil);
        assertTrue("ao menos um quadro 2E deve decodificar para o teste valer", ok != null || bad != null);
    }
}
