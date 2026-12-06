package br.os308.shell.core;

import br.os308.shell.vehicle.VehicleAlertController.Reverse;

/**
 * Prioridade da câmera de ré sobre qualquer painel/overlay do Shell. Lógica pura.
 *
 * <p>Painéis abertos pelo usuário (notificações, rápidas) só são recusados/fechados com ré CONFIRMADA ativa (ou câmera
 * ativa); ré desconhecida não os bloqueia (fonte só-OBD nunca informa ré). Overlays automáticos seguem a semântica do
 * VehicleAlertController e também recuam com ré desconhecida. Nada aqui traz o Shell para a frente nem cria janelas.
 */
public final class OverlayPolicy {
    private OverlayPolicy() {}

    public static boolean panelAllowed(Reverse reverse, boolean cameraActive) {
        return reverse != Reverse.ACTIVE && !cameraActive;
    }

    public static boolean mustClosePanels(Reverse reverse, boolean cameraActive) {
        return !panelAllowed(reverse, cameraActive);
    }

    public static boolean autoOverlayAllowed(Reverse reverse, boolean cameraActive) {
        return reverse == Reverse.INACTIVE && !cameraActive;
    }
}
