package br.os308.shell.projection;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Presença de celular por USB, SOMENTE LEITURA: UsbManager.getDeviceList() (sem permissão) + receiver DINÂMICO de
 * USB_DEVICE_ATTACHED/DETACHED, registrado só enquanto há ouvintes (telas visíveis). Sem intent-filter no manifesto
 * (já há 3 apps com ele; mais um geraria seletor), sem openDevice/requestPermission/número de série/AOA.
 * Tudo na thread principal; reavalia a cada evento (nada por frame).
 */
public final class UsbPresence {
    public interface Listener { void onUsbPhone(UsbPhone.Mode mode); }

    private static UsbPresence instance;

    private final Context app;
    private final List<Listener> listeners = new ArrayList<>();
    private UsbPhone.Mode mode = UsbPhone.Mode.NONE;
    private boolean registered;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent in) {
            String detached = null;
            if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(in.getAction())) {
                UsbDevice d = in.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                if (d != null) detached = d.getDeviceName();   // o sistema pode ainda listá-lo neste instante
            }
            rescan(detached);
        }
    };

    private UsbPresence(Context c) { app = c.getApplicationContext(); }

    public static synchronized UsbPresence get(Context c) {
        if (instance == null) instance = new UsbPresence(c);
        return instance;
    }

    public UsbPhone.Mode mode() { return mode; }

    /** Idempotente por ouvinte; entrega já o estado atual (leitura imediata). */
    public void attach(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
        if (!registered) {
            IntentFilter f = new IntentFilter();
            f.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
            f.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
            app.registerReceiver(receiver, f);
            registered = true;
        }
        rescan(null);
        l.onUsbPhone(mode);
    }

    public void detach(Listener l) {
        listeners.remove(l);
        if (listeners.isEmpty() && registered) {
            try { app.unregisterReceiver(receiver); } catch (IllegalArgumentException ignored) { }
            registered = false;
        }
    }

    private void rescan(String excludeName) {
        UsbPhone.Mode now = UsbPhone.Mode.NONE;
        try {
            UsbManager um = (UsbManager) app.getSystemService(Context.USB_SERVICE);
            if (um != null) {
                for (UsbDevice d : um.getDeviceList().values()) {
                    if (excludeName != null && excludeName.equals(d.getDeviceName())) continue;
                    UsbPhone.Mode m = UsbPhone.classify(d.getVendorId(), d.getProductId(), d.getDeviceClass());
                    if (m.ordinal() > now.ordinal()) now = m;
                }
            }
        } catch (RuntimeException e) {
            now = UsbPhone.Mode.NONE;   // sem host USB/serviço indisponível: nunca afirma presença
        }
        if (now == mode) return;
        mode = now;
        for (Listener l : new ArrayList<>(listeners)) l.onUsbPhone(now);
    }
}
