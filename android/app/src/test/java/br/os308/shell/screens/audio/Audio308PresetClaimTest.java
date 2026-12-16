package br.os308.shell.screens.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import br.os308.shell.media.NwdEqBaseline;
import br.os308.shell.media.NwdMediaGuard.Command;

import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

public class Audio308PresetClaimTest {
    private static Audio308ViewModel.Model model(boolean callActive) {
        Audio308ViewModel.Inputs in = new Audio308ViewModel.Inputs();
        in.callActive = callActive;
        in.reverseActive = false;
        return Audio308ViewModel.build(in);
    }

    @Test public void ajusteDeTomPedePersonalizadoComUmUnicoComando() {
        for (int type : new int[] {2, 0}) {
            Audio308ViewModel.ManualNativeEdit edit =
                    Audio308ViewModel.planManualNativeEdit(Audio308Presets.VOZ, model(false), type, 10);
            assertEquals("Personalizado", edit.preset);
            assertEquals(6, edit.command.tx);
            assertEquals(type, edit.command.arg(0));
            assertEquals(10, edit.command.arg(1));
        }
    }

    @Test public void ajusteBloqueadoMantemPresetEOutroAjusteAceitoPersonaliza() {
        Audio308ViewModel.ManualNativeEdit blocked =
                Audio308ViewModel.planManualNativeEdit(Audio308Presets.VOZ, model(true), 2, 10);
        assertEquals(Audio308Presets.VOZ, blocked.preset);
        assertNull(blocked.command);

        Audio308ViewModel.ManualNativeEdit balance =
                Audio308ViewModel.planManualNativeEdit(Audio308Presets.VOZ, model(false), 13, 8);
        assertEquals("Personalizado", balance.preset);
        assertEquals(13, balance.command.arg(0));
    }

    @Test public void reaplicarPresetRestauraGravesESalvarPreservaAjusteManual() {
        Audio308ViewModel.Model model = model(false);
        String factory = Audio308Presets.VOZ;
        Audio308ViewModel.ManualNativeEdit edit = Audio308ViewModel.planManualNativeEdit(factory, model, 2, 10);
        Command command = edit.command;

        // Leitura simulada após o comando de tom documentado no NWD.
        NwdEqBaseline reflected = new NwdEqBaseline();
        reflected.eq = 0;
        reflected.bass = command.arg(1);
        reflected.treble = 8;
        reflected.loudness = 0;

        AudioProfileStore store = new AudioProfileStore(new MemoryStorage(), "FW");
        AudioProfileStore.Result result = store.saveNative(reflected, 1000);
        assertTrue(result.message, result.ok);

        Audio308ViewModel.PresetPlan restore =
                Audio308ViewModel.planPreset(factory, model, 14, reflected, null, null, null);
        assertEquals(1, restore.nativeSends.size());
        assertEquals(2, restore.nativeSends.get(0)[0]);
        assertEquals(6, restore.nativeSends.get(0)[1]);

        NwdEqBaseline saved = store.loadNative().value;
        assertEquals(Integer.valueOf(0), saved.eq);
        assertEquals(Integer.valueOf(10), saved.bass);
        assertEquals(Integer.valueOf(8), saved.treble);
    }

    private static final class MemoryStorage implements AudioProfileStore.Storage {
        private final Map<String, String> values = new HashMap<>();

        @Override public String get(String key) { return values.get(key); }
        @Override public boolean put(String key, String value) { values.put(key, value); return true; }
        @Override public void remove(String key) { values.remove(key); }
    }
}
