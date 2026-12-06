package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.vehicle.ElmSession;
import br.os308.shell.vehicle.McuStateSource;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdException;
import br.os308.shell.vehicle.ObdGuard;
import br.os308.shell.vehicle.ObdProtocol;
import br.os308.shell.vehicle.ObdProtocolMemory;

/**
 * Identificação de protocolo OBD SÓ depois do 1º DATA, memória por adaptador, protocolo fixo EXPERIMENTAL (padrão desligado) com
 * fallback, e o ciclo de conexão no Digital Twin (CarSim com modelo de ATDPN). O "6" abaixo é fixture de teste, nunca presumido
 * pelo código. Relógio falso; sem tempo real.
 */
public class ObdProtocolTest {
    private static final class Store implements KeyValueStore.Writable {
        final Map<String, Object> m = new HashMap<>();
        @Override public String getString(String k, String d) { return m.get(k) instanceof String ? (String) m.get(k) : d; }
        @Override public int getInt(String k, int d) { return m.get(k) instanceof Integer ? (Integer) m.get(k) : d; }
        @Override public boolean getBool(String k, boolean d) { return m.get(k) instanceof Boolean ? (Boolean) m.get(k) : d; }
        @Override public void putString(String k, String v) { m.put(k, v); }
        @Override public void putInt(String k, int v) { m.put(k, v); }
        @Override public void putBool(String k, boolean v) { m.put(k, v); }
    }

    private static final String MASK = "**:**:**:**:EE:FF";

    private static final class Rig {
        final FakeMono clk = new FakeMono();
        final CarSim car = CarSim.car308(clk);
        final Store store = new Store();
        final ObdProtocolMemory mem = new ObdProtocolMemory(store, store, MASK);
        Obd2VehicleProvider p;

        Rig() {
            car.dpnModel = true;
            p = provider();
        }

        Obd2VehicleProvider provider() {
            Obd2VehicleProvider n = new Obd2VehicleProvider(car, 100, 0, clk);
            n.attachProtocolMemory(mem);
            return n;
        }

        boolean ok() {
            String st = p.lastInfo().status;
            return st.equals("ok") || st.equals("partial");
        }
    }

    private static ElmSession.Reply reply(String raw) { return ElmSession.parseReply(raw, "ATDPN"); }

    // ---------------------------------------------------------------- leitura do ATDPN (pura)

    @Test public void atdpnAutomaticoComDigitoIdentificaEFixoTambem() {
        assertEquals("6", ObdProtocol.identify(reply("A6\r\r>")));
        assertEquals("6", ObdProtocol.identify(reply("6\r\r>")));
        assertEquals("manda o mesmo protocolo nos dois modos", ObdProtocol.identify(reply("A7\r>")), ObdProtocol.identify(reply("7\r>")));
        assertEquals("9", ObdProtocol.identify(reply("a9\r>")));
    }

    @Test public void atdpnAutoSemProtocoloELixoNaoContamComoIdentificado() {
        for (String raw : new String[] {"A0\r\r>", "0\r\r>", "\r>", "?\r>", "A\r>", "AB\r>", "AA\r>", "B\r>", "C\r>", "SEARCHING...\r>", "A66\r>", "NO DATA\r>", "ELM327 v1.5\r>"})
            assertNull(raw, ObdProtocol.identify(reply(raw)));
        assertNull(ObdProtocol.identify(null));
    }

    // ---------------------------------------------------------------- guarda de comandos

    @Test public void guardaSoAceitaATSP1a9ComAChaveExperimentalELimitaOResto() {
        for (String c : ObdGuard.FIXED_PROTO_LIST) {
            try {
                ObdGuard.check(c);
                fail(c + " não pode passar sem a chave experimental");
            } catch (ObdException.Blocked expected) { /* ok */ }
            assertEquals(c, ObdGuard.check(c, false, true));
        }
        assertEquals("ATSP0 segue sempre permitido (init e fallback)", "ATSP0", ObdGuard.check("ATSP0"));
        for (String c : new String[] {"ATSPA", "ATSPB", "ATSPC", "ATSPA6", "ATSP", "ATSP10", "ATSH6A8", "ATPC", "ATWS", "ATE1", "ATSP6\rATZ", "04"}) {
            try {
                ObdGuard.check(c, false, true);
                fail(c + " tem de continuar recusado mesmo com protocolo fixo liberado");
            } catch (ObdException.Blocked expected) { /* ok */ }
        }
    }

    // ---------------------------------------------------------------- identificação depois do 1º DATA

    @Test public void atdpnSoDepoisDoPrimeiroDataENuncaDepoisDoReinit() {
        Rig r = new Rig();
        r.p.snapshot(0);
        assertTrue(r.ok());
        List<String> s = r.car.sent;
        int first = s.indexOf("010C");
        int dpn = s.indexOf("ATDPN");
        assertTrue("o 1º DATA vem antes do ATDPN", first >= 0 && dpn > first);
        assertEquals("6", r.mem.proto());
        assertEquals(1, r.mem.count());
        assertEquals(1, r.car.count("ATDPN"));
        assertEquals("ATZ e ATSP0 uma vez só", 1, r.car.count("ATZ"));
        assertEquals(1, r.car.count("ATSP0"));
    }

    @Test public void adaptadorMudoNaoEnviaATDPNNemGravaNada() {
        Rig r = new Rig();
        r.car.allNoData = true;
        r.car.atzRestores = false;
        for (int i = 0; i < 3; i++) { r.clk.advance(1000); r.p.snapshot(0); }
        assertEquals(0, r.car.count("ATDPN"));
        assertNull(r.mem.proto());
        assertEquals(0, r.mem.count());
    }

    @Test public void a0AntesDoPrimeiroDataNaoIdentificaEDesistePoucasVezesPorConexao() {
        Rig r = new Rig();
        r.car.dpnModel = false;                  // ELM que sempre responde A0 ao ATDPN (protocolo ainda não determinado)
        for (int i = 0; i < 8; i++) { r.clk.advance(500); r.p.snapshot(0); }
        assertTrue(r.ok());
        assertNull("A0 nunca é gravado como protocolo", r.mem.proto());
        assertEquals(0, r.mem.count());
        assertEquals("até 3 tentativas por conexão e para", 3, r.car.count("ATDPN"));
    }

    @Test public void umaConfirmacaoPorConexaoNaoPorPassada() {
        Rig r = new Rig();
        for (int i = 0; i < 5; i++) { r.clk.advance(500); r.p.snapshot(0); }
        assertEquals("5 passadas no mesmo socket", 1, r.mem.count());
        assertEquals(1, r.car.count("ATDPN"));
        for (int k = 2; k <= 3; k++) {            // outra conexão (provedor/socket novo)
            r.p.close();
            r.p = r.provider();
            r.car.dataServed = false;
            r.clk.advance(60_000);
            r.p.snapshot(0);
            assertEquals(k, r.mem.count());
        }
        assertEquals("6", r.mem.proto());
    }

    @Test public void protocoloDiferenteRecomecaEmUm() {
        Rig r = new Rig();
        r.store.putString(r.mem.key(), "7:5");
        assertEquals(5, r.mem.count());
        r.p.snapshot(0);                          // o twin responde A6
        assertEquals("6", r.mem.proto());
        assertEquals(1, r.mem.count());
        assertFalse(r.mem.key().contains("AA:BB"));
        assertEquals("obd_proto_EEFF", r.mem.key());
    }

    // ---------------------------------------------------------------- protocolo fixo experimental

    @Test public void protocoloFixoVemDesligadoEMesmoComConfiancaIniciaComATSP0() {
        Rig r = new Rig();
        r.store.putString(r.mem.key(), "6:9");
        r.p.snapshot(0);
        assertFalse(r.p.fixedProtoActive());
        assertEquals(1, r.car.count("ATSP0"));
        assertEquals(0, r.car.count("ATSP6"));
    }

    @Test public void protocoloFixoSoDepoisDeTresConfirmacoes() {
        Rig r = new Rig();
        r.store.putBool(ObdProtocolMemory.KEY_FIXED_PROTO, true);
        r.store.putString(r.mem.key(), "6:2");
        r.p.snapshot(0);
        assertFalse("2 confirmações não bastam", r.p.fixedProtoActive());
        assertEquals(1, r.car.count("ATSP0"));
        assertEquals(0, r.car.count("ATSP6"));
        assertEquals("a conexão conta a 3ª", 3, r.mem.count());
        r.p.close();
        r.p = r.provider();
        r.clk.advance(60_000);
        r.p.snapshot(0);
        assertTrue("3 iguais: a próxima conexão inicia fixa", r.p.fixedProtoActive());
        assertEquals(1, r.car.count("ATSP6"));
        assertEquals("sem ATSP0 nesta conexão (só a anterior mandou um)", 1, r.car.count("ATSP0"));
        assertTrue(r.ok());
        assertEquals("fixo responde só o dígito e conta como o mesmo protocolo", "6", r.mem.proto());
        assertEquals(4, r.mem.count());
    }

    @Test public void protocoloFixoErradoCaiParaAutomaticoNaPrimeiraFalhaEZeraAConfianca() {
        Rig r = new Rig();
        r.store.putBool(ObdProtocolMemory.KEY_FIXED_PROTO, true);
        r.store.putString(r.mem.key(), "7:3");    // memória aponta para um protocolo que a ECU não fala
        r.p.snapshot(0);
        assertEquals(1, r.car.count("ATSP7"));
        assertEquals("UNABLE TO CONNECT: volta ao automático sem ATZ", 1, r.car.count("ATZ"));
        assertEquals("ATSP0 de fallback", 1, r.car.count("ATSP0"));
        assertFalse(r.p.fixedProtoActive());
        assertNull("confiança zerada", r.mem.proto());
        r.clk.advance(1000);
        r.p.snapshot(0);                          // passada seguinte já no automático
        assertTrue(r.ok());
        assertEquals("reaprende no automático", "6", r.mem.proto());
        assertEquals(1, r.mem.count());
        assertEquals(1, r.car.count("ATZ"));
    }

    @Test public void protocoloFixoSemNenhumDataCaiParaAutomaticoMasNoDataIsoladoNao() {
        Rig r = new Rig();
        r.store.putBool(ObdProtocolMemory.KEY_FIXED_PROTO, true);
        r.store.putString(r.mem.key(), "6:3");
        r.car.noDataRate = 0.56;                  // campo: ~metade das respostas é NO DATA legítimo
        for (int i = 0; i < 12; i++) { r.clk.advance(500); r.p.snapshot(0); }
        assertTrue(r.p.fixedProtoActive());
        assertEquals("6", r.mem.proto());
        assertTrue(r.mem.count() >= 3);
        assertEquals(1, r.car.count("ATZ"));
        assertEquals(0, r.car.count("ATSP0"));
        // outra conexão: ECU muda (NO DATA em tudo, protocolo fixo) antes de qualquer DATA => volta ao automático
        Rig q = new Rig();
        q.store.putBool(ObdProtocolMemory.KEY_FIXED_PROTO, true);
        q.store.putString(q.mem.key(), "6:3");
        q.car.allNoData = true;
        q.car.atzRestores = false;
        q.p.snapshot(0);
        assertFalse(q.p.fixedProtoActive());
        assertNull(q.mem.proto());
        assertEquals(1, q.car.count("ATSP0"));
    }

    @Test public void reinitEmModoFixoVoltaAoAutomaticoEZeraAConfianca() {
        Rig r = new Rig();
        r.store.putBool(ObdProtocolMemory.KEY_FIXED_PROTO, true);
        r.store.putString(r.mem.key(), "6:3");
        r.p.snapshot(0);
        assertTrue(r.p.fixedProtoActive());
        assertTrue(r.ok());
        r.car.allNoData = true;                    // ELM mudo depois de ter dado dados; só o ATZ recupera
        for (int i = 0; i < Obd2VehicleProvider.NO_DATA_PASSES_BEFORE_REINIT + 1; i++) { r.clk.advance(2000); r.p.snapshot(0); }
        assertEquals(1, r.p.reinitCount());
        assertFalse(r.p.fixedProtoActive());
        assertNull("falha real zera a confiança", r.mem.proto());
        assertEquals("o reinit usa o ATSP0 da sequência", 1, r.car.count("ATSP0"));
        assertEquals(2, r.car.count("ATZ"));
    }

    // ---------------------------------------------------------------- Digital Twin: enlace saudável, clones, eco, atraso

    @Test public void enlaceSaudavelComMetadeDeNoDataNaoReenviaATZNemATSP0() {
        Rig r = new Rig();
        r.car.noDataRate = 0.56;
        for (int i = 0; i < 60; i++) { r.clk.advance(500); r.p.snapshot(0); }
        assertEquals("ATZ uma vez", 1, r.car.count("ATZ"));
        assertEquals("ATSP0 uma vez", 1, r.car.count("ATSP0"));
        assertEquals(0, r.p.reinitCount());
        assertEquals(1, r.car.count("ATDPN"));
    }

    @Test public void cloneLentoComBuscaDeProtocoloIdentificaDepoisDoPrimeiroDataSemReinit() {
        Rig r = new Rig();
        r.car.latencyMs = 700;                     // clone lento (campo: DATA em 400-700 ms)
        r.car.firstDataSearchMs = 6000;            // SEARCHING... no 1º DATA
        r.p.snapshot(0);
        r.clk.advance(1000);
        r.p.snapshot(0);
        assertTrue(r.p.lastInfo().status + " / " + r.p.lastInfo().detail, r.ok());
        assertEquals(0, r.p.reinitCount());
        assertEquals("6", r.mem.proto());
        assertTrue(r.car.sent.indexOf("ATDPN") > r.car.sent.indexOf("0100"));
    }

    @Test public void ecoLigadoNaoQuebraAIdentificacaoNemOsDados() {
        Rig r = new Rig();
        r.car.echo = true;                         // clone que ignora o ATE0
        r.p.snapshot(0);
        assertTrue(r.p.lastInfo().status + " / " + r.p.lastInfo().detail, r.ok());
        assertEquals("6", r.mem.proto());
        assertEquals(1, r.car.count("ATZ"));
    }

    @Test public void respostaAtrasadaAposTimeoutEDrenadaAntesDoProximoComandoSemNovoATZ() {
        Rig r = new Rig();
        r.p.snapshot(0);
        assertTrue(r.ok());
        int atz = r.car.count("ATZ");
        r.car.timeoutCmds.add("010D");             // o ELM demora: resposta e '>' chegam depois do prazo
        r.clk.advance(1000);
        r.p.snapshot(0);
        r.car.timeoutCmds.clear();
        for (int i = 0; i < 4; i++) { r.clk.advance(1000); r.p.snapshot(0); }
        assertTrue(r.p.lastInfo().status, r.ok());
        assertEquals("a ressincronização só lê: nenhum ATZ novo", atz, r.car.count("ATZ"));
        assertEquals(1, r.car.count("ATSP0"));
    }

    // ---------------------------------------------------------------- ciclo de ligar / acordar (twin)

    private static final class Mcu implements McuStateSource {
        Integer state = 1;
        long uptime = 3_600_000L;
        @Override public Integer mcuState() { return state; }
        @Override public long uptimeMs() { return uptime; }
    }

    /** Roda o laço como o pollLoop (passada + espera nextWaitMs) até o 1º DATA; devolve ms gastos (ou -1 se passou do limite). */
    private static long msToFirstData(Rig r, long limitMs) {
        long t0 = r.clk.nowMs();
        while (r.clk.nowMs() - t0 <= limitMs) {
            r.p.snapshot(0);
            if (r.ok()) return r.clk.nowMs() - t0;
            r.clk.advance(Math.max(r.p.nextWaitMs(r.p.lastInfo().status), 50));
        }
        return -1;
    }

    @Test public void ligarOCarroComAppJaRodandoConectaDentroDoLimiteSemEsperasEmpilhadas() {
        Rig r = new Rig();
        Mcu mcu = new Mcu();
        r.p.setMcuStateSource(mcu);
        mcu.state = 0;                              // central em espera
        r.p.snapshot(0);
        assertEquals("standby", r.p.lastInfo().status);
        r.clk.advance(30_000);
        mcu.state = 1;                              // ACC ligado: a central acordou
        r.car.firstDataSearchMs = 6000;
        long ms = msToFirstData(r, 60_000);
        // orçamento: graça da GOC 20 s + init de 8 comandos (~3,4 s) + busca SEARCHING (6 s) + 1ª passada (~3 s); nada de recuo/quarentena
        assertTrue("1º DATA em até 36 s do ACC (sem esperas empilhadas); foi " + ms + " ms", ms >= 0 && ms <= 36_000);
        assertTrue("não conecta antes da graça de 20 s", ms >= 20_000 - 1000);
        assertEquals("um único init", 1, r.car.count("ATZ"));
    }

    @Test public void appIniciadoComACCJaLigadoConectaNaHora() {
        Rig r = new Rig();
        Mcu mcu = new Mcu();
        r.p.setMcuStateSource(mcu);
        long ms = msToFirstData(r, 30_000);
        assertTrue("uptime alto e mcu_state=1: sem graça; foi " + ms + " ms", ms >= 0 && ms <= 10_000);
    }

    @Test public void apareceDepoisDeSuspensaoLongaReconectaComProtocoloFixoSeConfiavel() {
        Rig r = new Rig();
        r.store.putBool(ObdProtocolMemory.KEY_FIXED_PROTO, true);
        r.store.putString(r.mem.key(), "6:5");
        Mcu mcu = new Mcu();
        r.p.setMcuStateSource(mcu);
        assertTrue(msToFirstData(r, 30_000) >= 0);
        assertTrue(r.p.fixedProtoActive());
        mcu.state = 0;                              // suspensão
        r.p.snapshot(0);
        assertEquals("standby", r.p.lastInfo().status);
        r.clk.advance(3_600_000L);                  // uma hora dormindo
        mcu.state = 1;
        r.car.dataServed = false;
        long ms = msToFirstData(r, 60_000);
        assertTrue("acordar: 1º DATA em até 30 s (graça 20 s + init + 1ª passada); foi " + ms, ms >= 0 && ms <= 30_000);
        assertTrue(r.p.fixedProtoActive());
        assertEquals("mesmo protocolo, sem novo ATZ de busca: um ATZ por conexão", 2, r.car.count("ATZ"));
        assertEquals(2, r.car.count("ATSP6"));
        assertEquals(0, r.car.count("ATSP0"));
    }
}
