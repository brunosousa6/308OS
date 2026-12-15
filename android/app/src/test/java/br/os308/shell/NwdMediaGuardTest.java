package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import br.os308.shell.media.NwdMediaGuard;
import br.os308.shell.media.NwdMediaGuard.Code;
import br.os308.shell.media.NwdMediaGuard.Command;
import br.os308.shell.media.NwdMediaGuard.Snapshot;
import br.os308.shell.media.NwdMediaGuard.Verdict;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.IntSupplier;

/** ADR-008: lista de permissões por descritor + tx + argumentos, precondições e testes NEGATIVOS. */
public class NwdMediaGuardTest {
    private static final long T0 = 1_000_000L;

    private static Snapshot bt() {
        Snapshot s = new Snapshot();
        s.currentSource = 0;
        s.mcuState = 1;
        s.backcarState = 0;
        s.keyBtState = 0;
        s.keyBtA2dpState = 3;
        s.armCtrlIc = 1;
        s.maxTrebleTenorBass = 14;
        s.maxBalanceFader = 14;
        s.dspMaxEq = 6;
        return s;
    }

    private static Snapshot radio() {
        Snapshot s = bt();
        s.currentSource = 4;
        s.radioBand = 0;
        return s;
    }

    private static void refused(Verdict v, Code c) {
        assertFalse("deveria recusar: " + v.command, v.allowed);
        assertEquals(c, v.code);
        assertNotNull(v.reason);
        assertTrue(v.reason.length() > 3);
    }

    // ---- BT

    @Test public void btArgs0a3Aprovados() {
        for (int a = 0; a <= 3; a++) {
            NwdMediaGuard g = new NwdMediaGuard();
            Verdict v = g.check(Command.btPlayControl(a), bt(), T0);
            assertTrue("arg " + a, v.allowed);
            assertEquals("I", v.layout);
            assertEquals(23, v.command.tx);
            assertEquals(a, v.command.arg(0));
        }
    }

    @Test public void btArgsForaDe0a3Recusados() {
        NwdMediaGuard g = new NwdMediaGuard();
        for (int a : new int[] {-1, 4, 5, 99, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            refused(g.check(Command.btPlayControl(a), bt(), T0), Code.BAD_ARGS);
        }
        refused(g.check(Command.binder(NwdMediaGuard.DESC_BT, 23), bt(), T0), Code.BAD_ARGS);
        refused(g.check(Command.binder(NwdMediaGuard.DESC_BT, 23, 0, 1), bt(), T0), Code.BAD_ARGS);
    }

    @Test public void btOutrasTxRecusadas() {
        NwdMediaGuard g = new NwdMediaGuard();
        // 22/33 registrar callback, 0, 25, 1000 (13/14/15 discar/atender/desligar passaram a ser do ADR-013: testes abaixo)
        for (int tx : new int[] {0, 1, 22, 25, 33, 1000, -1}) {
            refused(g.check(Command.binder(NwdMediaGuard.DESC_BT, tx, 0), bt(), T0), Code.NOT_ALLOWED);
        }
    }

    @Test public void btTx24SoLeituraSemArgumentos() {
        NwdMediaGuard g = new NwdMediaGuard();
        Verdict v = g.check(Command.btIsMusicPlaying(), new Snapshot(), T0);
        assertTrue(v.allowed);
        assertEquals("", v.layout);
        refused(g.check(Command.binder(NwdMediaGuard.DESC_BT, 24, 1), new Snapshot(), T0 + 1000), Code.BAD_ARGS);
    }

    @Test public void btPrecondicoes() {
        NwdMediaGuard g = new NwdMediaGuard();
        Snapshot s = bt();
        s.currentSource = 4;
        refused(g.check(Command.btPlayControl(0), s, T0), Code.SOURCE_NOT_BT);
        s = bt();
        s.currentSource = 1;
        refused(g.check(Command.btPlayControl(0), s, T0), Code.SOURCE_NOT_BT);
        s = bt();
        s.mcuState = 0;
        refused(g.check(Command.btPlayControl(0), s, T0), Code.MCU_OFF);
        s = bt();
        s.backcarState = 1;
        refused(g.check(Command.btPlayControl(0), s, T0), Code.REVERSING);
        s = bt();
        s.keyBtState = 5;
        refused(g.check(Command.btPlayControl(0), s, T0), Code.IN_CALL);
        for (int a2dp : new int[] {0, 1, -1}) {
            s = bt();
            s.keyBtA2dpState = a2dp;
            refused(g.check(Command.btPlayControl(0), s, T0), Code.A2DP_NOT_READY);
        }
        // a2dp 2 (pausado) e 3 (tocando) valem; chamada entrando (3) ou saindo (4) não bloqueia (ADR: só key_bt_state==5)
        s = bt();
        s.keyBtA2dpState = 2;
        s.keyBtState = 3;
        assertTrue(g.check(Command.btPlayControl(0), s, T0).allowed);
    }

    @Test public void chaveAusenteRecusaInclusiveNasCondicoesDeDiferente() {
        String[] campos = {"currentSource", "mcuState", "backcarState", "keyBtState", "keyBtA2dpState"};
        for (String campo : campos) {
            NwdMediaGuard g = new NwdMediaGuard();
            Snapshot s = bt();
            switch (campo) {
                case "currentSource": s.currentSource = null; break;
                case "mcuState": s.mcuState = null; break;
                case "backcarState": s.backcarState = null; break;
                case "keyBtState": s.keyBtState = null; break;
                default: s.keyBtA2dpState = null;
            }
            refused(g.check(Command.btPlayControl(0), s, T0), Code.STATE_UNKNOWN);
        }
    }

    @Test public void btIntervaloMinimo300ms() {
        NwdMediaGuard g = new NwdMediaGuard();
        assertTrue(g.check(Command.btPlayControl(2), bt(), T0).allowed);
        refused(g.check(Command.btPlayControl(2), bt(), T0 + 299), Code.TOO_FAST);
        assertTrue(g.check(Command.btPlayControl(2), bt(), T0 + 300).allowed);
        // a recusa não renova o relógio
        refused(g.check(Command.btPlayControl(2), bt(), T0 + 599), Code.TOO_FAST);
        assertTrue(g.check(Command.btPlayControl(2), bt(), T0 + 600).allowed);
    }

    @Test public void descritoresNaoSeMisturam() {
        NwdMediaGuard g = new NwdMediaGuard();
        // tx 6 do SettingFeature com descritor do BT: recusado (no BT, tx 6 não está na lista)
        refused(g.check(Command.binder(NwdMediaGuard.DESC_BT, 6, 0, 5), bt(), T0), Code.NOT_ALLOWED);
        // tx 23 com descritor de ajustes/rádio: recusado
        refused(g.check(Command.binder(NwdMediaGuard.DESC_SETTING, 23, 0), bt(), T0), Code.NOT_ALLOWED);
        refused(g.check(Command.binder(NwdMediaGuard.DESC_RADIO, 23, 0), radio(), T0), Code.NOT_ALLOWED);
        // tx 24: BT = isBTMusicPlaying (leitura), mas no RadioFeature é registCallback e no SettingFeature é callback
        refused(g.check(Command.binder(NwdMediaGuard.DESC_RADIO, 24), radio(), T0), Code.NOT_ALLOWED);
        refused(g.check(Command.binder(NwdMediaGuard.DESC_SETTING, 24), bt(), T0), Code.NOT_ALLOWED);
        refused(g.check(Command.binder(NwdMediaGuard.DESC_SETTING, 22), bt(), T0), Code.NOT_ALLOWED);
        // descritores desconhecidos / parecidos
        for (String d : new String[] {"", "com.bt.BTFeature ", "com.nwd.kernel.aidl.IKernelFeature", "com.nwd.can.sdk.outer.adil.ICanRemote4OuterFeature",
                "com.bt.btfeature", "com.nwd.radio.service.RadioCallback", "com.nwd.setting.service.SettingCallback"}) {
            refused(g.check(Command.binder(d, 23, 0), bt(), T0), Code.NOT_ALLOWED);
        }
        refused(g.check(Command.binder(null, 23, 0), bt(), T0), Code.NOT_ALLOWED);
    }

    // ---- EQ

    @Test public void eqTiposPermitidosEValoresNaFaixa() {
        int[] tipos = {0, 1, 2, 5, 7, 12, 13, 17};
        for (int t : tipos) {
            NwdMediaGuard g = new NwdMediaGuard();
            Verdict v = g.check(Command.eqSetAudioParam(t, 0), bt(), T0);
            assertTrue("tipo " + t, v.allowed);
            assertEquals("II", v.layout);
            assertEquals(6, v.command.tx);
        }
        NwdMediaGuard g = new NwdMediaGuard();
        assertTrue(g.check(Command.eqSetAudioParam(0, 14), bt(), T0).allowed);
        refused(g.check(Command.eqSetAudioParam(0, 15), bt(), T0 + 1000), Code.OUT_OF_RANGE);
        refused(g.check(Command.eqSetAudioParam(0, -1), bt(), T0 + 2000), Code.OUT_OF_RANGE);
        refused(g.check(Command.eqSetAudioParam(13, 15), bt(), T0 + 3000), Code.OUT_OF_RANGE);
        refused(g.check(Command.eqSetAudioParam(5, 6), bt(), T0 + 4000), Code.OUT_OF_RANGE);
        assertTrue(g.check(Command.eqSetAudioParam(5, 5), bt(), T0 + 5000).allowed);
        refused(g.check(Command.eqSetAudioParam(17, 2), bt(), T0 + 6000), Code.OUT_OF_RANGE);
        assertTrue(g.check(Command.eqSetAudioParam(17, 1), bt(), T0 + 7000).allowed);
    }

    @Test public void eqTiposProibidos() {
        NwdMediaGuard g = new NwdMediaGuard();
        long t = T0;
        // 14 volume do sistema, 16 volume BT, 3/4/6/8/9/10/11/15/18..: fora da lista
        for (int tipo : new int[] {3, 4, 6, 8, 9, 10, 11, 14, 15, 16, 18, 19, 20, 100, -1, Integer.MAX_VALUE}) {
            refused(g.check(Command.eqSetAudioParam(tipo, 1), bt(), t += 1000), Code.NOT_ALLOWED);
        }
    }

    @Test public void eqComTxProibidasDoSettingFeature() {
        NwdMediaGuard g = new NwdMediaGuard();
        long t = T0;
        // 8 setGainParam, 10 setMute, 11 setSystemFeature, 28 requestOSFactoryReset, 33 amplificador, 39 shortMute,
        // 22/24 registCallback, 32 getter, 20/21 vídeo, 1/2 watchdog
        for (int tx : new int[] {1, 2, 3, 4, 5, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 32, 33, 34, 35, 36, 37, 38, 39, 40}) {
            refused(g.check(Command.binder(NwdMediaGuard.DESC_SETTING, tx, 0, 1), bt(), t += 1000), Code.NOT_ALLOWED);
        }
    }

    @Test public void tx7SoAceitaUmIntDaListaDeLeitura() {
        NwdMediaGuard g = new NwdMediaGuard();
        Snapshot s = bt();
        for (int type : new int[] {0, 1, 2, 5, 12, 13, 17}) {
            Command read = Command.binder(NwdMediaGuard.DESC_SETTING, 7, type);
            Verdict v = g.check(read, s, T0);
            assertTrue("tipo " + type, v.allowed);
            assertEquals("I", v.layout);
            assertEquals(read, v.command);
        }
        for (int type : new int[] {-1, 3, 7, 14, 16, 18, Integer.MAX_VALUE}) {
            refused(g.check(Command.binder(NwdMediaGuard.DESC_SETTING, 7, type), s, T0), Code.NOT_ALLOWED);
        }
        refused(g.check(Command.binder(NwdMediaGuard.DESC_SETTING, 7, 0, 1), s, T0), Code.BAD_ARGS);
        refused(g.check(Command.binder(NwdMediaGuard.DESC_SETTING, 7), s, T0), Code.BAD_ARGS);
        refused(g.check(Command.binderStr(NwdMediaGuard.DESC_SETTING, 7, "0"), s, T0), Code.BAD_ARGS);
    }

    @Test public void tx7RecusaReChamadaECentralEmEspera() {
        NwdMediaGuard g = new NwdMediaGuard();
        Command read = Command.binder(NwdMediaGuard.DESC_SETTING, 7, 0);
        Snapshot s = bt();
        s.backcarState = 1;
        refused(g.check(read, s, T0), Code.REVERSING);
        s.backcarState = 0;
        for (int state : new int[] {3, 4, 5}) {
            s.keyBtState = state;
            refused(g.check(read, s, T0), Code.IN_CALL);
        }
        s.keyBtState = 0;
        s.mcuState = 0;
        refused(g.check(read, s, T0), Code.MCU_OFF);
    }

    @Test public void tx7RecusaCadaEstadoObrigatorioNaoLido() {
        NwdMediaGuard g = new NwdMediaGuard();
        Command read = Command.binder(NwdMediaGuard.DESC_SETTING, 7, 0);
        Snapshot s = bt();
        s.mcuState = null;
        refused(g.check(read, s, T0), Code.STATE_UNKNOWN);
        s.mcuState = 1;
        s.backcarState = null;
        refused(g.check(read, s, T0), Code.STATE_UNKNOWN);
        s.backcarState = 0;
        s.keyBtState = null;
        refused(g.check(read, s, T0), Code.STATE_UNKNOWN);
    }

    @Test public void tx7NaoAlteraIntervaloDasEscritasEq() {
        NwdMediaGuard g = new NwdMediaGuard();
        Snapshot s = bt();
        Command read = Command.binder(NwdMediaGuard.DESC_SETTING, 7, 0);
        Command write = Command.eqSetAudioParam(0, 1);
        assertTrue(g.check(read, s, T0).allowed);
        assertTrue(g.check(write, s, T0).allowed);
        assertTrue(g.check(read, s, T0 + 50).allowed);
        refused(g.check(write, s, T0 + 99), Code.TOO_FAST);
        assertTrue(g.check(write, s, T0 + NwdMediaGuard.EQ_MIN_INTERVAL_MS).allowed);
    }

    @Test public void linkTx7RetornaErroParaRespostaCurtaSemLerInt() throws Exception {
        // O Parcel do runtime Android não está disponível nos testes JVM.
        Class<?> link = Class.forName("br.os308.shell.media.NwdMediaBinderLink");
        Method decode = link.getDeclaredMethod("readSettingInt", int.class, IntSupplier.class);
        decode.setAccessible(true);
        Class<?> result = decode.getReturnType();
        Field ok = result.getDeclaredField("ok");
        Field error = result.getDeclaredField("error");
        Field number = result.getDeclaredField("number");
        ok.setAccessible(true);
        error.setAccessible(true);
        number.setAccessible(true);
        IntSupplier mustNotRead = () -> { throw new AssertionError("resposta curta foi lida"); };
        for (int bytes = 0; bytes < 4; bytes++) {
            Object reply = decode.invoke(null, bytes, mustNotRead);
            assertFalse(ok.getBoolean(reply));
            assertTrue(((String) error.get(reply)).contains("resposta curta"));
        }
        Object reply = decode.invoke(null, 4, (IntSupplier) () -> -3);
        assertTrue(ok.getBoolean(reply));
        assertEquals(-3, number.getInt(reply));
    }

    @Test public void eqExigeArmCtrlIcIgualA1() {
        long t = T0;
        for (Integer ic : new Integer[] {null, 0, 2, -1, 11}) {
            NwdMediaGuard g = new NwdMediaGuard();
            Snapshot s = bt();
            s.armCtrlIc = ic;
            refused(g.check(Command.eqSetAudioParam(0, 1), s, t += 1000), Code.ARM_IC);
            refused(g.check(Command.eqSetDsp(11, 1), s, t += 1000), Code.ARM_IC);
        }
    }

    @Test public void eqFaixaNaoLidaRecusa() {
        NwdMediaGuard g = new NwdMediaGuard();
        Snapshot s = bt();
        s.maxTrebleTenorBass = null;
        refused(g.check(Command.eqSetAudioParam(0, 1), s, T0), Code.RANGE_UNKNOWN);
        refused(g.check(Command.eqSetAudioParam(7, 1), s, T0 + 1000), Code.RANGE_UNKNOWN);
        assertTrue(g.check(Command.eqSetAudioParam(13, 1), s, T0 + 2000).allowed);   // balanço usa outra chave
        s = bt();
        s.maxBalanceFader = 0;
        refused(g.check(Command.eqSetAudioParam(12, 1), s, T0 + 3000), Code.RANGE_UNKNOWN);
        s = bt();
        s.maxTrebleTenorBass = 1000;   // absurdo
        refused(g.check(Command.eqSetAudioParam(0, 1), s, T0 + 4000), Code.RANGE_UNKNOWN);
        // presets e loudness têm faixa própria, independente de mcu_max_*
        s = bt();
        s.maxTrebleTenorBass = null;
        s.maxBalanceFader = null;
        assertTrue(g.check(Command.eqSetAudioParam(5, 3), s, T0 + 5000).allowed);
        assertTrue(g.check(Command.eqSetAudioParam(17, 1), s, T0 + 6000).allowed);
    }

    @Test public void eqDspSoBandas11a20ComBytesNaFaixa() {
        NwdMediaGuard g = new NwdMediaGuard();
        long t = T0;
        for (int b = 11; b <= 20; b++) {
            Verdict v = g.check(Command.eqSetDsp(b, 6), bt(), t += 1000);
            assertTrue("banda " + b, v.allowed);
            assertEquals("BB", v.layout);
            assertEquals(31, v.command.tx);
        }
        // setDspAudio(4, 1) é o reset da própria NWD (CommonAudioEffectFragment.java:382), mas fora de 11..20
        refused(g.check(Command.eqSetDsp(4, 1), bt(), t += 1000), Code.NOT_ALLOWED);
        for (int b : new int[] {0, 10, 21, 255, 256, 267, -1}) refused(g.check(Command.eqSetDsp(b, 1), bt(), t += 1000), Code.NOT_ALLOWED);
        refused(g.check(Command.eqSetDsp(11, 7), bt(), t += 1000), Code.OUT_OF_RANGE);
        // 300 vira 44 se fosse cast direto para byte: precisa ser checado como int
        refused(g.check(Command.eqSetDsp(11, 300), bt(), t += 1000), Code.OUT_OF_RANGE);
        refused(g.check(Command.eqSetDsp(11, 256), bt(), t += 1000), Code.OUT_OF_RANGE);
        refused(g.check(Command.eqSetDsp(11, -1), bt(), t += 1000), Code.OUT_OF_RANGE);
        Snapshot s = bt();
        s.dspMaxEq = null;   // "null" na central (audio_probe.json): sem faixa lida, recusa
        refused(g.check(Command.eqSetDsp(11, 1), s, t += 1000), Code.RANGE_UNKNOWN);
    }

    @Test public void eqArgumentosComTamanhoErrado() {
        NwdMediaGuard g = new NwdMediaGuard();
        long t = T0;
        refused(g.check(Command.binder(NwdMediaGuard.DESC_SETTING, 6, 0), bt(), t += 1000), Code.BAD_ARGS);
        refused(g.check(Command.binder(NwdMediaGuard.DESC_SETTING, 6, 0, 1, 2), bt(), t += 1000), Code.BAD_ARGS);
        refused(g.check(Command.binder(NwdMediaGuard.DESC_SETTING, 31), bt(), t += 1000), Code.BAD_ARGS);
    }

    @Test public void eqIntervaloMinimo() {
        NwdMediaGuard g = new NwdMediaGuard();
        assertTrue(g.check(Command.eqSetAudioParam(0, 1), bt(), T0).allowed);
        refused(g.check(Command.eqSetAudioParam(0, 2), bt(), T0 + 50), Code.TOO_FAST);
        assertTrue(g.check(Command.eqSetAudioParam(0, 2), bt(), T0 + NwdMediaGuard.EQ_MIN_INTERVAL_MS).allowed);
    }

    // ---- Rádio

    @Test public void radioBinderSoComFonte4() {
        long t = T0;
        for (int src : new int[] {0, 1, 2, 3, 5, 8}) {
            NwdMediaGuard g = new NwdMediaGuard();
            Snapshot s = radio();
            s.currentSource = src;
            refused(g.check(Command.radioSeek(true), s, t += 1000), Code.SOURCE_NOT_RADIO);
            refused(g.check(Command.radioChangeBand(), s, t += 1000), Code.SOURCE_NOT_RADIO);
        }
        NwdMediaGuard g = new NwdMediaGuard();
        Snapshot s = radio();
        s.currentSource = null;
        refused(g.check(Command.radioSeek(true), s, t += 1000), Code.STATE_UNKNOWN);
    }

    @Test public void radioTxPermitidasELayout() {
        NwdMediaGuard g = new NwdMediaGuard();
        long t = T0;
        for (boolean up : new boolean[] {true, false}) {
            Verdict a = g.check(Command.radioSeek(up), radio(), t += 1000);
            assertTrue(a.allowed);
            assertEquals("I", a.layout);
            assertEquals(3, a.command.tx);
            assertEquals(up ? 1 : 0, a.command.arg(0));
            assertEquals(4, g.check(Command.radioSearch(up), radio(), t += 1000).command.tx);
            assertEquals(26, g.check(Command.radioPrefab(up), radio(), t += 1000).command.tx);
        }
        Verdict b = g.check(Command.radioChangeBand(), radio(), t += 1000);
        assertTrue(b.allowed);
        assertEquals("", b.layout);
        assertEquals(5, b.command.tx);
    }

    @Test public void radioTxProibidas() {
        NwdMediaGuard g = new NwdMediaGuard();
        long t = T0;
        // 1 setCurrentFrequency, 2 getCurrentFrequency, 6 AMS, 7 INTRO, 20 saveCurrentFrequency, 21 getPrefabFrequency,
        // 24 registCallback (dispara InitFM -> quadro MCU), 25 unRegistCallback, 27 sendRadioCommand
        for (int tx : new int[] {0, 1, 2, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 27, 28, 29, 30, 31, 99}) {
            refused(g.check(Command.binder(NwdMediaGuard.DESC_RADIO, tx, 1), radio(), t += 1000), Code.NOT_ALLOWED);
            refused(g.check(Command.binder(NwdMediaGuard.DESC_RADIO, tx), radio(), t += 1000), Code.NOT_ALLOWED);
        }
    }

    @Test public void radioArgumentosInvalidos() {
        NwdMediaGuard g = new NwdMediaGuard();
        long t = T0;
        for (int tx : new int[] {3, 4, 26}) {
            refused(g.check(Command.binder(NwdMediaGuard.DESC_RADIO, tx), radio(), t += 1000), Code.BAD_ARGS);
            refused(g.check(Command.binder(NwdMediaGuard.DESC_RADIO, tx, 2), radio(), t += 1000), Code.BAD_ARGS);
            refused(g.check(Command.binder(NwdMediaGuard.DESC_RADIO, tx, -1), radio(), t += 1000), Code.BAD_ARGS);
            refused(g.check(Command.binder(NwdMediaGuard.DESC_RADIO, tx, 1, 1), radio(), t += 1000), Code.BAD_ARGS);
        }
        refused(g.check(Command.binder(NwdMediaGuard.DESC_RADIO, 5, 1), radio(), t += 1000), Code.BAD_ARGS);
    }

    @Test public void radioIntervalo400ms() {
        NwdMediaGuard g = new NwdMediaGuard();
        assertTrue(g.check(Command.radioSeek(true), radio(), T0).allowed);
        refused(g.check(Command.radioSeek(true), radio(), T0 + 399), Code.TOO_FAST);
        assertTrue(g.check(Command.radioSeek(true), radio(), T0 + 400).allowed);
    }

    @Test public void broadcastPedidoDeFrequenciaSemExtras() {
        NwdMediaGuard g = new NwdMediaGuard();
        Verdict v = g.check(Command.radioRequestFrequency(), radio(), T0);
        assertTrue(v.allowed);
        assertEquals(NwdMediaGuard.Kind.BROADCAST, v.command.kind);
        assertEquals("com.nwd.action.radiowidget_request_frequence", v.command.target);
        assertEquals(0, v.command.argCount());
        refused(g.check(Command.broadcast(NwdMediaGuard.ACTION_RADIO_REQUEST_FREQ, 1), radio(), T0 + 1000), Code.BAD_ARGS);
        Snapshot s = radio();
        s.currentSource = 0;
        refused(g.check(Command.radioRequestFrequency(), s, T0 + 2000), Code.SOURCE_NOT_RADIO);
    }

    @Test public void broadcastSintoniaFaixaFmEBanda() {
        NwdMediaGuard g = new NwdMediaGuard();
        long t = T0;
        for (int f : new int[] {8750, 9810, 10230, 10800}) {
            Verdict v = g.check(Command.radioSetFrequency(f), radio(), t += 1000);
            assertTrue("f=" + f, v.allowed);
            assertEquals("com.nwd.action.ACTION_SET_RADIO_FREQUENCE", v.command.target);
            assertEquals(f, v.command.arg(0));
        }
        for (int f : new int[] {0, 8749, 10801, 87500, -1, 531, 1710, Integer.MAX_VALUE}) {
            refused(g.check(Command.radioSetFrequency(f), radio(), t += 1000), Code.OUT_OF_RANGE);
        }
        refused(g.check(Command.binder(NwdMediaGuard.DESC_RADIO, 1, 9810, 0, 0), radio(), t += 1000), Code.NOT_ALLOWED);
        refused(g.check(Command.broadcast(NwdMediaGuard.ACTION_RADIO_SET_FREQ), radio(), t += 1000), Code.BAD_ARGS);
        refused(g.check(Command.broadcast(NwdMediaGuard.ACTION_RADIO_SET_FREQ, 9810, 1), radio(), t += 1000), Code.BAD_ARGS);
        // banda: AM (3..5) ou desconhecida recusa; fora da fonte 4 recusa
        for (Integer band : new Integer[] {null, 3, 4, 5, -1, 9}) {
            Snapshot s = radio();
            s.radioBand = band;
            refused(g.check(Command.radioSetFrequency(9810), s, t += 1000), Code.BAND_NOT_FM);
        }
        for (int band = 0; band <= 2; band++) {
            Snapshot s = radio();
            s.radioBand = band;
            assertTrue(g.check(Command.radioSetFrequency(9810), s, t += 1000).allowed);
        }
        Snapshot s = radio();
        s.currentSource = 0;
        refused(g.check(Command.radioSetFrequency(9810), s, t += 1000), Code.SOURCE_NOT_RADIO);
    }

    // ---- ADR-013: Bluetooth próprio

    @Test public void btLeiturasDeEstadoSaoLivres() {
        NwdMediaGuard g = new NwdMediaGuard();
        assertTrue(g.check(Command.btConnectedDevice(), new Snapshot(), T0).allowed);
        assertTrue(g.check(Command.btIsHfpConnected(), new Snapshot(), T0).allowed);
        assertTrue(g.check(Command.btCallState(), new Snapshot(), T0).allowed);
        assertEquals("", g.check(Command.btConnectedDevice(), new Snapshot(), T0).layout);
        refused(g.check(Command.binder(NwdMediaGuard.DESC_BT, 38, 1), new Snapshot(), T0), Code.BAD_ARGS);
    }

    @Test public void btConectarExigeMacValidoEForaDeChamada() {
        NwdMediaGuard g = new NwdMediaGuard();
        Verdict v = g.check(Command.btConnect("1CA135698DC5"), bt(), T0);   // forma da NWD (BtAddr.canonical)
        assertTrue(v.allowed);
        assertEquals("D", v.layout);
        assertFalse(v.reason.contains("1CA1"));                          // MAC mascarado no rótulo
        refused(g.check(Command.btConnect("1C:A1:35:69:8D:C5"), bt(), T0 + 1000), Code.BAD_ARGS);   // o controle canoniza antes
        refused(g.check(Command.btConnect("xx"), bt(), T0 + 2000), Code.BAD_ARGS);
        refused(g.check(Command.btConnect(null), bt(), T0 + 3000), Code.BAD_ARGS);
        Snapshot call = bt(); call.keyBtState = 5;
        refused(g.check(Command.btConnect("1CA135698DC5"), call, T0 + 4000), Code.IN_CALL);
        refused(g.check(Command.btDisconnect(), call, T0 + 5000), Code.IN_CALL);
        assertTrue(g.check(Command.btDisconnect(), bt(), T0 + 6000).allowed);
    }

    @Test public void btDiscarSoNumeroValidoEAtenderDesligarSoEmChamada() {
        NwdMediaGuard g = new NwdMediaGuard();
        Verdict v = g.check(Command.btDial("+5511999998888"), bt(), T0);
        assertTrue(v.allowed);
        assertEquals("S", v.layout);
        refused(g.check(Command.btDial("11 9999"), bt(), T0 + 1000), Code.BAD_ARGS);
        refused(g.check(Command.btDial("abc"), bt(), T0 + 2000), Code.BAD_ARGS);
        refused(g.check(Command.btDial("123456789012345678901"), bt(), T0 + 3000), Code.BAD_ARGS);
        refused(g.check(Command.btAnswer(), bt(), T0 + 4000), Code.BAD_ARGS);
        refused(g.check(Command.btHangup(), bt(), T0 + 5000), Code.BAD_ARGS);
        Snapshot call = bt(); call.keyBtState = 4;
        assertTrue(g.check(Command.btAnswer(), call, T0 + 6000).allowed);
        assertTrue(g.check(Command.btHangup(), call, T0 + 7000).allowed);
        refused(g.check(Command.btDial("190"), call, T0 + 8000), Code.IN_CALL);
    }

    @Test public void btAcoesRespeitamEsperaIntervaloEListaFechada() {
        NwdMediaGuard g = new NwdMediaGuard();
        Snapshot off = bt(); off.mcuState = 0;
        refused(g.check(Command.btDisconnect(), off, T0), Code.MCU_OFF);
        refused(g.check(Command.btDisconnect(), new Snapshot(), T0 + 1000), Code.STATE_UNKNOWN);
        assertTrue(g.check(Command.btDisconnect(), bt(), T0 + 2000).allowed);
        refused(g.check(Command.btDisconnect(), bt(), T0 + 2100), Code.TOO_FAST);
        for (int tx : new int[] {7, 10, 26, 31, 32, 33, 40, 47, 51}) {   // busca, PBAP, pareamento, SPP: fora
            refused(g.check(Command.binder(NwdMediaGuard.DESC_BT, tx), bt(), T0 + 10000 + tx * 1000), Code.NOT_ALLOWED);
        }
        refused(g.check(Command.binderStr(NwdMediaGuard.DESC_BT, 23, "x"), bt(), T0 + 90000), Code.BAD_ARGS);
    }

    // ---- ADR-009: troca de fonte (só 0 Android/BT e 4 rádio)

    @Test public void trocaDeFonteParaRadioEDeVoltaSaoPermitidas() {
        NwdMediaGuard g = new NwdMediaGuard();
        assertTrue(g.check(Command.changeSource(4), bt(), T0).allowed);
        assertTrue(g.check(Command.changeSource(0), radio(), T0 + 5000).allowed);
    }

    // ---- Música BT pelo BTManager da NWD (campo 2026-12-01): fonte 0 + tirar mudo + tocar

    @Test public void musicaBtPermitidaDoRadioETambemNaFonteBt() {
        NwdMediaGuard g = new NwdMediaGuard();
        assertTrue(g.check(Command.btMusicPlay(), radio(), T0).allowed);
        assertTrue("na fonte 0 o A2DP pode estar mudo: repetir é permitido", g.check(Command.btMusicPlay(), bt(), T0 + 3000).allowed);
        refused(g.check(Command.btMusicPlay(), bt(), T0 + 3100), Code.TOO_FAST);
    }

    @Test public void musicaBtSoAceitaTocar() {
        NwdMediaGuard g = new NwdMediaGuard();
        refused(g.check(Command.broadcast(NwdMediaGuard.ACTION_A2DP_CONTROL, 1), bt(), T0), Code.NOT_ALLOWED);
        refused(g.check(Command.broadcast(NwdMediaGuard.ACTION_A2DP_CONTROL), bt(), T0), Code.NOT_ALLOWED);
    }

    @Test public void trocaDeFonteRecusaDestinoForaDaListaEFonteAtual() {
        NwdMediaGuard g = new NwdMediaGuard();
        refused(g.check(Command.changeSource(1), bt(), T0), Code.NOT_ALLOWED);
        refused(g.check(Command.changeSource(0), bt(), T0 + 3000), Code.BAD_ARGS);
        refused(g.check(Command.broadcast(NwdMediaGuard.ACTION_SOURCE), bt(), T0 + 6000), Code.BAD_ARGS);
    }

    @Test public void trocaDeFonteRecusaReChamadaEsperaEEstadoDesconhecido() {
        NwdMediaGuard g = new NwdMediaGuard();
        Snapshot re = bt(); re.backcarState = 1;
        refused(g.check(Command.changeSource(4), re, T0), Code.REVERSING);
        Snapshot call = bt(); call.keyBtState = 5;
        refused(g.check(Command.changeSource(4), call, T0 + 3000), Code.IN_CALL);
        Snapshot off = bt(); off.mcuState = 0;
        refused(g.check(Command.changeSource(4), off, T0 + 6000), Code.MCU_OFF);
        refused(g.check(Command.changeSource(4), new Snapshot(), T0 + 9000), Code.STATE_UNKNOWN);
    }

    @Test public void trocaDeFonteTemIntervaloMinimo() {
        NwdMediaGuard g = new NwdMediaGuard();
        assertTrue(g.check(Command.changeSource(4), bt(), T0).allowed);
        refused(g.check(Command.changeSource(0), radio(), T0 + 500), Code.TOO_FAST);
    }

    @Test public void broadcastsProibidosDeTrocaDeFonteTeclasEVolume() {
        NwdMediaGuard g = new NwdMediaGuard();
        long t = T0;
        String[] acoes = {
                "com.nwd.action.ACTION_APP_IN_OUT", "com.nwd.ACTION_A2DP_CONTROL_COMMAND",
                "com.nwd.action.ACTION_KEY_VALUE", "com.nwd.action.ACTION_TEST_KEY", "com.nwd.action.EMU_SEND_DATA_TO_MCU",
                "com.nwd.action.ACTION_CHANGE_SOURCE", "com.nwd.ACTION_REQUEST_SHORT_MUTE", "com.nwd.bluetooth.hfp.operation",
                "com.nwd.ACTION_PLAY_BTMUSIC_CMD", "com.nwd.action.ACTION_SEND_RADIO_FREQUENCE_NEW", "android.intent.action.MEDIA_BUTTON",
                "com.nwd.action.ACTION_SET_RADIO_FREQUENCE ", "", "com.nwd.action.radiowidget_request_frequence2"};
        for (String a : acoes) {
            refused(g.check(Command.broadcast(a, 1), radio(), t += 1000), Code.NOT_ALLOWED);
            refused(g.check(Command.broadcast(a), radio(), t += 1000), Code.NOT_ALLOWED);
        }
        refused(g.check(Command.broadcast(null), radio(), t += 1000), Code.NOT_ALLOWED);
    }

    // ---- gerais

    @Test public void padraoERecusar() {
        NwdMediaGuard g = new NwdMediaGuard();
        refused(g.check(null, bt(), T0), Code.NOT_ALLOWED);
        refused(g.check(Command.btPlayControl(0), null, T0), Code.NOT_ALLOWED);
    }

    @Test public void recusaNaoConsomeIntervalo() {
        NwdMediaGuard g = new NwdMediaGuard();
        Snapshot ruim = bt();
        ruim.currentSource = 4;
        refused(g.check(Command.btPlayControl(0), ruim, T0), Code.SOURCE_NOT_BT);
        assertTrue(g.check(Command.btPlayControl(0), bt(), T0 + 1).allowed);
    }

    @Test public void familiasTemRelogiosIndependentes() {
        NwdMediaGuard g = new NwdMediaGuard();
        Snapshot s = bt();
        s.currentSource = 0;
        assertTrue(g.check(Command.btPlayControl(0), s, T0).allowed);
        assertTrue(g.check(Command.eqSetAudioParam(0, 1), s, T0 + 1).allowed);
        s.currentSource = 4;
        s.radioBand = 1;
        assertTrue(g.check(Command.radioSeek(true), s, T0 + 2).allowed);
        assertTrue(g.check(Command.radioRequestFrequency(), s, T0 + 3).allowed);
    }

    @Test public void comandoEImutavelECopiaArgumentos() {
        int[] a = {2};
        Command c = Command.binder(NwdMediaGuard.DESC_BT, 23, a);
        a[0] = 99;
        assertEquals(2, c.arg(0));
        c.args()[0] = 77;
        assertEquals(2, c.arg(0));
    }

    @Test public void descritoresEConstantesConfirmadosNoJadx() {
        assertEquals("com.bt.BTFeature", NwdMediaGuard.DESC_BT);                                   // BTFeature.java:16
        assertEquals("com.nwd.setting.service.SettingFeature", NwdMediaGuard.DESC_SETTING);        // SettingFeature.java:90
        assertEquals("com.nwd.radio.service.RadioFeature", NwdMediaGuard.DESC_RADIO);              // RadioFeature.java:74
        assertEquals("extra_radio_frequence", NwdMediaGuard.EXTRA_RADIO_FREQ);                     // RadioConstant.java:16
    }
}
