package br.os308.shell.projection;

import br.os308.shell.vehicle.VehicleAlertController;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Traduz sinais do Shell para pedidos ao motor embutido. Só o que o app já tem: ré (VehicleSnapshot). Chamada: ainda não há sinal. */
public final class AaSignals {
    private AaSignals() {}

    /** true somente com ré CONFIRMADA ativa (dado conhecido e fresco). Ausente/stale/indisponível/ré desconhecida = false: não inventa sinal. */
    public static boolean reverseActive(VehicleSnapshot s) {
        if (s == null) return false;
        return VehicleAlertController.UiContext.fromSnapshot(s, true, false, false, "").reverse == VehicleAlertController.Reverse.ACTIVE;
    }
}
