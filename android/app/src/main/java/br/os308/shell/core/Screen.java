package br.os308.shell.core;

import android.view.View;

import br.os308.shell.MainActivity;
import br.os308.shell.vehicle.VehicleSnapshot;

/** Uma tela do 308 Shell. Construída sob demanda; recriada ao trocar dia/noite. */
public abstract class Screen {
    protected final MainActivity host;
    protected final Ui ui;
    private View view;

    protected Screen(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
    }

    public abstract String title();

    protected abstract View build();

    public final View view() {
        if (view == null) view = build();
        return view;
    }

    public void onShow() {}

    public void onHide() {}

    /** O pacote de marca (fotos/logo) terminou de carregar ou mudou: a tela pode redesenhar. */
    public void onBrandChanged() {}

    /** Chamado na thread principal a ~1 Hz enquanto a tela está visível. */
    public void onVehicle(VehicleSnapshot s) {}
}
