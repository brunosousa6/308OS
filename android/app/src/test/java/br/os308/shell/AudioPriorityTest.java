package br.os308.shell;

import static org.junit.Assert.assertEquals;

import br.os308.shell.audio.AudioPriority;
import br.os308.shell.audio.AudioPriority.Action;

import org.junit.Test;

public class AudioPriorityTest {
    @Test public void midiaTocaSemOutrasFontes() {
        assertEquals(Action.PLAY, new AudioPriority().mediaAction());
    }

    @Test public void promptDeNavegacaoAbaixaEVoltaNoGain() {
        AudioPriority p = new AudioPriority();
        p.onFocusChange(AudioPriority.FOCUS_LOSS_TRANSIENT_CAN_DUCK);
        assertEquals(Action.DUCK, p.mediaAction());
        p.onFocusChange(AudioPriority.FOCUS_GAIN);
        assertEquals(Action.PLAY, p.mediaAction());
    }

    @Test public void telefoneVenceNavegacaoEMidia() {
        AudioPriority p = new AudioPriority();
        p.onFocusChange(AudioPriority.FOCUS_LOSS_TRANSIENT_CAN_DUCK);
        p.setPhoneActive(true);
        assertEquals(Action.PAUSE, p.mediaAction());
        assertEquals(Action.DUCK, p.navAction());   // navegação abaixa sob o telefone
        p.setPhoneActive(false);
        assertEquals(Action.DUCK, p.mediaAction());   // volta ao estado da navegação, não direto a PLAY
        p.onFocusChange(AudioPriority.FOCUS_GAIN);
        assertEquals(Action.PLAY, p.mediaAction());
        assertEquals(Action.PLAY, p.navAction());
    }

    @Test public void perdaTransitoriaPausaERetoma() {
        AudioPriority p = new AudioPriority();
        p.onFocusChange(AudioPriority.FOCUS_LOSS_TRANSIENT);
        assertEquals(Action.PAUSE, p.mediaAction());
        p.onFocusChange(AudioPriority.FOCUS_GAIN);
        assertEquals(Action.PLAY, p.mediaAction());
    }

    @Test public void perdaPermanenteSoSaiComNovoPedido() {
        AudioPriority p = new AudioPriority();
        p.onFocusChange(AudioPriority.FOCUS_LOSS);
        assertEquals(Action.PAUSE, p.mediaAction());
        p.onFocusChange(AudioPriority.FOCUS_GAIN);   // ganho tardio não retoma sozinho
        assertEquals(Action.PAUSE, p.mediaAction());
        p.onFocusRegained();
        assertEquals(Action.PLAY, p.mediaAction());
    }

    @Test public void ganhoPorFonteLimitado() {
        assertEquals(0.8f, AudioPriority.gain(Action.PLAY, 80, 30), 1e-6f);
        assertEquals(0.24f, AudioPriority.gain(Action.DUCK, 80, 30), 1e-6f);
        assertEquals(0f, AudioPriority.gain(Action.PAUSE, 80, 30), 0f);
        assertEquals(1f, AudioPriority.gain(Action.PLAY, 500, 30), 0f);
        assertEquals(0f, AudioPriority.gain(Action.DUCK, 80, -5), 0f);
    }

    @Test public void volumePorFontePersistidoEClampado() {
        Onda4aTestStore kv = new Onda4aTestStore();
        assertEquals(AudioPriority.DEFAULT_MEDIA_VOL, AudioPriority.mediaVolume(kv));
        assertEquals(AudioPriority.DEFAULT_DUCK_PCT, AudioPriority.duckPercent(kv));
        AudioPriority.setMediaVolume(kv, 55);
        AudioPriority.setDuckPercent(kv, 120);
        assertEquals(55, AudioPriority.mediaVolume(kv));
        assertEquals(100, AudioPriority.duckPercent(kv));
        kv.putInt(AudioPriority.KEY_MEDIA_VOL, -9);
        assertEquals(0, AudioPriority.mediaVolume(kv));
    }
}
