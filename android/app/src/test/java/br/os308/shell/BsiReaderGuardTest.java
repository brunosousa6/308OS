package br.os308.shell;

import static org.junit.Assert.*;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.junit.Test;

import br.os308.shell.core.Prefs;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BsiGuard;
import br.os308.shell.vehicle.BsiReader;
import br.os308.shell.vehicle.ObdException;
import br.os308.shell.vehicle.ObdGuard;

/**
 * C38 (ADR-026, D5 = só código): guarda de lista fechada, só parado, sem cabo = nada enviado, chave desligada = nada,
 * decodificação pela tabela. As respostas abaixo são SINTÉTICAS (montadas pela descrição pública), não captura do carro.
 */
public class BsiReaderGuardTest {
    private static final String TABLE_REQ = "35C000000111";
    private static final String TABLE_REQ_2 = "35C000000211";
    private static final String LAST_BLOCK = "75C0FF";

    /** Enlace falso: grava o que a guarda deixou sair e devolve respostas sintéticas. */
    private static final class FakeLink implements BsiReader.Link {
        boolean cable = true, restoreOk = true, throwOnExchange;
        final List<String> sent = new ArrayList<>();
        int restores, cableChecks;
        String ident = "6180" + "01020304", c9, c0;
        /** Resposta de cada bloco: blocks[0] = n 01. Sem entrada = sem resposta. */
        String[] blocks = {};
        Runnable onExchange;

        @Override public boolean cablePresent() { cableChecks++; return cable; }
        @Override public String exchange(String r) {
            sent.add(r);
            if (onExchange != null) onExchange.run();
            if (throwOnExchange) throw new IllegalStateException("enlace");
            if (BsiGuard.IDENT.equals(r)) return ident;
            if (BsiGuard.MEASURES.equals(r)) return c9;
            if (BsiGuard.ELECTRIC.equals(r)) return c0;
            if (!r.startsWith("35")) return null;
            int n = Integer.parseInt(r.substring(8, 10), 16);
            return n <= blocks.length ? blocks[n - 1] : null;
        }
        @Override public boolean restoreEngine() { restores++; return restoreOk; }
    }

    // ---- bloco sintético: tabela com C9 {27,30,43,44,46,48,65} e C0 {21}
    private static final byte[] TABLE = {0, 21, (byte) 0xFF, 9, 27, 30, 43, 44, 46, 48, 65, (byte) 0xFF};

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format(Locale.ROOT, "%02X", x & 0xFF));
        return s.toString();
    }

    private static String block(byte... data) { return "75C0" + hex(data); }

    /** A tabela sintética cortada nas posições dadas, um bloco por pedaço, mais o bloco final. */
    private static String[] split(byte[] table, int... cuts) {
        String[] o = new String[cuts.length + 2];
        int from = 0;
        for (int i = 0; i <= cuts.length; i++) {
            int to = i < cuts.length ? cuts[i] : table.length;
            o[i] = block(Arrays.copyOfRange(table, from, to));
            from = to;
        }
        o[cuts.length + 1] = LAST_BLOCK;
        return o;
    }

    private static String c9(int measured, int average, int shown) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(80);                                          // 27 óleo, 8 bits
        o.write(measured >> 8); o.write(measured);            // 30
        o.write(average >> 8); o.write(average);              // 43
        o.write(shown >> 8); o.write(shown);                  // 44
        o.write(1500 >> 8); o.write(1500);                    // 46
        o.write(0); o.write(180);                             // 48
        o.write(200 >> 8); o.write(200);                      // 65
        return "61C9" + hex(o.toByteArray());
    }

    private static FakeLink good() {
        FakeLink l = new FakeLink();
        l.blocks = split(TABLE);
        l.c9 = c9(3120, 3000, 3050);
        l.c0 = "61C0" + "7B";   // 12,3 V
        return l;
    }

    private static BsiReader reader(FakeLink l) { return new BsiReader(l, 60); }
    private static final java.util.function.BooleanSupplier PARKED = () -> true, MOVING = () -> false;

    // ================= guarda =================

    @Test public void listaFechadaAceitaSoOsQuatroPedidos() {
        assertEquals("2180", BsiGuard.check("21 80"));
        assertEquals("21C9", BsiGuard.check("21 c9"));
        assertEquals("21C0", BsiGuard.check("21C0"));
        assertEquals(TABLE_REQ, BsiGuard.check("35 C0 00 00 01 11"));
        assertEquals(TABLE_REQ, BsiGuard.tableRequest(1));
        assertEquals(TABLE_REQ_2, BsiGuard.tableRequest(2));
    }

    @Test public void todosOsServicosDeEscritaEAcionamentoSaoRecusados() {
        String[] args = {"", "00", "80", "C0", "C9", "FF", "01", "0000", "C0000040"};
        int accepted = 0;
        for (int sid = 0; sid < 256; sid++) {
            for (String a : args) {
                String cmd = String.format(Locale.ROOT, "%02X%s", sid, a);
                try {
                    String ok = BsiGuard.check(cmd);
                    accepted++;
                    assertTrue("passou algo fora da lista: " + cmd, Arrays.asList("2180", "21C9", "21C0").contains(ok));
                } catch (ObdException.Blocked expected) { /* recusado */ }
            }
        }
        assertEquals("só 21 80, 21 C9 e 21 C0", 3, accepted);
        for (int sid : BsiGuard.FORBIDDEN_SERVICES) {
            for (String a : args) {
                try { BsiGuard.check(String.format(Locale.ROOT, "%02X%s", sid, a)); fail("serviço proibido passou: " + sid); }
                catch (ObdException.Blocked expected) { /* ok */ }
            }
        }
    }

    @Test public void formasDeTabelaForaDaListaSaoRecusadas() {
        String[] bad = {"35C0000011", "35C00000001 1".replace(" ", ""), "35C000000011", "35C000002111", "35C000004011", "35C000008011", "35C000000112", "35C100000111",
                "35C001000111", "35C000000111FF", "34C000000111", "36C000000111", "35B000000111", "35D000000111", "37", "3500000000", "35C00000ZZ11", "35C00000 0111\r2E0001"};
        for (String b : bad) {
            try { BsiGuard.check(b); fail("passou: " + b); } catch (ObdException.Blocked expected) { /* ok */ }
        }
        for (int n : new int[] {0, 0x21, 0x40, 0x80, 0xFF, -1}) {
            try { BsiGuard.tableRequest(n); fail("n fora da faixa passou: " + n); } catch (ObdException.Blocked expected) { /* ok */ }
        }
        assertEquals("35C000002011", BsiGuard.tableRequest(0x20));
    }

    @Test public void comandosEncadeadosEControleSaoRecusados() {
        for (String c : new String[] {null, "", "  ", "2180\r2E0001", "2180\n", "21 80\u0000", "2180;3B", "ATZ", "ATSH752", "0100", "03", "04"}) {
            try { BsiGuard.check(c); fail("passou: " + c); } catch (ObdException.Blocked expected) { /* ok */ }
        }
    }

    @Test public void guardaDoMotorContinuaRecusandoOsPedidosDaBsi() {
        for (String r : new String[] {"2180", "21C9", "21C0", TABLE_REQ}) {
            try { ObdGuard.check(r, true, true, true); fail("a guarda do motor aceitou " + r); } catch (ObdException.Blocked expected) { /* ok */ }
        }
    }

    // ================= leitor: chave, cabo, parado =================

    @Test public void chaveDesligadaNaoEnviaNada() {
        FakeLink l = good();
        BsiReader r = reader(l);
        assertEquals(BsiReader.State.OFF, r.attempt(BsiReader.Trigger.POWER_ON, false, PARKED));
        assertEquals(BsiReader.State.OFF, r.attempt(BsiReader.Trigger.SCREEN_OPEN, false, PARKED));
        assertTrue(l.sent.isEmpty());
        assertEquals(0, l.restores);
        assertEquals(0, l.cableChecks);
        assertFalse(Prefs.bsiEnabled(new Onda4aTestStore()));
    }

    @Test public void chaveGravadaComNomeDocumentado() {
        Onda4aTestStore s = new Onda4aTestStore();
        Prefs.setBsiEnabled(s, true);
        assertTrue(s.getBool("bsi_enabled", false));
        assertTrue(Prefs.bsiEnabled(s));
        assertFalse(Prefs.radarEnabled(s));
        assertFalse(Prefs.tankEnabled(s));
    }

    @Test public void semCaboMostraAguardaCaboENaoEnvia() {
        BsiReader r = new BsiReader(BsiReader.NO_CABLE, 60);
        assertEquals(BsiReader.State.AWAITING_CABLE, r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED));
        assertEquals("aguarda cabo PSA DIAG", r.statusText());
        assertEquals(0, r.sentCount());
        FakeLink l = good();
        l.cable = false;
        BsiReader r2 = reader(l);
        assertEquals(BsiReader.State.AWAITING_CABLE, r2.attempt(BsiReader.Trigger.SCREEN_OPEN, true, PARKED));
        assertTrue(l.sent.isEmpty());
        assertEquals("sem cabo não há nem restauração do ELM", 0, l.restores);
        assertNull(r2.reading());
    }

    @Test public void andandoOuVelocidadeDesconhecidaRecusaSemEnviar() {
        FakeLink l = good();
        BsiReader r = reader(l);
        assertEquals(BsiReader.State.WAITING_PARKED, r.attempt(BsiReader.Trigger.POWER_ON, true, MOVING));
        assertEquals(BsiReader.State.WAITING_PARKED, r.attempt(BsiReader.Trigger.SCREEN_OPEN, true, null));
        assertTrue(l.sent.isEmpty());
        assertEquals(2, r.notParkedCount());
        // a cota não foi gasta: parado depois, lê
        assertEquals(BsiReader.State.DONE, r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED));
        assertFalse(l.sent.isEmpty());
    }

    @Test public void parkedSoComVelocidadeRealAoVivoENula() {
        assertTrue(BsiReader.isParked(true, false, 0.0));
        assertTrue(BsiReader.isParked(true, false, 1.0));
        assertFalse(BsiReader.isParked(true, false, 1.1));
        assertFalse(BsiReader.isParked(true, false, 60.0));
        assertFalse("desconhecida", BsiReader.isParked(true, false, null));
        assertFalse("não ao vivo", BsiReader.isParked(false, false, 0.0));
        assertFalse("simulada nunca vale", BsiReader.isParked(true, true, 0.0));
        assertFalse(BsiReader.isParked(true, false, Double.NaN));
    }

    @Test public void andouNoMeioAbortaMasDevolveOElmAoMotor() {
        FakeLink l = good();
        final boolean[] parked = {true};
        l.onExchange = () -> parked[0] = false;   // depois do primeiro pedido o carro "anda"
        BsiReader r = reader(l);
        assertEquals(BsiReader.State.FAILED, r.attempt(BsiReader.Trigger.POWER_ON, true, () -> parked[0]));
        assertEquals(Arrays.asList("2180"), l.sent);
        assertEquals(1, r.abortedMovingCount());
        assertEquals(1, l.restores);
    }

    // ================= leitor: guarda dentro da sessão =================

    @Test public void pedidoForaDaListaERecusadoEContadoSemChegarAoEnlace() {
        FakeLink l = good();
        BsiReader r = reader(l);
        l.onExchange = () -> {   // durante a sessão alguém tenta escrever/acionar: nada passa
            for (int sid : new int[] {0x10, 0x14, 0x27, 0x2E, 0x30, 0x31, 0x32, 0x34, 0x3B, 0x2F, 0x04, 0x11, 0x3E}) {
                assertNull(r.send(String.format(Locale.ROOT, "%02X0001", sid)));
            }
        };
        r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED);
        assertEquals(13 * 5, r.refusedCount());
        for (String s : l.sent) assertTrue("saiu fora da lista: " + s, Arrays.asList("2180", TABLE_REQ, TABLE_REQ_2, "21C9", "21C0").contains(s));
    }

    @Test public void foraDeSessaoNadaSai() {
        FakeLink l = good();
        BsiReader r = reader(l);
        assertNull(r.send("2180"));
        assertNull(r.send("2E0001"));
        assertEquals(2, r.refusedCount());
        assertTrue(l.sent.isEmpty());
    }

    @Test public void sequenciaExataEDevolveOElmUmaVez() {
        FakeLink l = good();
        BsiReader r = reader(l);
        assertEquals(BsiReader.State.DONE, r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED));
        assertEquals(Arrays.asList("2180", TABLE_REQ, TABLE_REQ_2, "21C9", "21C0"), l.sent);
        assertEquals(1, l.restores);
        assertEquals(5, r.sentCount());
        assertEquals(0, r.refusedCount());
    }

    @Test public void umaLeituraAoLigarEUmaAoAbrirATela() {
        FakeLink l = good();
        BsiReader r = reader(l);
        r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED);
        r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED);
        assertEquals(5, l.sent.size());
        r.attempt(BsiReader.Trigger.SCREEN_OPEN, true, PARKED);
        r.attempt(BsiReader.Trigger.SCREEN_OPEN, true, PARKED);
        assertEquals(10, l.sent.size());
        assertFalse(r.canAttempt(BsiReader.Trigger.POWER_ON));
        assertFalse(r.canAttempt(BsiReader.Trigger.SCREEN_OPEN));
        r.newTrip();
        assertTrue(r.canAttempt(BsiReader.Trigger.POWER_ON));
        r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED);
        assertEquals(15, l.sent.size());
        assertEquals(3, l.restores);
    }

    @Test public void obdQueNaoVoltaTravaOLeitor() {
        FakeLink l = good();
        l.restoreOk = false;
        BsiReader r = reader(l);
        assertEquals(BsiReader.State.ENGINE_NOT_RESTORED, r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED));
        int n = l.sent.size();
        r.newTrip();
        assertEquals(BsiReader.State.ENGINE_NOT_RESTORED, r.attempt(BsiReader.Trigger.SCREEN_OPEN, true, PARKED));
        assertEquals("travado: nenhum pedido novo", n, l.sent.size());
        assertFalse(r.canAttempt(BsiReader.Trigger.SCREEN_OPEN));
    }

    @Test public void falhaDoEnlaceViraSemLeituraEAindaDevolveOElm() {
        FakeLink l = good();
        l.throwOnExchange = true;
        BsiReader r = reader(l);
        assertEquals(BsiReader.State.FAILED, r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED));
        assertNull(r.takeFreshReading());
        assertEquals(1, l.restores);
    }

    // ================= decodificação (conforme BsiMeasuresTest) =================

    @Test public void leituraCompletaPelaTabelaDaBsi() {
        FakeLink l = good();
        BsiReader r = reader(l);
        r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED);
        BsiReader.Reading x = r.reading();
        assertNotNull(x);
        assertEquals(30.5, x.fuelLiters, 0.001);
        assertEquals(80, (int) x.oilLevelRaw);
        assertEquals(12.3, x.batteryVolts, 0.001);
        assertEquals(1500, (int) x.serviceKmRaw);
        assertEquals(200, (int) x.serviceDaysRaw);
        assertSame(x, r.takeFreshReading());
        assertNull("entrega uma vez só", r.takeFreshReading());
    }

    @Test public void semTabelaOuTabelaCortadaNaoHaLeitura() {
        FakeLink l = good();
        l.blocks = new String[0];
        BsiReader r = reader(l);
        assertEquals(BsiReader.State.FAILED, r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED));
        assertNull(r.takeFreshReading());
        FakeLink l2 = good();
        l2.blocks = split(new byte[] {9, 27, 30});   // registro sem FF final
        BsiReader r2 = reader(l2);
        r2.attempt(BsiReader.Trigger.POWER_ON, true, PARKED);
        assertNull(r2.reading().fuelLiters);
        assertNull(r2.reading().oilLevelRaw);
    }

    @Test public void tamanhoDiferenteOuValoresQueBrigamNaoViramNivel() {
        FakeLink l = good();
        l.c9 = c9(3120, 3000, 3050) + "00";   // sobra byte
        BsiReader r = reader(l);
        r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED);
        assertNull(r.reading().fuelLiters);
        assertNull(r.reading().oilLevelRaw);
        assertEquals(12.3, r.reading().batteryVolts, 0.001);   // o C0 é independente

        FakeLink l2 = good();
        l2.c9 = c9(100, 3000, 5000);   // medido e exibido brigam
        BsiReader r2 = reader(l2);
        r2.attempt(BsiReader.Trigger.POWER_ON, true, PARKED);
        assertNull(r2.reading().fuelLiters);

        FakeLink l3 = good();
        l3.c9 = c9(7000, 7000, 7000);   // acima do tanque (60 L)
        BsiReader r3 = reader(l3);
        r3.attempt(BsiReader.Trigger.POWER_ON, true, PARKED);
        assertNull(r3.reading().fuelLiters);
    }

    // ================= tabela em blocos =================

    @Test public void registroPartidoEntreBlocosDaOMesmoResultado() {
        FakeLink l = good();
        l.blocks = split(TABLE, 1, 6);   // corta os registros do C0 e do C9 no meio
        BsiReader r = reader(l);
        assertEquals(BsiReader.State.DONE, r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED));
        assertEquals(Arrays.asList("2180", TABLE_REQ, TABLE_REQ_2, "35C000000311", "35C000000411", "21C9", "21C0"), l.sent);
        BsiReader.Reading x = r.reading();
        assertEquals(30.5, x.fuelLiters, 0.001);
        assertEquals(80, (int) x.oilLevelRaw);
        assertEquals(12.3, x.batteryVolts, 0.001);
        assertEquals(1500, (int) x.serviceKmRaw);
        assertEquals(200, (int) x.serviceDaysRaw);
    }

    @Test public void fimPeloByte3ParaDePedir() {
        FakeLink l = good();
        l.blocks = new String[] {block(TABLE), "75C0FF0000", block(TABLE)};
        BsiReader r = reader(l);
        assertEquals(BsiReader.State.DONE, r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED));
        assertEquals(Arrays.asList("2180", TABLE_REQ, TABLE_REQ_2, "21C9", "21C0"), l.sent);
    }

    /** Falha na tabela: sem leitura, nada de 21 C9 / 21 C0, ELM devolvido. */
    private static void semTabela(String caso, int pedidos, String... blocks) {
        FakeLink l = good();
        l.blocks = blocks;
        BsiReader r = reader(l);
        assertEquals(caso, BsiReader.State.FAILED, r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED));
        assertNull(caso, r.reading());
        assertEquals(caso, 1 + pedidos, l.sent.size());
        assertFalse(caso, l.sent.contains("21C9") || l.sent.contains("21C0"));
        assertEquals(caso, 1, l.restores);
    }

    @Test public void tetoSemBlocoFinalNaoViraTabela() {
        String[] endless = new String[0x40];
        Arrays.fill(endless, block(TABLE));
        semTabela("teto", 0x20, endless);
    }

    @Test public void blocoRuimNoMeioNaoViraTabelaParcial() {
        for (String bad : new String[] {"7F3531", "7F3578", null, "", "NO DATA", "75", "75C0", "75C0Z0"}) {
            semTabela("bloco=" + bad, 2, block(TABLE), bad, LAST_BLOCK);
        }
        semTabela("fim já no primeiro bloco", 1, LAST_BLOCK);
    }

    @Test public void andouEntreBlocosAbortaSemPedirMais() {
        FakeLink l = good();
        l.blocks = split(TABLE, 1, 6);
        final boolean[] parked = {true};
        l.onExchange = () -> parked[0] = !l.sent.contains(TABLE_REQ_2);   // "anda" durante o bloco 2
        BsiReader r = reader(l);
        assertEquals(BsiReader.State.FAILED, r.attempt(BsiReader.Trigger.POWER_ON, true, () -> parked[0]));
        assertEquals(Arrays.asList("2180", TABLE_REQ, TABLE_REQ_2), l.sent);
        assertEquals(1, r.abortedMovingCount());
        assertEquals(1, l.restores);
    }

    @Test public void separadorNoComecoDeUmBlocoNaoInventaValor() {
        FakeLink l = good();
        l.blocks = split(TABLE, 11);   // o FF que fecha o C9 cai no byte 3 do bloco 2: tratado como fim
        BsiReader r = reader(l);
        r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED);
        assertNull(r.reading().fuelLiters);
        assertNull(r.reading().oilLevelRaw);
    }

    @Test public void bateriaSoQuandoOC0TemSoOIndice21() {
        FakeLink l = good();
        l.blocks = split(new byte[] {0, 21, 22, (byte) 0xFF, 9, 27, 30, 43, 44, 46, 48, 65, (byte) 0xFF});   // C0 com índice sem largura verificada
        BsiReader r = reader(l);
        r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED);
        assertNull(r.reading().batteryVolts);
        assertEquals(30.5, r.reading().fuelLiters, 0.001);
        FakeLink l2 = good();
        l2.c0 = "61C0" + "FF";   // 25,5 V: fora da faixa
        BsiReader r2 = reader(l2);
        r2.attempt(BsiReader.Trigger.POWER_ON, true, PARKED);
        assertNull(r2.reading().batteryVolts);
    }

    @Test public void respostaNegativaOuLixoNaoViraLeitura() {
        for (String bad : new String[] {"7F2112", "NO DATA", "6180", "", "61C8" + "00", "61C9ZZ"}) {
            FakeLink l = good();
            l.ident = bad;
            BsiReader r = reader(l);
            assertEquals("ident=" + bad, BsiReader.State.FAILED, r.attempt(BsiReader.Trigger.POWER_ON, true, PARKED));
            assertEquals("só o primeiro pedido saiu", 1, l.sent.size());
            assertEquals(1, l.restores);
        }
    }

    @Test public void nivelDaBsiAlimentaOTanqueSoDentroDaFaixa() {
        BoardFeed.TankFeed t = new BoardFeed.TankFeed(60);
        assertNull(t.level());
        assertFalse(t.onBsiLiters(80));
        assertNull(t.level());
        assertTrue(t.onBsiLiters(30.5));
        assertTrue(t.level().measured);
        assertEquals(30.5, t.level().liters, 0.001);
    }
}
