package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdScheduler;
import br.os308.shell.vehicle.SignalBank;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Provedor com adaptador "real" (transporte não simulado, falso): descoberta, níveis, MIL e modo 03, validade POR SINAL.
 * ELM sintético (não é captura) com relógio monotônico falso; 420 ms por comando.
 */
public class ObdExtrasProviderTest {
    private static CarSim car(FakeMono clk) {
        CarSim f = CarSim.car308(clk);
        f.answers.put("0100", "41 00 98 3B 80 03");        // 01,04,05,0B,0C,0D,0F,10,11,1F,20
        f.answers.put("0120", "41 20 80 00 00 01");        // 21, 40
        f.answers.put("0140", "41 40 00 00 40 00");        // 52
        f.answers.put("0101", "41 01 82 07 65 04");        // MIL acesa, 2 códigos
        f.answers.put("0152", "41 52 FF");                 // 100 % etanol
        f.answers.put("011F", "41 1F 00 3C");
        f.answers.put("03", "43 02 01 33 03 00");
        return f;
    }

    private static Obd2VehicleProvider prov(CarSim f, FakeMono clk) { return new Obd2VehicleProvider(f, 50, 0, clk); }

    @Test public void descobreLeExtrasEMilComCodigos() {
        FakeMono clk = new FakeMono();
        CarSim f = car(clk);
        Obd2VehicleProvider p = prov(f, clk);
        VehicleSnapshot s = null;
        for (int i = 0; i < 8; i++) s = p.snapshot(i * 1_000L);   // fundo: rápidos toda passada; médios e lentos entram aos poucos
        assertEquals(800f, s.rpm, 0.01f);
        assertEquals(35f, s.mapKpa, 0f);
        assertEquals(100f, s.ethanolPct, 0.5f);
        assertEquals(Boolean.TRUE, s.milOn);
        assertEquals(Integer.valueOf(2), s.dtcCount);
        assertEquals(Arrays.asList("P0133", "P0300"), s.dtcCodes);
        assertTrue(f.sent.contains("0100"));
        assertEquals(1, java.util.Collections.frequency(f.sent, "0100"));   // descoberta uma vez por conexão
        for (String c : f.sent) assertFalse("nunca apagar DTC: " + c, c.equals("04"));
        assertTrue(p.lastInfo().status.equals("ok") || p.lastInfo().status.equals("partial"));   // NO DATA de PID não declarado não é falha
    }

    /** O carro anuncia 2 códigos e a lista vem NO DATA: é "sem leitura", nunca "nenhum"; a nova tentativa vem logo. */
    @Test public void listaDeCodigosSemRespostaNaoViraNenhum() {
        FakeMono clk = new FakeMono();
        CarSim f = car(clk);
        f.answers.put("03", "NO DATA");
        Obd2VehicleProvider p = prov(f, clk);
        VehicleSnapshot s = null;
        for (int i = 0; i < 8; i++) s = p.snapshot(i * 1_000L);
        assertEquals(Integer.valueOf(2), s.dtcCount);
        assertTrue("lista vazia afirmaria nenhum código", s.dtcCodes == null || !s.dtcCodes.isEmpty());
        f.answers.put("03", "43 02 01 33 03 00");
        for (int i = 8; i < 24; i++) s = p.snapshot(i * 1_000L);
        assertEquals(Arrays.asList("P0133", "P0300"), s.dtcCodes);
    }

    /** Estava em zero, surgem 2 códigos e a lista não responde: o "nenhum" de antes não pode continuar. */
    @Test public void codigoNovoSemListaApagaONenhumAnterior() {
        FakeMono clk = new FakeMono();
        CarSim f = car(clk);
        f.answers.put("0101", "41 01 00 07 65 04");
        f.answers.put("03", "NO DATA");
        Obd2VehicleProvider p = prov(f, clk);
        VehicleSnapshot s = null;
        for (int i = 0; i < 8; i++) s = p.snapshot(i * 1_000L);
        assertTrue(s.dtcCodes.isEmpty());
        f.answers.put("0101", "41 01 82 07 65 04");
        int i = 8;
        for (; i < 60 && !Integer.valueOf(2).equals(s.dtcCount); i++) s = p.snapshot(i * 1_000L);
        assertEquals(Integer.valueOf(2), s.dtcCount);
        assertNull(s.dtcCodes);
        f.answers.put("03", "43 02 01 33 03 00");
        for (int k = 0; k < 24; k++) s = p.snapshot((i + k) * 1_000L);
        assertEquals(Arrays.asList("P0133", "P0300"), s.dtcCodes);
    }

    /** O enlace cai: código antigo não continua na tela como atual. */
    @Test public void codigoVencidoSaiComOMonitor() {
        FakeMono clk = new FakeMono();
        CarSim f = car(clk);
        Obd2VehicleProvider p = prov(f, clk);
        VehicleSnapshot s = null;
        for (int i = 0; i < 8; i++) s = p.snapshot(i * 1_000L);
        assertEquals(2, s.dtcCodes.size());
        clk.advance(600_000);
        for (String k : new java.util.ArrayList<>(f.answers.keySet())) if (!k.startsWith("AT")) f.answers.put(k, "NO DATA");
        s = p.snapshot(700_000L);
        assertTrue(s.dtcCodes == null || s.dtcCodes.isEmpty());
    }

    @Test public void pidAindaNaoPedidoNaoContaEPedidoSemRespostaContinuaPartial() {
        FakeMono clk = new FakeMono();
        CarSim f = car(clk);
        Obd2VehicleProvider p = prov(f, clk);
        p.snapshot(0);                                       // 1a passada: parte dos PIDs ainda não foi pedida
        assertFalse(f.sent.contains("0152"));
        assertEquals("ok", p.lastInfo().status);
        assertTrue(p.lastInfo().pidsFailed.isEmpty());
        f.answers.put("010C", "NO DATA");                    // pedido e sem resposta: falha real
        p.snapshot(0);
        assertEquals("partial", p.lastInfo().status);
        assertTrue(p.lastInfo().pidsFailed.containsKey("010C"));
    }

    @Test public void timeoutIsoladoNaoAbortaAPassada() {
        FakeMono clk = new FakeMono();
        CarSim f = car(clk);
        f.timeoutCmds.add("0104");                          // campo 2026-12-01: um PID lento derrubava a coleta inteira
        Obd2VehicleProvider p = prov(f, clk);
        VehicleSnapshot s = p.snapshot(0);
        assertEquals(800f, s.rpm, 0.01f);
        assertEquals("partial", p.lastInfo().status);
        assertEquals("TIMEOUT", p.lastInfo().pidsFailed.get("0104"));
        for (int i = 0; i < 6; i++) s = p.snapshot(0);
        assertEquals(90f, s.coolantTempC, 0.01f);           // lento (0105) lido nas passadas seguintes: a coleta seguiu
    }

    @Test public void doisTimeoutsSeguidosEncerramAPassada() {
        FakeMono clk = new FakeMono();
        CarSim f = car(clk);
        f.timeoutCmds.add("010C");
        f.timeoutCmds.add("010D");
        Obd2VehicleProvider p = prov(f, clk);
        p.snapshot(0);
        assertFalse("a passada parou nos dois timeouts seguidos", f.sent.contains("010B"));
        assertEquals("no_response", p.lastInfo().status);
    }

    @Test public void liberadoNaoReconectaAteRetomar() throws Exception {
        FakeMono clk = new FakeMono();
        CarSim f = car(clk);
        Obd2VehicleProvider p = prov(f, clk);
        p.release();
        assertTrue(p.isReleased());
        assertNull(p.read(0));
        Thread.sleep(100);
        assertTrue("liberado não pode falar com o adaptador", f.sent.isEmpty());
        p.resume();
        p.read(1000);
        for (int i = 0; i < 50 && f.sent.isEmpty(); i++) Thread.sleep(20);
        assertFalse(f.sent.isEmpty());
        p.close();
    }

    @Test public void naoSuportadosSaemDaConsultaEVoltamNoReteste() {
        FakeMono clk = new FakeMono();
        CarSim f = car(clk);
        f.answers.put("0100", "41 00 9E 3E 80 01");         // declara 0B 0C 0D 0E 0F, 11, mas 0104 e 0110 mudos
        f.answers.remove("0104");
        Obd2VehicleProvider p = prov(f, clk);
        // 0104 (médio, a cada 3 passadas) precisa de 10 NO DATA seguidos com a ECU viva: ~35 passadas
        for (int i = 0; i < 60; i++) p.snapshot(i);
        assertTrue("0104 virou 'não suportado nesta sessão'", p.scheduler().unsupported(clk.nowMs()).contains(0x04));
        f.sent.clear();
        for (int i = 0; i < 6; i++) p.snapshot(i);
        assertFalse("0104 não é mais pedido", f.sent.contains("0104"));
        assertTrue(f.sent.contains("010C"));
        assertTrue(f.sent.contains("010D"));
        clk.advance(ObdScheduler.REPROBE_MS + 1_000);       // ~5 min: reteste; uma única falha silencia de novo
        f.sent.clear();
        for (int i = 0; i < 12 && !f.sent.contains("0104"); i++) p.snapshot(i);
        assertTrue("0104 retestado depois de ~5 min", f.sent.contains("0104"));
        assertTrue("uma falha no reteste silencia de novo", p.scheduler().unsupported(clk.nowMs()).contains(0x04));
        clk.advance(ObdScheduler.REPROBE_MS + 1_000);
        f.answers.put("0104", "41 04 33");                  // agora o carro responde
        for (int i = 0; i < 12 && !f.sent.contains("0104"); i++) p.snapshot(i);
        for (int i = 0; i < 4; i++) p.snapshot(i);
        assertFalse("respondeu no reteste: volta ao plano", p.scheduler().unsupported(clk.nowMs()).contains(0x04));
        assertEquals(20f, p.view(0).engineLoadPct, 0.5f);
    }

    @Test public void semSuporteDeclaradoNaoPedeOsExtrasSoDeclarados() {
        FakeMono clk = new FakeMono();
        CarSim f = car(clk);
        f.answers.remove("0100");                           // o carro não declara nada: suporte desconhecido
        Obd2VehicleProvider p = prov(f, clk);
        p.snapshot(0);
        p.snapshot(1000);
        for (String c : new String[]{"0152", "015C", "011F", "0133", "0131"}) assertFalse("só se declarado: " + c, f.sent.contains(c));
        assertTrue(f.sent.contains("010B"));                // rápido: sempre
        assertTrue(f.sent.contains("0105"));                // lento padrão: sempre
    }

    // ------------------------------------------------------------------ validade por sinal (honestidade)

    @Test public void sinalQuePararDeResponderVenceNoSeuNivelENaoVoltaComCarimboNovo() {
        FakeMono clk = new FakeMono();
        CarSim f = car(clk);
        Obd2VehicleProvider p = prov(f, clk);
        for (int i = 0; i < 4; i++) p.snapshot(i);
        VehicleSnapshot s = p.view(0);
        assertEquals(35f, s.mapKpa, 0f);
        long validAt = s.signals.get("map_kpa").lastValidAtElapsed;
        f.answers.remove("010B");
        f.answers.remove("0152");
        for (int i = 0; i < 4; i++) p.snapshot(i);          // outros PIDs seguem respondendo (renovam SÓ os seus carimbos)
        VehicleSnapshot a = p.view(0);
        assertEquals("o carimbo do MAP não muda", validAt, a.signals.get("map_kpa").lastValidAtElapsed);
        clk.advance(SignalBank.Level.FAST.limitMs);         // passou o limite rápido desde a última resposta do MAP
        for (int i = 0; i < 2; i++) p.snapshot(i);
        VehicleSnapshot b = p.view(0);
        assertNull("vencido não vai ao campo legado", b.mapKpa);
        assertTrue(b.stale.contains("map_kpa"));
        assertEquals(35f, b.heldView.mapKpa, 0f);
        assertEquals(SignalBank.State.STALE, b.signals.get("map_kpa").state);
        assertEquals(800f, b.rpm, 0.01f);                   // o rpm segue vivo
        clk.advance(SignalBank.Level.FAST.limitMs + SignalBank.STALE_HOLD_MS);
        VehicleSnapshot c = p.view(0);
        assertNull(c.mapKpa);
        assertFalse(c.stale.contains("map_kpa"));
        assertEquals(SignalBank.State.UNAVAILABLE, c.signals.get("map_kpa").state);
        assertNull(c.heldView == null ? null : c.heldView.mapKpa);
    }

    @Test public void semFonteNaoHaDadoFicticio() {
        FakeMono clk = new FakeMono();
        CarSim f = new CarSim(clk);                         // não responde nada além de AT
        Obd2VehicleProvider p = prov(f, clk);
        p.snapshot(0);
        VehicleSnapshot s = p.view(0);
        assertNull(s.rpm);
        assertNull(s.speedKmh);
        assertNull(s.coolantTempC);
        assertTrue(s.stale.isEmpty());
        for (VehicleSnapshot.Signal g : s.signals.values()) assertEquals(SignalBank.State.UNAVAILABLE, g.state);
    }

    @Test public void relogioDeParedeNaoMudaAValidade() {
        FakeMono clk = new FakeMono();
        CarSim f = car(clk);
        Obd2VehicleProvider p = prov(f, clk);
        p.snapshot(0);
        VehicleSnapshot a = p.view(5_000_000_000L);         // relógio de parede qualquer (ex.: ajuste de hora do GPS)
        VehicleSnapshot b = p.view(1L);                     // parede voltou no tempo
        assertEquals(800f, a.rpm, 0.01f);
        assertEquals(800f, b.rpm, 0.01f);
    }
}
