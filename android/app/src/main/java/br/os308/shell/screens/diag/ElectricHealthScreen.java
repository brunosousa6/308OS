package br.os308.shell.screens.diag;

import br.os308.shell.MainActivity;
import br.os308.shell.core.Ui;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Saúde elétrica: só tensão, e só se a fonte existente (CAN/OBD) entregou. Sem fonte: declara isso, não inventa. */
public final class ElectricHealthScreen extends DiagReadScreen {
    public ElectricHealthScreen(MainActivity h, Ui ui) { super(h, ui); }

    @Override public String title() { return "Saúde elétrica"; }

    @Override protected String subtitle() { return "Tensão da bateria conforme a fonte ativa do Vehicle API. Sem corrente, sem partida, sem estimativa."; }

    @Override protected String render(VehicleSnapshot s) {
        if (s == null) return DiagFormat.NO_VOLTAGE + " (aguardando primeiro snapshot)";
        boolean stale = s.stale.contains("battery_v");
        StringBuilder b = new StringBuilder(DiagFormat.voltageText(s.batteryV, s.simulated, stale));
        b.append("\nfonte: ").append(s.source);
        if (s.simulated) b.append("\nDADO SIMULADO: não é leitura do carro.");
        return b.toString();
    }
}
