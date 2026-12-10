package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

import br.os308.shell.FakeMono;
import br.os308.shell.widget.RaiseNote;

/**
 * C07 (esteira 2026-12-10): replay da captura REAL de campo de 2026-12-06 ({@code /raise/fd_frames_20261206.txt}, 21 quadros
 * 0x33/0x34/0x35, carro parado, motor ligado, {@code canapp_debug=1}). Só a fixture é dado real; os vetores rotulados
 * SINTÉTICO existem apenas para exercitar caminhos que a captura não contém. Sem TX, sem logcat, sem Android.
 *
 * <p>O que a captura NÃO traz (e portanto nada aqui afirma): consumo instantâneo 0x33 válido (as 2 amostras são 0xFFFF),
 * terceiro campo de 0x33 válido (as 2 amostras são 0x1999), qualquer zeragem de viagem, qualquer quadro com a unidade do 2E.
 */
public class RaiseReplayC07Test {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    private static final RaiseTrip.Cfg CFG = new RaiseTrip.Cfg(false, RaiseTrip.Unit.UNKNOWN);

    /** Uma linha da fixture: tempo relativo (ms) e quadro em hexadecimal. */
    private static final class Cap {
        final long rel;
        final String hex;
        Cap(long rel, String hex) { this.rel = rel; this.hex = hex; }
        int type() { return Integer.parseInt(hex.substring(4, 6), 16); }
    }

    private static List<Cap> fixture() throws IOException {
        InputStream in = RaiseReplayC07Test.class.getResourceAsStream("/raise/fd_frames_20261206.txt");
        assertNotNull("fixture sanitizada de campo", in);
        List<Cap> out = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
            String l;
            while ((l = br.readLine()) != null) {
                if (l.isEmpty() || l.startsWith("#")) continue;
                String[] p = l.split("\t");
                out.add(new Cap(Long.parseLong(p[0].trim()), p[1].trim()));
            }
        }
        return out;
    }

    private static String stamp(long wallMs) {
        Calendar c = Calendar.getInstance(UTC);
        c.setTimeInMillis(wallMs);
        return String.format(java.util.Locale.ROOT, "%02d-%02d %02d:%02d:%02d.%03d", c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND), c.get(Calendar.MILLISECOND));
    }

    private static String line(long wallMs, String hex) {
        return stamp(wallMs) + " D/CAN     ( 7973): SourceFile--distribution--1------" + hex;
    }

    private static long utc(int d, int h, int mi) {
        Calendar c = Calendar.getInstance(UTC);
        c.clear();
        c.set(2026, Calendar.DECEMBER, d, h, mi, 0);
        return c.getTimeInMillis();
    }

    private static final class Idle implements NwdTripLog.Source {
        @Override public InputStream open() throws IOException { throw new IOException("sem logcat"); }
        @Override public void close() { }
    }

    /** Leitor com relógios falsos e a fixture inteira entregue em tempo real (sem logcat). */
    private static final class Rig {
        final FakeMono mono = new FakeMono(5_000_000L);
        final long[] wall = {utc(6, 10, 40)};
        final NwdTripStore store = new NwdTripStore(mono);
        final NwdTripLog.Loop loop = new NwdTripLog.Loop(new Idle(), store, false, 5, 20, mono, new NwdTripLog.WallClock() {
            @Override public long nowMs() { return wall[0]; }
        }, UTC);
        NwdTripLog.Loop.Feed feed = loop.begin(mono.nowMs(), wall[0]);

        void advance(long ms) {
            mono.advance(ms);
            wall[0] += ms;
        }

        /** Entrega um quadro com a hora civil atual na linha. */
        NwdTripLog.Loop.Result deliver(String hex) { return feed.onLine(line(wall[0], hex), mono.nowMs(), wall[0]); }

        /** Reproduz a fixture respeitando os intervalos reais; devolve os resultados na ordem. */
        List<NwdTripLog.Loop.Result> replay(List<Cap> caps) {
            advance(NwdTripLog.WARMUP_MS + 1);
            long prev = 0;
            List<NwdTripLog.Loop.Result> res = new ArrayList<>();
            for (Cap c : caps) {
                advance(c.rel - prev);
                prev = c.rel;
                res.add(deliver(c.hex));
            }
            return res;
        }
    }

    // ---- (1) o que a captura real prova

    @Test public void composicaoExataDaCapturaReal() throws Exception {
        List<Cap> caps = fixture();
        int n33 = 0, n34 = 0, n35 = 0;
        for (Cap c : caps) {
            assertEquals(c.hex, NwdTripFrame.Reject.NONE, NwdTripFrame.reject(c.hex));
            NwdTripFrame f = NwdTripFrame.parse(c.hex);
            assertNotNull(c.hex, f);
            assertTrue("formato FD com soma conferida: " + c.hex, f.fd && f.checksumOk);
            assertEquals(c.hex.toUpperCase(java.util.Locale.ROOT), f.hex);
            if (f.type == NwdTripFrame.INSTANT) n33++;
            else if (f.type == NwdTripFrame.TRIP_A) n34++;
            else if (f.type == NwdTripFrame.TRIP_B) n35++;
        }
        assertEquals(21, caps.size());
        assertEquals("0x34 chega com mais frequência (também sem pedido, ao mudar o valor)", 17, n34);
        assertEquals(2, n33);
        assertEquals(2, n35);
    }

    @Test public void valoresDecodificadosDaCapturaRealSemInventarNada() throws Exception {
        float prevOil = 0, prevSpeed = 1000;
        int a = 0;
        for (Cap c : fixture()) {
            NwdTripFrame f = NwdTripFrame.parse(c.hex);
            if (f.type == NwdTripFrame.INSTANT) {
                assertNull("consumo instantâneo real = 0xFFFF (carro parado): inválido", f.oil);
                assertNull("terceiro campo real = 0x1999: sentinela provável", f.third);
                assertTrue("autonomia real 140 e 135 km", f.second == 140f || f.second == 135f);
            } else if (f.type == NwdTripFrame.TRIP_A) {
                a++;
                assertEquals("distância A constante na captura (carro parado)", 61f, f.third, 0f);
                assertTrue("consumo médio A nunca cai: " + f.oil, f.oil >= prevOil);
                assertTrue("velocidade média A nunca sobe: " + f.second, f.second <= prevSpeed);
                prevOil = f.oil;
                prevSpeed = f.second;
            } else {
                assertEquals(21f, f.second, 0f);
                assertEquals(1521f, f.third, 0f);
                assertTrue(f.oil == 16.1f || f.oil == 16.2f);
            }
        }
        assertEquals(17, a);
        assertEquals("primeiro e último consumo médio A reais: 9,7 e 10,6 L/100 km", 10.6f, prevOil, 1e-4);
        assertEquals("última velocidade média A real: 35 km/h", 35f, prevSpeed, 0f);
    }

    @Test public void unidadeDoConsumoEL100kmEKmPorLEOInverso() throws Exception {
        Rig r = new Rig();
        List<Cap> caps = fixture();
        r.replay(caps);
        RaiseTrip t = RaiseTrip.compute(r.store, CFG, r.store.nowMs());
        assertEquals("bruto 0x6A = 106 -> 10,6 L/100 km", 10.6f, t.aAvg.raw, 1e-4);
        assertEquals(1000.0 / 106.0, t.aAvg.value, 1e-3);
        assertEquals("bruto 162 -> 16,2 L/100 km", 1000.0 / 162.0, t.bAvg.value, 1e-3);
        assertEquals("km/L", t.aAvg.unit);
        assertTrue("FD: unidade conhecida mesmo sem perfil validado", t.aAvg.unitKnown);
    }

    @Test public void replayPeloLeitorAceitaTudoEContaUmDuplicado() throws Exception {
        Rig r = new Rig();
        List<NwdTripLog.Loop.Result> res = r.replay(fixture());
        assertEquals(21, res.size());
        for (NwdTripLog.Loop.Result x : res) assertEquals(NwdTripLog.Loop.Result.ACCEPTED, x);
        assertEquals(21, r.store.count());
        // único par idêntico consecutivo POR TIPO na captura: 0x34 FD09340062 0032 003D0E (t=1614 e t=9383)
        assertEquals(1, r.store.duplicates());
        assertEquals(0, r.loop.preSession());
        assertEquals(0, r.loop.outOfOrder());
    }

    @Test public void duplicadoRenovaAChegadaMasNaoMudaOValor() {
        Rig r = new Rig();
        r.advance(NwdTripLog.WARMUP_MS + 1);
        String hex = "FD093400620032003D0E";
        assertEquals(NwdTripLog.Loop.Result.ACCEPTED, r.deliver(hex));
        long first = r.store.latest(0x34).atMs;
        r.advance(7_000);
        assertEquals(NwdTripLog.Loop.Result.ACCEPTED, r.deliver(hex));
        assertEquals(1, r.store.duplicates());
        assertEquals(first + 7_000, r.store.latest(0x34).atMs);
        assertEquals(9.8f, r.store.latest(0x34).frame.oil, 1e-4);
    }

    // ---- (2) frame corrompido, truncado, tipo errado: nunca entra, nunca apaga o último bom

    @Test public void corrompidoDerivadoDeLinhasReaisEhRecusadoPelaCausaCerta() throws Exception {
        for (Cap c : fixture()) {
            String h = c.hex.toUpperCase(java.util.Locale.ROOT);
            String ck = h.substring(0, h.length() - 2);
            int last = Integer.parseInt(h.substring(h.length() - 2), 16);
            assertEquals("checksum +1", NwdTripFrame.Reject.CHECKSUM, NwdTripFrame.reject(ck + String.format("%02X", (last + 1) & 255)));
            assertEquals("um bit trocado no payload", NwdTripFrame.Reject.CHECKSUM, NwdTripFrame.reject(h.substring(0, 6) + (h.charAt(6) == '0' ? '1' : '0') + h.substring(7)));
            assertEquals("truncado (falta 1 byte)", NwdTripFrame.Reject.LENGTH, NwdTripFrame.reject(h.substring(0, h.length() - 2)));
            assertEquals("com sobra de 1 byte", NwdTripFrame.Reject.LENGTH, NwdTripFrame.reject(h + "00"));
            assertEquals("nibble solto", NwdTripFrame.Reject.MALFORMED, NwdTripFrame.reject(h.substring(0, h.length() - 1)));
            assertEquals("não hexadecimal", NwdTripFrame.Reject.MALFORMED, NwdTripFrame.reject(h.substring(0, 6) + "ZZ" + h.substring(8)));
            assertNull(NwdTripFrame.parse(ck + String.format("%02X", (last + 1) & 255)));
            assertNull(NwdTripFrame.parse(h.substring(0, h.length() - 2)));
        }
    }

    @Test public void tipoForaDe33a35EhRecusadoMesmoComSomaCerta() {
        // tipo 0x36 e 0x38 existem no log real (outros quadros da caixa), mas NÃO são viagem: len 09, soma refeita
        String t36 = sum("FD0936" + "0061" + "0032" + "003D");
        assertEquals(NwdTripFrame.Reject.TYPE, NwdTripFrame.reject(t36));
        assertNull(NwdTripFrame.parse(t36));
    }

    @Test public void quadroCorrompidoNoMeioNaoApagaNemRejuveneceOUltimoBom() {
        Rig r = new Rig();
        r.advance(NwdTripLog.WARMUP_MS + 1);
        assertEquals(NwdTripLog.Loop.Result.ACCEPTED, r.deliver("FD093400610032003D0D"));
        NwdTripStore.Stamped good = r.store.latest(0x34);
        r.advance(10_000);
        assertEquals(NwdTripLog.Loop.Result.NOT_FRAME, r.deliver("FD093400620032003D0F"));   // checksum errado
        assertEquals(NwdTripLog.Loop.Result.NOT_FRAME, r.deliver("FD0934006200"));            // truncado
        assertEquals(1, r.store.count());
        assertEquals("último bom intacto", good.atMs, r.store.latest(0x34).atMs);
        assertEquals("FD093400610032003D0D", r.store.latest(0x34).frame.hex);
    }

    /** Recalcula len e soma de um corpo "FD<len><tipo><payload>" sem o checksum (len já correto no argumento). */
    private static String sum(String body) {
        int s = 0;
        for (int i = 2; i < body.length(); i += 2) s += Integer.parseInt(body.substring(i, i + 2), 16);
        return body + String.format("%02X", s & 255);
    }

    // ---- (3) reset do leitor e vetor SINTÉTICO de zeragem de viagem

    @Test public void sessaoNovaRecusaGravacaoDeLeitorAntigo() {
        NwdTripStore s = new NwdTripStore(new FakeMono(1_000));
        long old = s.beginSession();
        NwdTripFrame f = NwdTripFrame.parse("FD093400610032003D0D");
        assertTrue(s.put(f, 1_000, 1_000, 1_000, old, false));
        long fresh = s.beginSession();
        assertTrue(fresh > old);
        assertFalse("leitor antigo não grava depois do reinício", s.put(NwdTripFrame.parse("FD093400620032003D0E"), 2_000, 2_000, 2_000, old, false));
        assertEquals(1, s.count());
        assertTrue(s.put(NwdTripFrame.parse("FD093400620032003D0E"), 2_000, 2_000, 2_000, fresh, false));
    }

    /** SINTÉTICO (a captura não tem zeragem): quadro 0x34 com consumo/velocidade/distância 0 após reset da viagem. */
    @Test public void zeragemDeViagemSinteticaDistanciaZeroEValorMasConsumoZeroNaoE() {
        NwdTripStore s = new NwdTripStore(new FakeMono(1_000));
        s.put(NwdTripFrame.parse("FD093400690025003D08"), 1_000);
        String reset = sum("FD0934" + "0000" + "0000" + "0000");
        NwdTripFrame f = NwdTripFrame.parse(reset);
        assertNotNull(f);
        s.put(f, 2_000);
        RaiseTrip t = RaiseTrip.compute(s, CFG, 2_500);
        assertEquals("distância 0 km é leitura (hipótese: após zerar)", Double.valueOf(0.0), t.aKm.value);
        assertNull("consumo 0 nunca vira km/L nem zero", t.aAvg.value);
        assertEquals("valor inválido no quadro", t.aAvg.label());   // o decodificador já descarta 0 como inválido
    }

    // ---- (4) ausência prolongada: vence, depois some; nunca vira zero

    @Test public void ausenciaProlongadaVenceDepoisSomeENuncaViraZero() throws Exception {
        Rig r = new Rig();
        r.replay(fixture());   // termina com 0x34 a 1841 s; último 0x33 a 1049 s; último 0x35 a 953 s
        RaiseTrip live = RaiseTrip.compute(r.store, CFG, r.store.nowMs());
        assertTrue(live.aAvg.live());
        assertEquals("0x35 só chegou 15 min antes: não é ao vivo", RaiseTrip.Freshness.STALE, live.bKm.freshness);
        assertEquals(1521.0, live.bKm.value, 0);
        assertFalse(live.bKm.live());
        assertTrue(RaiseNote.isOld(live.bKm));
        assertTrue(RaiseNote.itemLabel(live.bKm), RaiseNote.itemLabel(live.bKm).contains("vencido"));

        r.advance(NwdTripStore.TTL_MS + 1);
        RaiseTrip stale = RaiseTrip.compute(r.store, CFG, r.store.nowMs());
        assertEquals(RaiseTrip.Freshness.STALE, stale.aAvg.freshness);
        assertTrue("idade visível", stale.aAvg.ageMs > NwdTripStore.TTL_MS);
        assertEquals(61.0, stale.aKm.value, 0);

        r.advance(RaiseTrip.HOLD_FD_MS);
        RaiseTrip gone = RaiseTrip.compute(r.store, CFG, r.store.nowMs());
        assertTrue("depois de 24 h tudo some", gone.empty());
        assertTrue(gone.everReceived);
        for (RaiseTrip.Item i : all(gone)) {
            assertNull(i.name, i.value);
            assertNull(i.name, i.raw);
            assertEquals(BoardModel.State.MISSING, i.state);
            assertEquals("—", i.display());
            assertEquals("vencido", i.label());
            assertFalse(i.display().equals("0"));
        }
        assertNull(gone.summaryLine());
    }

    private static RaiseTrip.Item[] all(RaiseTrip t) {
        return new RaiseTrip.Item[] {t.inst, t.range, t.aAvg, t.aSpeed, t.aKm, t.bAvg, t.bSpeed, t.bKm};
    }

    // ---- (5) sem quadro: a UI diz "sem quadro Raise", nunca zero, nunca estimativa OBD no lugar do original

    @Test public void semQuadroTodosOsOitoItensMostramSemQuadroRaiseEHifenNuncaZero() {
        for (NwdTripStore store : new NwdTripStore[] {null, new NwdTripStore(new FakeMono(1_000))}) {
            RaiseTrip t = RaiseTrip.compute(store, CFG, 5_000);
            assertTrue(t.empty());
            assertFalse(t.everReceived);
            assertNull(t.summaryLine());
            assertFalse(t.anyFd());
            for (RaiseTrip.Item i : all(t)) {
                assertNull(i.name, i.value);
                assertNull(i.name, i.raw);
                assertEquals(BoardModel.State.MISSING, i.state);
                assertEquals(RaiseTrip.Freshness.MISSING, i.freshness);
                assertEquals(RaiseConfidence.Grade.UNVERIFIED, i.grade);
                assertEquals(0, i.samples);
                assertFalse(i.live());
                assertFalse(RaiseNote.isOld(i));
                assertEquals("—", i.display());   // o que o card mostra (TripAbScreen: item.display())
                assertEquals("sem quadro Raise", RaiseNote.itemLabel(i));   // detalhe do card, sem sufixo de grau
                assertEquals("", i.unitText());
            }
        }
    }

    @Test public void obdRealNuncaEntraNoLugarDoOriginalNemGeraRaiseNoModelo() {
        BoardModel m = new BoardModel();
        m.setRaiseStore(new NwdTripStore(new FakeMono(1_000)));   // loja vazia: nenhum quadro Raise
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "obd2_elm327";
        s.simulated = false;
        s.timestampMs = 1_000;
        s.speedKmh = 50f;
        s.tripKm = 12f;
        s.avgConsumptionL100 = 8f;
        s.instantConsumptionL100 = 7f;
        s.rangeKm = 300f;
        m.update(1_000, s);
        RaiseTrip t = m.raise();
        assertTrue("sem quadro, o computador original segue vazio mesmo com OBD vivo", t.empty());
        for (RaiseTrip.Item i : all(t)) {
            assertNull(i.name, i.value);
            assertEquals("—", i.display());
            assertEquals("sem quadro Raise", RaiseNote.itemLabel(i));
        }
        for (BoardModel.Metric metric : BoardModel.Metric.values()) {
            BoardModel.Reading rd = m.reading(metric);
            if (rd != null) assertTrue(metric + " nunca é Raise sem quadro", rd.origin != BoardModel.Origin.RAISE);
        }
    }

    @Test public void modeloSemLojaTambemNaoFabricaRaise() {
        BoardModel m = new BoardModel();
        VehicleSnapshot s = new VehicleSnapshot();
        s.source = "obd2_elm327";
        s.timestampMs = 1_000;
        s.speedKmh = 30f;
        m.update(1_000, s);
        assertTrue(m.raise().empty());
        assertFalse(m.raise().everReceived);
    }
}
