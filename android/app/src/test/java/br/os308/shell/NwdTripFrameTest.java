package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import br.os308.shell.vehicle.NwdTripFrame;

/**
 * Quadros SINTÉTICOS montados pelo formato do código da NWD, com os números que o usuário leu no painel em 2026-12-01.
 * Não são captura do carro: provam o decodificador, não a unidade nem que a caixa envia os quadros.
 */
public class NwdTripFrameTest {
    private static String frame(int type, int... vals) {
        StringBuilder sb = new StringBuilder(String.format("2E%02X%02X", type, vals.length * 2));
        int sum = type + vals.length * 2;
        for (int v : vals) {
            sb.append(String.format("%04X", v));
            sum += (v >> 8) + (v & 255);
        }
        return sb.append(String.format("%02X", (sum & 255) ^ 255)).toString();
    }

    private static String line(String hex) {
        return "D/CAN     ( 7771): DataHandler.java--distribution--266------" + hex;
    }

    @Test public void tripAeB() {
        NwdTripFrame a = NwdTripFrame.fromLog(line(frame(0x34, 45, 13, 27)));
        assertEquals(0x34, a.type);
        assertEquals(4.5f, a.oil, 0.001f);
        assertEquals(13f, a.second, 0f);
        assertEquals(27f, a.third, 0f);
        NwdTripFrame b = NwdTripFrame.fromLog(line(frame(0x35, 61, 21, 1346)));
        assertEquals(6.1f, b.oil, 0.001f);
        assertEquals(1346f, b.third, 0f);
    }

    @Test public void autonomia() {
        NwdTripFrame f = NwdTripFrame.fromLog(line(frame(0x33, 80, 280, 100)));
        assertEquals(280f, f.second, 0f);
        assertEquals(100f, f.third, 0f);
    }

    @Test public void foraDaFaixaViraNulo() {
        NwdTripFrame f = NwdTripFrame.fromLog(line(frame(0x33, 0xFFFF, 2001, 6001)));
        assertNull(f.oil);
        assertNull(f.second);
        assertNull(f.third);
        assertNull(NwdTripFrame.fromLog(line(frame(0x35, 1, 251, 10000))).second);
    }

    @Test public void recusaLixo() {
        String ok = frame(0x34, 45, 13, 27);
        assertNull(NwdTripFrame.fromLog(null));
        assertNull(NwdTripFrame.fromLog("sem quadro"));
        assertNull(NwdTripFrame.fromLog(line(ok.substring(0, ok.length() - 2) + "00")));   // checksum
        assertNull(NwdTripFrame.fromLog(line(ok.substring(0, 12))));                        // truncado
        assertNull(NwdTripFrame.fromLog(line(frame(0x29, 1, 2, 3))));                       // outro tipo
        assertNull(NwdTripFrame.fromLog(line(frame(0x34, 45, 13))));                        // curto
        assertNull(NwdTripFrame.fromLog("D/X ( 1): qualquer------" + ok));                  // outra origem
    }
}
