package br.os308.shell.kit;

import static org.junit.Assert.*;

import org.junit.Test;

/** Contrato v4 e armazenamento. Tudo aqui é SIMULADO; {@code sim} só não aparece onde o teste é justamente o caminho real. */
public class KitStoreTest {
    static String can(long boot, long seq, String s) {
        return "{\"v\":4,\"no\":\"can\",\"id\":\"a1b2c3\",\"fw\":\"REV04\",\"boot\":" + boot + ",\"seq\":" + seq + ",\"s\":{" + s + "}}";
    }

    static KitStore store() { KitStore k = new KitStore(false); k.allow("can", "a1b2c3"); return k; }

    @Test public void valorChegaEVence() {
        KitStore k = store();
        assertEquals(KitStore.Result.ACCEPTED, k.accept(can(1, 1, "\"kmh\":42.5,\"oleo_c\":90"), "10.0.0.7", 1000));
        assertEquals(42.5, k.read(KitSignal.KMH, 1900).value, 1e-9);
        assertNull("rápido vence em 1 s", k.read(KitSignal.KMH, 2100).value);
        assertEquals("a idade continua visível", 1100, k.read(KitSignal.KMH, 2100).ageMs);
        assertEquals(90, k.read(KitSignal.OLEO, 2900).value, 0);
        assertNull(k.read(KitSignal.OLEO, 3100).value);
        assertEquals("nunca chegou", -1, k.read(KitSignal.TANQUE_L, 1000).ageMs);
    }

    @Test public void nullDoModuloApagaOValorENaoViraZero() {
        KitStore k = store();
        k.accept(can(1, 1, "\"tanque_pct\":40"), "", 1000);
        k.accept(can(1, 2, "\"tanque_pct\":null"), "", 1100);
        assertNull(k.read(KitSignal.TANQUE_PCT, 1200).value);
        assertNull(k.read(KitSignal.TANQUE_PCT, 1200).on());
    }

    @Test public void foraDaFaixaViraSemDadoEConta() {
        KitStore k = store();
        k.accept(can(1, 1, "\"kmh\":999,\"porta_de\":3,\"inventado\":1"), "", 1000);
        assertNull(k.read(KitSignal.KMH, 1000).value);
        assertNull(k.read(KitSignal.PORTA_DE, 1000).value);
        assertEquals(2, k.node("can").outOfRange);
        assertEquals(1, k.node("can").unknownKeys);
    }

    @Test public void repetidoAtrasadoEPerdido() {
        KitStore k = store();
        k.accept(can(1, 5, "\"kmh\":10"), "", 1000);
        assertEquals(KitStore.Result.OUT_OF_ORDER, k.accept(can(1, 5, "\"kmh\":99"), "", 1010));
        assertEquals(KitStore.Result.OUT_OF_ORDER, k.accept(can(1, 4, "\"kmh\":99"), "", 1020));
        assertEquals(10, k.read(KitSignal.KMH, 1030).value, 0);
        k.accept(can(1, 9, "\"kmh\":11"), "", 1040);
        assertEquals(3, k.node("can").lost);
    }

    @Test public void moduloQueReligouLimpaTudoDele() {
        KitStore k = store();
        k.accept(can(1, 500, "\"kmh\":80,\"agua_c\":90"), "", 1000);
        assertEquals("seq volta a 0 com boot novo", KitStore.Result.ACCEPTED, k.accept(can(2, 0, "\"kmh\":0"), "", 1100));
        assertNull(k.read(KitSignal.AGUA, 1100).value);
        assertEquals(1, k.node("can").restarts);
        assertEquals(2, k.node("can").packets);
    }

    @Test public void trocaSoEhOferecidaComOAutorizadoCalado() {
        KitStore k = store();
        k.accept(can(1, 1, "\"kmh\":10"), "", 1000);
        String outro = can(7, 1, "\"kmh\":99").replace("a1b2c3", "d4e5f6");
        assertEquals(KitStore.Result.NOT_ALLOWED, k.accept(outro, "", 1100));
        assertNull("autorizado no ar", k.offers().get("can"));
        long calado = 1000 + KitStore.OFFLINE_MS + 1;
        assertEquals("oferecer não é aceitar", KitStore.Result.NOT_ALLOWED, k.accept(outro, "", calado));
        assertEquals("d4e5f6", k.offers().get("can"));
        assertEquals("a1b2c3", k.allowedId("can"));
        k.accept(can(1, 2, "\"kmh\":11"), "", calado + 10);
        assertNull("o autorizado voltou", k.offers().get("can"));
    }

    @Test public void soEntraQuemFoiAutorizado() {
        KitStore k = new KitStore(false);
        assertEquals(KitStore.Result.NOT_ALLOWED, k.accept(can(1, 1, "\"kmh\":10"), "", 0));
        assertEquals("oferecido na tela", "a1b2c3", k.offers().get("can"));
        assertNull(k.read(KitSignal.KMH, 0).value);
        k.allow("can", "ffff00");
        assertEquals("outro aparelho na mesma rede", KitStore.Result.NOT_ALLOWED, k.accept(can(1, 2, "\"kmh\":10"), "", 0));
        k.allow("can", "a1b2c3");
        assertEquals(KitStore.Result.ACCEPTED, k.accept(can(1, 3, "\"kmh\":10"), "", 0));
        k.allow("can", null);
        assertNull("desautorizar apaga", k.read(KitSignal.KMH, 0).value);
    }

    @Test public void simuladoNaoEntraNoCarro() {
        String sim = can(1, 1, "\"kmh\":10").replace("{\"v\":4", "{\"v\":4,\"sim\":true");
        assertEquals(KitStore.Result.SIM_REFUSED, store().accept(sim, "", 0));
        KitStore lab = new KitStore(true);
        lab.allow("can", "a1b2c3");
        assertEquals(KitStore.Result.ACCEPTED, lab.accept(sim, "", 0));
        assertTrue(lab.read(KitSignal.KMH, 0).simulated);
    }

    @Test public void lixoNuncaDerruba() {
        KitStore k = store();
        StringBuilder big = new StringBuilder(can(1, 1, "\"kmh\":1"));
        while (big.length() <= KitPacket.MAX_BYTES) big.append(' ');
        String[] bad = {null, "", "{", "[]", "null", "{\"v\":3}", can(1, 1, "\"kmh\":").trim(), can(1, -1, ""), can(1, 1, "").replace("\"can\"", "\"bsi\""),
                can(1, 1, "").replace("a1b2c3", "../x"), big.toString(), "\u0000\uffff"};
        for (String b : bad) assertEquals(String.valueOf(b), KitStore.Result.MALFORMED, k.accept(b, "", 0));
        assertEquals(bad.length, k.countOf(KitStore.Result.MALFORMED));
        assertFalse(k.online("can", 0));
    }

    @Test public void pneusERadarNoMesmoContrato() {
        KitStore k = store();
        k.accept("{\"v\":4,\"no\":\"can\",\"id\":\"a1b2c3\",\"boot\":1,\"seq\":1,\"pneus\":[{\"id\":\"108a78\",\"kpa\":228,\"c\":27.9,\"pilha\":91,\"ha_ms\":400},{\"id\":\"108a79\",\"kpa\":9000}]}", "", 1000);
        assertEquals(2, k.tyres().size());
        assertEquals(600, k.tyreAt("108a78"));
        assertNull("pressão absurda", k.tyres().get(1).kpa);
        k.allow("radar_t", "beef01");
        assertNull("mudo não é livre", k.rearTargets(1000, 600));
        k.accept("{\"v\":4,\"no\":\"radar_t\",\"id\":\"beef01\",\"boot\":1,\"seq\":1,\"alvos\":[]}", "", 1000);
        assertTrue(k.rearTargets(1500, 600).isEmpty());
        k.accept("{\"v\":4,\"no\":\"radar_t\",\"id\":\"beef01\",\"boot\":1,\"seq\":2,\"alvos\":[[\"e\",12.5,30,-8],[\"x\",1,1,1],[\"d\",5]]}", "", 1600);
        assertEquals(1, k.rearTargets(1600, 600).size());
        assertNull(k.rearTargets(2300, 600));
    }

    @Test public void estadoDasRedes() {
        KitStore k = store();
        k.accept("{\"v\":4,\"no\":\"can\",\"id\":\"a1b2c3\",\"boot\":1,\"seq\":1,\"rede\":{\"a_kbps\":125,\"k\":\"ok\"}}", "10.1.1.9", 1000);
        assertEquals("ok", k.status("can", "k"));
        assertEquals("125", k.status("can", "a_kbps"));
        assertEquals("10.1.1.9", k.node("can").address);
        assertTrue(k.online("can", 5900));
        assertFalse(k.online("can", 6100));
    }
}
