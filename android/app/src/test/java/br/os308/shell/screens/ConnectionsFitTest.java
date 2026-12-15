package br.os308.shell.screens;

import static org.junit.Assert.assertTrue;

import br.os308.shell.connections.ConnectionDashboardPresenter;
import br.os308.shell.connections.ConnectionDashboardPresenter.AaLink;
import br.os308.shell.connections.ConnectionDashboardPresenter.AaView;
import br.os308.shell.connections.ConnectionDashboardPresenter.MediaLink;
import br.os308.shell.connections.ConnectionDashboardPresenter.ObdSignal;
import br.os308.shell.connections.ConnectionDashboardPresenter.PhoneLink;
import br.os308.shell.connections.ConnectionsViewModel;
import org.junit.Test;

/**
 * Encaixe da coluna central da tela Conexões a 1024x600 mdpi: os quatro cartões cabem sem rolagem no pior caso (OBD preso com
 * chamada ativa, telefone com nome e perfil, AA dividido), mesmo com texto 25% maior. Modelo de altura em {@link ConnectionsMetrics}
 * (estimativa; a captura no AVD/central é a evidência).
 */
public class ConnectionsFitTest {
    private static final String PHONE = "AA:BB:CC:DD:33:20";

    private static ConnectionsViewModel worstCase() {
        ConnectionDashboardPresenter p = new ConnectionDashboardPresenter();
        p.onBluetoothEnabled(true, 0);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 1_000);
        p.onObdSignal(ObdSignal.CONNECTED, 3_000);
        p.onObdPid(4_000);
        p.onPhoneLink(PHONE, PhoneLink.PAIRED, 99_000);
        p.onPhoneLink(PHONE, PhoneLink.CONNECTED, 100_000);
        p.onObdSignal(ObdSignal.DISCONNECTED, 102_000);
        p.onObdConnectTimeout(120_000);
        p.onObdConnectTimeout(140_000);
        p.onCallActive(true, 141_000);
        p.onMediaLink(PHONE, MediaLink.CONNECTED, 141_000);
        p.onMediaPlaying(false, 141_000);
        p.onAa(AaLink.CONNECTED, AaView.SPLIT, 141_000);
        ConnectionsViewModel.Extras x = new ConnectionsViewModel.Extras();
        x.phoneName = "Celular do Bruno com nome bem longo para testar o corte";
        x.profileName = "Bruno";
        x.callKnown = true;
        return ConnectionsViewModel.of(p.snapshot(142_000, false, false), x);
    }

    @Test public void worstCaseFitsWithoutScroll() {
        ConnectionsViewModel v = worstCase();
        int h = ConnectionsMetrics.centerHeight(v, 1f);
        assertTrue(h + " dp > " + ConnectionsMetrics.AVAILABLE_DP, h <= ConnectionsMetrics.AVAILABLE_DP);
    }

    @Test public void worstCaseFitsWithLargerText() {
        int h = ConnectionsMetrics.centerHeight(worstCase(), 1.25f);
        assertTrue(h + " dp > " + ConnectionsMetrics.AVAILABLE_DP, h <= ConnectionsMetrics.AVAILABLE_DP);
    }

    @Test public void stuckTextUsesAtMostTwoLines() {
        int n = ConnectionsMetrics.lines(ConnectionsViewModel.OBD_STUCK_TEXT, ConnectionsMetrics.OBD_MAX_LINES);
        assertTrue("linhas " + n, n >= 1 && n <= 2);
    }

    @Test public void touchTargetsAtLeast48dp() {
        assertTrue(ConnectionsMetrics.BUTTON_DP >= 48);
    }
}
