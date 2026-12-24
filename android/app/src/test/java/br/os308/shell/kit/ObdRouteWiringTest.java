package br.os308.shell.kit;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.vehicle.MonoClock;

/** K10: rota do OBD pelas preferências, sem Handler nem VehicleApi. Dados sintéticos. */
public class ObdRouteWiringTest {
    private static final String IP = "192.0.2.17", IP2 = "192.0.2.99", BT = "00:11:22:33:44:55";

    static final class Mem implements KeyValueStore.Writable {
        final Map<String, Object> m = new HashMap<>();
        int writes;
        @Override public String getString(String k, String d) { return m.containsKey(k) ? (String) m.get(k) : d; }
        @Override public int getInt(String k, int d) { return m.containsKey(k) ? (Integer) m.get(k) : d; }
        @Override public boolean getBool(String k, boolean d) { return m.containsKey(k) ? (Boolean) m.get(k) : d; }
        @Override public void putString(String k, String v) { writes++; m.put(k, v); }
        @Override public void putInt(String k, int v) { writes++; m.put(k, v); }
        @Override public void putBool(String k, boolean v) { writes++; m.put(k, v); }
    }

    private final Mem prefs = new Mem();
    private KitLink.Sink sink;
    private KitHub hub;
    private long now = 1_000, seq;
    private int reloads;
    private Runnable posted;

    @Before public void setUp() {
        prefs.putBool(KitHub.KEY_ENABLED, true);
        prefs.putBool(KitHub.KEY_OBD_READER, true);
        prefs.putString(KitHub.KEY_ID_PREFIX + "can", "a1b2c3");
        prefs.putString("obd_transport", "bt");
        prefs.putString("obd_bt_addr", BT);
        hub = make();
        hub.refresh();
    }

    private KitHub make() { return make(false); }

    private KitHub make(boolean acceptSim) {
        KitHub h = new KitHub(prefs, new KitHub.LinkFactory() {
            @Override public KitHub.Link create(String host, KitLink.Sink s, KitLink.Clock c) {
                sink = s;
                return new KitHub.Link() {
                    @Override public void run() { }
                    @Override public void close() { }
                    @Override public String lastError() { return ""; }
                };
            }
        }, new MonoClock() { @Override public long nowMs() { return now; } }, acceptSim);
        h.obd = new KitHub.Obd() {
            @Override public void reload() { reloads++; }
            @Override public void postTick(Runnable r, long ms) { posted = r; }
            @Override public void cancelTick(Runnable r) { if (posted == r) posted = null; }
        };
        return h;
    }

    private void packet(String k, String from, boolean simulated) {
        String p = KitStoreTest.can(1, ++seq, "").replace("\"s\":{}", "\"s\":{},\"rede\":{\"k\":\"" + k + "\"}");
        if (simulated) p = p.replace("{\"v\":4", "{\"v\":4,\"sim\":true");
        sink.onPacket(p, from, now);
    }

    /** n segundos de tick; k null = módulo calado. */
    private void run(int seconds, String k) { run(seconds, k, IP); }

    private void run(int seconds, String k, String from) {
        for (int i = 0; i < seconds; i++) {
            now += 1_000;
            if (k != null) packet(k, from, false);
            hub.tick();
        }
    }

    private void assertReader(String ip) {
        assertTrue(hub.obdViaReader());
        assertEquals("tcp", prefs.getString("obd_transport", ""));
        assertTrue(prefs.getBool("obd_tcp_enabled", false));
        assertEquals(ip, prefs.getString("obd_tcp_host", ""));
        assertEquals(35000, prefs.getInt("obd_tcp_port", 0));
        assertEquals(BT, prefs.getString("obd_bt_addr", ""));
    }

    private void assertMine() {
        assertFalse(hub.obdViaReader());
        assertEquals("bt", prefs.getString("obd_transport", ""));
        assertFalse(prefs.getBool("obd_tcp_enabled", false));
        assertEquals("", prefs.getString("obd_tcp_host", ""));
        assertEquals(BT, prefs.getString("obd_bt_addr", ""));
    }

    @Test public void linhaCaiuDezSegundosVoltaEEsperaDoisMinutos() {
        run(11, "ok");
        assertReader(IP);
        assertEquals(1, reloads);
        assertNotNull(posted);
        run(9, "sem resposta");
        assertTrue(hub.obdViaReader());
        run(2, "sem resposta");
        assertMine();
        assertEquals(2, reloads);
        run(100, "ok");
        assertMine();
        run(30, "ok");
        assertReader(IP);
        assertEquals(3, reloads);
    }

    @Test public void semMudancaNaoGravaNemRecarrega() {
        run(11, "ok");
        int w = prefs.writes;
        run(60, "ok");
        assertEquals(w, prefs.writes);
        assertEquals(1, reloads);
    }

    @Test public void desligarAChaveVoltaNaHora() {
        run(11, "ok");
        hub.setObdReader(false);
        assertMine();
        assertEquals(2, reloads);
    }

    @Test public void desligarOKitVoltaNaHoraEParaOTick() {
        run(11, "ok");
        prefs.putBool(KitHub.KEY_ENABLED, false);
        hub.refresh();
        assertMine();
        assertEquals(2, reloads);
        assertNull(posted);
    }

    @Test public void moduloCaladoComOkAntigoVoltaAoBluetooth() {
        run(11, "ok");
        run(17, null);   // 5 s para ficar fora do ar + 10 s firmes
        assertMine();
    }

    @Test public void simuladoNuncaViraMotor() {
        hub = make(true);   // painel de simulação: o pacote entra, mas não vira motor
        hub.refresh();
        for (int i = 0; i < 30; i++) {
            now += 1_000;
            packet("ok", IP, true);
            hub.tick();
        }
        assertMine();
        assertEquals(0, reloads);
    }

    @Test public void chaveDesligadaDeFabrica() {
        prefs.m.remove(KitHub.KEY_OBD_READER);
        run(30, "ok");
        assertMine();
        assertEquals(0, reloads);
    }

    @Test public void enderecoNovoRecarregaUmaVezSemPerderOBackup() {
        run(11, "ok");
        run(5, "ok", IP2);
        assertReader(IP2);
        assertEquals(2, reloads);
        hub.setObdReader(false);
        assertMine();
    }

    @Test public void escolhaNovaDeBluetoothNoMeioDaRotaFica() {
        prefs.putString("obd_transport", "tcp");
        run(11, "ok");
        prefs.putString("obd_transport", "bt");   // Ajustes
        hub.setObdReader(false);
        assertMine();
    }

    @Test public void reinicioDoAppDesfazARotaMesmoComOKitDesligado() {
        run(11, "ok");
        prefs.putBool(KitHub.KEY_ENABLED, false);
        KitHub.restoreObd(prefs);   // processo novo, antes de o OBD ser montado
        assertEquals("bt", prefs.getString("obd_transport", ""));
        assertEquals("", prefs.getString("obd_tcp_host", ""));
        assertEquals(BT, prefs.getString("obd_bt_addr", ""));
    }

    @Test public void energiaCortadaNoMeioDaTrocaDeEnderecoNaoPrendeNoTcp() {
        run(11, "ok");
        prefs.putString(KitHub.KEY_OBD_MARK, IP2);   // gravou a marca, não chegou a gravar o host
        KitHub.restoreObd(prefs);
        assertEquals("bt", prefs.getString("obd_transport", ""));
        assertEquals("", prefs.getString("obd_tcp_host", ""));
    }

    @Test public void reinicioComOKitLigadoRecarregaNoPrimeiroTick() {
        run(11, "ok");
        hub = make();
        reloads = 0;
        hub.refresh();
        assertMine();
        assertEquals(1, reloads);
    }
}
