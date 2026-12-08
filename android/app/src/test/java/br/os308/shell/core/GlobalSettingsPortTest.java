package br.os308.shell.core;

import static org.junit.Assert.*;

import org.junit.Test;

public class GlobalSettingsPortTest {
    private static final class Spy implements GlobalSettingsPort {
        int calls;
        @Override public void setWifi(boolean on) { calls++; }
        @Override public void setBluetooth(boolean on) { calls++; }
        @Override public void setMusicVolume(int v) { calls++; }
        @Override public void setBrightness(int v) { calls++; }
    }

    private static void pressAll(GlobalSettingsPort p) {
        p.setWifi(false); p.setWifi(true); p.setBluetooth(false); p.setMusicVolume(3); p.setBrightness(20);
    }

    @Test public void evalPressingControlsNeverReachesSystem() {
        Spy spy = new Spy();
        GlobalSettingsPort.Gated g = new GlobalSettingsPort.Gated(spy, GlobalSettingsPort.allowed(false));   // Eval: IS_LAUNCHER=false
        pressAll(g);
        assertFalse(g.allowed());
        assertEquals("nenhuma chamada a Wi-Fi/BT/volume/brilho na Eval", 0, spy.calls);
        assertTrue(GlobalSettingsPort.EVAL_REASON.contains("Eval"));
    }

    @Test public void launcherKeepsCurrentBehavior() {
        Spy spy = new Spy();
        GlobalSettingsPort.Gated g = new GlobalSettingsPort.Gated(spy, GlobalSettingsPort.allowed(true));
        pressAll(g);
        assertTrue(g.allowed());
        assertEquals(5, spy.calls);
    }

    @Test public void evalNeverSelectsGlobalSession0EvenWithExperimentalPref() {
        // Eval (IS_LAUNCHER=false): sem sessão própria, mesmo com a preferência experimental ligada, o EQ fica indisponível
        br.os308.shell.audio.AudioPolicy.EqMode m = br.os308.shell.audio.AudioPolicy.eqMode(
                br.os308.shell.audio.AudioPolicy.NO_SESSION, true, GlobalSettingsPort.allowed(false));
        assertEquals(br.os308.shell.audio.AudioPolicy.EqMode.NO_OWN_SESSION, m);
        assertFalse(br.os308.shell.audio.AudioPolicy.eqAvailable(m));
        assertEquals(br.os308.shell.audio.AudioPolicy.NO_SESSION,
                br.os308.shell.audio.AudioPolicy.targetSession(m, br.os308.shell.audio.AudioPolicy.NO_SESSION));
        // Launcher preserva o comportamento atual
        assertEquals(br.os308.shell.audio.AudioPolicy.EqMode.EXPERIMENTAL_GLOBAL, br.os308.shell.audio.AudioPolicy.eqMode(
                br.os308.shell.audio.AudioPolicy.NO_SESSION, true, GlobalSettingsPort.allowed(true)));
        // sessão própria vale nas duas variantes
        assertEquals(br.os308.shell.audio.AudioPolicy.EqMode.OWN_SESSION, br.os308.shell.audio.AudioPolicy.eqMode(77, true, false));
    }
}
