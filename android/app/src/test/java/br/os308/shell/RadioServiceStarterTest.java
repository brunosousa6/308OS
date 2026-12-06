package br.os308.shell;

import static org.junit.Assert.assertEquals;

import br.os308.shell.core.RadioServiceStarter;
import br.os308.shell.core.RadioServiceStarter.Decision;
import org.junit.Test;

/** Política do start do serviço do rádio da NWD (campo 2026-12-06). */
public class RadioServiceStarterTest {
    @Test public void iniciaSoComAcaoDoUsuarioFonteRadioServicoParado() {
        assertEquals(Decision.START, RadioServiceStarter.decide(true, false, false));
    }

    @Test public void nuncaEmSegundoPlano() {
        assertEquals(Decision.SKIP_NOT_USER, RadioServiceStarter.decide(false, false, false));
    }

    @Test public void umaTentativaPorAbertura() {
        assertEquals(Decision.SKIP_ALREADY_TRIED, RadioServiceStarter.decide(true, false, true));
    }

    @Test public void jaRodandoNaoFazNada() {
        assertEquals(Decision.SKIP_RUNNING, RadioServiceStarter.decide(true, true, false));
    }

    @Test public void acaoEPacoteSaoOsDoRadioDaNwd() {
        assertEquals("com.nwd.radio.service", RadioServiceStarter.PKG);
        assertEquals("com.nwd.radio.service.RadioService", RadioServiceStarter.CLASS);
        assertEquals("com.nwd.radio.service.ACTION_RADIO_SERVICE", RadioServiceStarter.ACTION);
    }
}
