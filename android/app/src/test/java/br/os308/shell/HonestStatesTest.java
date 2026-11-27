package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.audio.AudioPolicy;
import br.os308.shell.media.MediaState;
import br.os308.shell.vehicle.DataHealth;
import br.os308.shell.vehicle.VehicleSnapshot;

/** E6: estados honestos de telemetria (fonte muda), mídia (sem sessão) e áudio (política de sessão / NWD indisponível). */
public class HonestStatesTest {

    @Test
    public void fonteSemRespostaViraSemDadosEnaoUltimoValor() {
        VehicleSnapshot s = VehicleSnapshot.noData("obd2", false, 5000);
        assertNull(s.speedKmh);
        assertNull(s.rpm);
        assertNull(s.coolantTempC);
        assertFalse(s.simulated);                              // não promove a simulado nem a real
        assertEquals("obd2", s.source);
        assertTrue(s.noData.contains(VehicleSnapshot.ALL_SIGNALS));
        assertTrue(DataHealth.describe(s).startsWith("SEM DADOS do veículo"));
        VehicleSnapshot sim = VehicleSnapshot.noData("simulated", true, 5000);
        assertTrue(sim.simulated);
    }

    @Test
    public void midiaSemSessaoMostraSemMidiaComMotivo() {
        assertEquals(MediaState.Kind.NO_ACCESS, MediaState.of(false, false));
        assertEquals(MediaState.Kind.NO_SESSION, MediaState.of(true, false));
        assertEquals(MediaState.Kind.ACTIVE, MediaState.of(true, true));
        assertEquals("Sem mídia", MediaState.title(MediaState.Kind.NO_SESSION, null));
        assertEquals("Sem mídia", MediaState.title(MediaState.Kind.NO_ACCESS, "faixa velha"));   // nunca mostra faixa sem sessão
        assertEquals("Nada tocando", MediaState.title(MediaState.Kind.ACTIVE, null));
        assertEquals("Faixa", MediaState.title(MediaState.Kind.ACTIVE, "Faixa"));
        assertTrue(MediaState.reason(MediaState.Kind.NO_ACCESS).contains("notificações"));
        assertTrue(MediaState.reason(MediaState.Kind.NO_SESSION).contains("sessão de mídia"));
        assertEquals("", MediaState.reason(MediaState.Kind.ACTIVE));
    }

    @Test
    public void eqSoPorSessaoPropriaESessaoGlobalExperimentalDesligadaPorPadrao() {
        // sem sessão própria e experimental desligado (padrão): indisponível, nenhuma sessão-alvo
        AudioPolicy.EqMode m = AudioPolicy.eqMode(AudioPolicy.NO_SESSION, false);
        assertEquals(AudioPolicy.EqMode.NO_OWN_SESSION, m);
        assertFalse(AudioPolicy.eqAvailable(m));
        assertEquals(AudioPolicy.NO_SESSION, AudioPolicy.targetSession(m, AudioPolicy.NO_SESSION));
        assertTrue(AudioPolicy.eqStatus(m).startsWith("EQ INDISPONÍVEL"));
        // sessão própria: usa o ID dela (nunca 0)
        m = AudioPolicy.eqMode(77, false);
        assertEquals(AudioPolicy.EqMode.OWN_SESSION, m);
        assertEquals(77, AudioPolicy.targetSession(m, 77));
        m = AudioPolicy.eqMode(77, true);                      // sessão própria vence o experimental
        assertEquals(AudioPolicy.EqMode.OWN_SESSION, m);
        // experimental: só aqui a sessão global 0 é usada, e marcado como EXPERIMENTAL
        m = AudioPolicy.eqMode(AudioPolicy.NO_SESSION, true);
        assertEquals(AudioPolicy.EqMode.EXPERIMENTAL_GLOBAL, m);
        assertEquals(AudioPolicy.GLOBAL_SESSION, AudioPolicy.targetSession(m, AudioPolicy.NO_SESSION));
        assertTrue(AudioPolicy.eqStatus(m).startsWith("EXPERIMENTAL"));
        assertEquals(AudioPolicy.EqMode.NO_OWN_SESSION, AudioPolicy.eqMode(0, false));   // id 0 não conta como sessão própria
    }

    @Test
    public void controlesDoProcessadorNwdSaoIndisponiveis() {
        assertTrue(AudioPolicy.NWD_CONTROLS.length >= 5);
        assertTrue(AudioPolicy.nwdStatus().startsWith("INDISPONÍVEL"));
        assertTrue(AudioPolicy.nwdStatus().contains("Nada é gravado"));
    }
}
