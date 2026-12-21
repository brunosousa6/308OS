package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.vehicle.DataHealth;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.NwdCanDecode;
import br.os308.shell.vehicle.NwdCanLink;
import br.os308.shell.vehicle.NwdCanProvider;
import br.os308.shell.vehicle.NwdCarMerger;
import br.os308.shell.vehicle.NwdCarInfo;
import br.os308.shell.vehicle.VehicleProvider;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Provedor nwd_can: honestidade (ausente/falha/sem dado/desatualizado/indisponível), nunca simulado, nunca inventa. */
public class NwdCanProviderTest {

    @Test
    public void accMantidoEnquantoVinculoVivoMesmoSemQuadroNovo() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = active(l);
        l.sink.onCarInfo(frame(1000));
        long t = 1000 + 5 * 60_000L;                         // 5 min sem nenhum quadro (carro parado)
        VehicleSnapshot s = p.read(t, t);
        assertEquals(Boolean.TRUE, s.accHeld);
        assertNull("viagem e telas seguem vendo ACC vencido", s.accOn);
        assertTrue(s.stale.contains("acc_on"));
        assertTrue("o resto segue vencido", s.stale.contains("rpm"));
        br.os308.shell.vehicle.command.VehicleFactsReadOnlyAdapter a =
                new br.os308.shell.vehicle.command.VehicleFactsReadOnlyAdapter(new MonoClock() {
                    @Override public long nowMs() { return 0; }
                });
        a.observe(s);
        assertEquals(br.os308.shell.vehicle.command.Tri.TRUE, a.accOnFresh());
        s.simulated = true;
        assertEquals(br.os308.shell.vehicle.command.Tri.UNKNOWN, a.accOnFresh());
        l.st = NwdCanLink.State.DISCONNECTED;                // fonte morta
        s = p.read(t + 1, t + 1);
        assertNull(s.accHeld);
        a.observe(s);
        assertEquals(br.os308.shell.vehicle.command.Tri.UNKNOWN, a.accOnFresh());
    }

    static final class FakeLink implements NwdCanLink {
        boolean present = true;
        State st = State.IDLE;
        NwdCanLink.Sink sink;
        int starts, stops;

        @Override public boolean servicePresent() { return present; }
        @Override public State state() { return st; }
        @Override public String stateDetail() { return "detalhe"; }
        @Override public void start(Sink s) { sink = s; starts++; st = State.CONNECTED; }
        @Override public void stop() { stops++; st = State.IDLE; sink = null; }
    }

    /** Cópia com o grupo CAN do sub-tipo 3 (velocidade média) mudado: evidência de nova observação da velocidade (P2-01). */
    private static NwdCarInfo confirma(NwdCarInfo c) {
        NwdCarInfo d = frame(c.receivedAtMs);
        d.equallySpeed = c.equallySpeed + 1;
        d.instantanSpeed = c.instantanSpeed + 1; // só mudança da instantânea comprova nova observação no V3-03
        return d;
    }

    private static NwdCarInfo frame(long at) {
        NwdCarInfo c = new NwdCarInfo();
        c.receivedAtMs = at;
        c.instantanSpeed = 72;
        c.engineSpeed = 2100;
        c.coolantTemp = 88f;
        c.batteryVoltage = 13.9f;
        c.handbrake = 0;
        c.leftTurnSignal = 1;
        c.rightTurnSignal = 0;
        c.accStatus = 1;
        c.gear = 2;
        c.doorOpen = 1;
        c.outTempText = "21℃";
        return c;
    }

    private static NwdCanProvider active(FakeLink l) {
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        return p;
    }

    @Test
    public void naoEhSimuladoEOrigemENwdCan() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = active(l);
        l.sink.onCarInfo(frame(1000));
        VehicleSnapshot s = p.read(1500, 1500);
        assertFalse(p.isSimulated());
        assertFalse(s.simulated);
        assertEquals("nwd_can", s.source);
        assertEquals("nwd_can", p.id());
        assertTrue(p.description().startsWith("NWD CAN (somente leitura)"));
    }

    @Test
    public void quadroValidoPreencheOsSinaisMapeados() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = active(l);
        l.sink.onCarInfo(frame(1000));
        l.sink.onCarInfo(confirma(frame(1000)));
        VehicleSnapshot s = p.read(2000, 2000);
        assertEquals(73f, s.speedKmh, 0f);
        assertEquals(2100f, s.rpm, 0f);
        assertEquals(88f, s.coolantTempC, 0f);
        assertEquals(13.9f, s.batteryV, 0f);
        assertEquals(21f, s.outsideTempC, 0.001f);
        assertNull(s.parkingBrake);                 // não publicado: 0 com o freio puxado em campo (2026-12-01)
        assertTrue(s.unavailable.contains("parking_brake"));
        assertEquals(Boolean.TRUE, s.lights.turnLeft);
        assertEquals(Boolean.FALSE, s.lights.turnRight);
        assertEquals(Boolean.TRUE, s.accOn);
        assertTrue(s.stale.isEmpty());
        // só as cinco aberturas ficam "sem dados" (nenhum quadro DoorInfo ainda); nada do CarInfo
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList("doors.front_left", "doors.front_right",
                "doors.rear_left", "doors.rear_right", "doors.trunk")), s.noData);
        assertTrue(s.alerts.isEmpty());      // sem alertas derivados enquanto as escalas não forem validadas
        // ré/faróis dependem dos broadcasts: sem canal de broadcast neste teste => indisponíveis (nunca inventados)
        // capô indisponível (a caixa não o fornece) e as cinco aberturas sem quadro DoorInfo ainda
        // odômetro: este quadro não traz mDrivingMile válido => indisponível (desde 2026-11-30 é decodificado em km)
        // freio de mão: não publicado (0 com o freio puxado em campo, 2026-12-01)
        assertEquals("INDISPONÍVEL na fonte: combustível, portas, ré, luzes, freio de mão +1\nSEM DADOS: portas",
                DataHealth.describe(s));
    }

    @Test
    public void reSemBroadcastNaoEInventadaEPortasEFlagUnicoNaoViraPosicao() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = active(l);
        l.sink.onCarInfo(frame(1000));                  // gear=2, doorOpen=1 (brutos)
        VehicleSnapshot s = p.read(2000, 2000);
        assertNull(s.reverse);
        assertEquals("?", s.gear);
        assertNull(s.doors.frontLeft);
        assertNull(s.doors.trunk);
        assertTrue(s.unavailable.contains("reverse"));      // ré só vem por broadcast; sem canal de broadcast = indisponível
        assertTrue(s.noData.contains("doors.front_left"));        // ligado, sem quadro DoorInfo ainda: sem dado, nunca "fechado"
        assertTrue(s.unavailable.contains("doors.hood"));         // capô: a caixa não o fornece (ADR-007)
        assertEquals("indisponível", DataHealth.qualityOf(s, "reverse", false));
        assertNull(s.doors.nwdNotice);
    }

    @Test
    public void semQuadroAindaESemDadosNaoInventaValor() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = active(l);
        assertNull(p.read(1000, 1000));                       // VehicleApi converte null em "sem dados"
    }

    @Test
    public void recuoDoRelogioDeParedeNaoCongelaNemDescartaQuadrosNovos() {
        FakeLink l = new FakeLink();
        final long[] mono = {5_000};
        NwdCanProvider p = new NwdCanProvider(l, null, new MonoClock() { @Override public long nowMs() { return mono[0]; } });
        p.activate();
        long wall = 1_800_000_000_000L;
        NwdCarInfo a = frame(mono[0]);                       // receivedAtMs = monotônico; parede só informativa
        a.receivedWallMs = wall;
        l.sink.onCarInfo(a);
        l.sink.onCarInfo(confirma(a));
        assertEquals(73f, p.read(wall).speedKmh, 0f);
        // NTP/GPS empurra a hora de parede 1 h para trás; o monotônico segue
        mono[0] = 6_000;
        NwdCarInfo b = frame(mono[0]);
        b.receivedWallMs = wall - 3_600_000L;
        b.instantanSpeed = 90;
        l.sink.onCarInfo(b);
        assertEquals("quadro novo aceito apesar de a parede ter recuado", 90f, p.read(wall - 3_600_000L).speedKmh, 0f);
        // sem quadro novo: vence pelo monotônico, mesmo com a parede parada/atrasada (nunca congela como ao vivo)
        mono[0] = 6_000 + NwdCanProvider.STALE_MS + 1;
        VehicleSnapshot s = p.read(wall - 3_600_000L);
        assertNull(s.speedKmh);
        assertTrue(s.stale.contains("speed_kmh"));
    }

    @Test
    public void semAtualizacaoViraDesatualizadoENaoRepublicaValor() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = active(l);
        l.sink.onCarInfo(frame(1000));
        l.sink.onCarInfo(confirma(frame(1000)));
        // DATA-01: a velocidade tem limite próprio (SPEED_LIMIT_MS, conservador, pendente de calibração); os demais campos, STALE_MS
        assertTrue(p.read(1000 + NwdCarMerger.SPEED_LIMIT_MS, 1000 + NwdCarMerger.SPEED_LIMIT_MS).speedKmh != null);        // no limite ainda vale
        VehicleSnapshot sv = p.read(1000 + NwdCarMerger.SPEED_LIMIT_MS + 1, 1000 + NwdCarMerger.SPEED_LIMIT_MS + 1);
        assertNull("velocidade vence aos 3 s, não aos 30 s", sv.speedKmh);
        assertTrue(sv.stale.contains("speed_kmh"));
        assertTrue("rotação segue valendo até STALE_MS", p.read(1000 + NwdCanProvider.STALE_MS, 1000 + NwdCanProvider.STALE_MS).rpm != null);
        VehicleSnapshot s = p.read(1000 + NwdCanProvider.STALE_MS + 1, 1000 + NwdCanProvider.STALE_MS + 1);
        assertNull(s.speedKmh);
        assertNull(s.rpm);
        assertNull(s.coolantTempC);
        assertTrue(s.stale.contains("speed_kmh"));
        assertTrue(s.stale.contains("rpm"));
        assertTrue(s.stale.contains("coolant_temp_c"));
        assertEquals("desatualizado", DataHealth.qualityOf(s, "rpm", false));
        assertFalse(s.simulated);
        // novo quadro recupera
        l.sink.onCarInfo(frame(100_000));
        assertEquals(2100f, p.read(100_500, 100_500).rpm, 0f);
    }

    @Test
    public void camposComSentinelaOuForaDeFaixaFicamIndisponiveis() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = active(l);
        NwdCarInfo c = new NwdCarInfo();           // tudo padrão do construtor do CarInfo (-1 / 0 / null)
        c.receivedAtMs = 1000;
        l.sink.onCarInfo(c);
        VehicleSnapshot s = p.read(1500, 1500);
        assertNull(s.speedKmh);
        assertNull(s.rpm);
        assertNull(s.coolantTempC);                 // 0.0f exato = não inicializado
        assertNull(s.batteryV);
        assertNull(s.outsideTempC);
        assertNull(s.parkingBrake);
        assertNull(s.lights.turnLeft);
        assertNull(s.accOn);                        // 0 não prova ACC desligado
        for (String id : new String[]{"speed_kmh", "rpm", "coolant_temp_c", "battery_v", "outside_temp_c", "parking_brake",
                "lights.turn_left", "lights.turn_right", "acc_on"}) assertTrue(id, s.unavailable.contains(id));
    }

    @Test
    public void servicoAusenteFalhaOuCaidoMarcaTudoIndisponivel() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = active(l);
        l.sink.onCarInfo(frame(1000));
        for (NwdCanLink.State st : new NwdCanLink.State[]{NwdCanLink.State.ABSENT, NwdCanLink.State.FAILED, NwdCanLink.State.DISCONNECTED}) {
            l.st = st;
            VehicleSnapshot s = p.read(1500, 1500);
            assertNull(st.name(), s.speedKmh);
            assertNull(s.rpm);
            assertTrue(s.unavailable.contains("speed_kmh"));
            assertTrue(s.unavailable.contains("rpm"));
            assertFalse(s.simulated);
            assertEquals("nwd_can", s.source);
        }
        // reconecta dentro do prazo: o quadro antigo NÃO reaparece
        l.st = NwdCanLink.State.CONNECTED;
        assertNull(p.read(2000, 2000));
    }

    @Test
    public void statusDependeDaPresencaDoServico() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        assertEquals(VehicleProvider.Status.AVAILABLE, p.status());
        l.present = false;
        assertEquals(VehicleProvider.Status.UNAVAILABLE, p.status());
        assertEquals(VehicleProvider.Status.UNAVAILABLE, new NwdCanProvider().status());   // sem contexto
        assertTrue(new NwdCanProvider().description().contains("indisponível"));
        assertNull(new NwdCanProvider().read(1));
    }

    @Test
    public void cicloDeVidaLigaEDesligaOCanalEDescartaOQuadro() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        assertEquals(0, l.starts);                      // só liga ao ativar (escolha do usuário)
        p.activate();
        assertEquals(1, l.starts);
        l.sink.onCarInfo(frame(1000));
        p.deactivate();
        assertEquals(1, l.stops);
        l.st = NwdCanLink.State.CONNECTED;
        assertNull(p.read(1100, 1100));
    }

    @Test
    public void quadroTardioDeSessaoAnteriorNaoVaiParecerNovoAoReativar() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = active(l);
        NwdCanLink.Sink old = l.sink;
        p.deactivate();
        old.onCarInfo(frame(1000));                     // onTransact já em curso quando stop() ocorreu
        p.activate();
        assertNull(p.read(1500, 1500));
    }

    @Test
    public void contadoresEDetalheParaDiagnostico() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = active(l);
        l.sink.onLegacyBytes(120, 1000);
        l.sink.onLayoutError("layout incompatível: sobraram 4 bytes", 1100);
        l.sink.onCarInfo(frame(1200));
        assertEquals(1, p.frames());
        assertEquals(1, p.layoutErrors());
        assertEquals(1, p.legacyFrames());
        String d = p.detail(4200, 4200);
        assertTrue(d, d.contains("quadros CarInfo: 1"));
        assertTrue(d, d.contains("layout incompatível"));
        assertTrue(d, d.contains("há 3 s"));
        assertTrue(d, d.contains("GPS"));
        assertTrue(d, d.contains("NÃO verificado"));
    }

    // ---- decodificação

    @Test
    public void temperaturaExternaEmTexto() {
        assertEquals(23f, NwdCanDecode.outsideC("23℃"), 0.001f);
        assertEquals(-3.5f, NwdCanDecode.outsideC("-3.5℃"), 0.001f);
        assertEquals(25f, NwdCanDecode.outsideC("77℉"), 0.001f);
        assertEquals(20f, NwdCanDecode.outsideC("20"), 0.001f);
        assertEquals(20f, NwdCanDecode.outsideC(" 20 °C "), 0.001f);
        assertNull(NwdCanDecode.outsideC(null));
        assertNull(NwdCanDecode.outsideC(""));
        assertNull(NwdCanDecode.outsideC("Low"));
        assertNull(NwdCanDecode.outsideC("--"));
        assertNull(NwdCanDecode.outsideC("23K"));
        assertNull(NwdCanDecode.outsideC("120℃"));      // fora da faixa
        assertNull(NwdCanDecode.outsideC("-90℃"));
    }

    @Test
    public void faixasEFlags() {
        assertNull(NwdCanDecode.speedKmh(-1));
        assertEquals(0f, NwdCanDecode.speedKmh(0), 0f);
        assertNull(NwdCanDecode.speedKmh(301));
        assertNull(NwdCanDecode.rpm(-1));
        assertNull(NwdCanDecode.rpm(10001));
        assertNull(NwdCanDecode.coolantC(0f));
        assertNull(NwdCanDecode.coolantC(Float.NaN));
        assertNull(NwdCanDecode.coolantC(300f));
        assertEquals(-10f, NwdCanDecode.coolantC(-10f), 0f);
        assertNull(NwdCanDecode.batteryV(-1f));
        assertNull(NwdCanDecode.batteryV(30f));
        assertEquals(12.4f, NwdCanDecode.batteryV(12.4f), 0f);
        assertEquals(Boolean.TRUE, NwdCanDecode.flag01((byte) 1));
        assertEquals(Boolean.FALSE, NwdCanDecode.flag01((byte) 0));
        assertNull(NwdCanDecode.flag01((byte) -1));
        assertNull(NwdCanDecode.flag01((byte) 2));
        assertEquals(Boolean.TRUE, NwdCanDecode.accOn((byte) 1));
        assertNull(NwdCanDecode.accOn((byte) 0));
        assertNull(NwdCanDecode.accOn((byte) -1));
    }
}
