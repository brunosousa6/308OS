package br.os308.shell.vehicle;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Lista os dispositivos Bluetooth JÁ PAREADOS (somente leitura do sistema). Não pareia, não faz discovery e nunca
 * liga/desliga o Bluetooth: se o adaptador estiver ausente ou desligado devolve só uma mensagem.
 */
public final class BtBonded {
    private BtBonded() {}

    public static final class Entry {
        public final String name, address;

        Entry(String name, String address) {
            this.name = name;
            this.address = address;
        }

        /** "Nome (**:**:**:**:EE:FF)". */
        public String label() { return name + " (" + BluetoothTransport.maskAddress(address) + ")"; }
    }

    public static final class Result {
        /** null quando a listagem foi possível. */
        public final String error;
        public final List<Entry> devices;

        Result(String error, List<Entry> devices) {
            this.error = error;
            this.devices = devices;
        }
    }

    // API 25: BLUETOOTH basta; BLUETOOTH_CONNECT só existe no 12+ (SecurityException é tratada)
    @SuppressLint("MissingPermission")
    public static Result list() {
        try {
            BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
            if (ad == null) return new Result("Este aparelho não tem Bluetooth.", Collections.<Entry>emptyList());
            if (!ad.isEnabled())
                return new Result("Bluetooth desligado no sistema. Ligue-o nas configurações do Android "
                        + "(o 308 OS não altera o Bluetooth).", Collections.<Entry>emptyList());
            Set<BluetoothDevice> set = ad.getBondedDevices();
            List<Entry> out = new ArrayList<>();
            if (set != null) {
                for (BluetoothDevice d : set) {
                    String addr = d.getAddress();
                    if (!BluetoothTransport.isValidAddress(addr)) continue;
                    String n = d.getName();
                    out.add(new Entry(n == null || n.trim().isEmpty() ? "Dispositivo" : n.trim(), addr));
                }
            }
            Collections.sort(out, new Comparator<Entry>() {
                @Override public int compare(Entry a, Entry b) { return a.name.compareToIgnoreCase(b.name); }
            });
            if (out.isEmpty())
                return new Result("Nenhum dispositivo pareado. Pareie o adaptador OBD-II nas configurações do Android.", out);
            return new Result(null, out);
        } catch (SecurityException ex) {
            return new Result("Sem permissão Bluetooth neste Android.", Collections.<Entry>emptyList());
        }
    }
}
