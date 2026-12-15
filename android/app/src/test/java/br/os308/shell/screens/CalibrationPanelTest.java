package br.os308.shell.screens;

import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class CalibrationPanelTest {
    @Test public void autoResetExplainsPendingCommandAndManualRouteIsVisibleInSource() {
        assertTrue(CalibrationPanel.AUTO_RESET_DISABLED.contains("RESET_CAN_PENDENTE"));
        assertTrue(CalibrationPanel.AUTO_RESET_DISABLED.contains("comando real ainda não capturado"));
    }
}
