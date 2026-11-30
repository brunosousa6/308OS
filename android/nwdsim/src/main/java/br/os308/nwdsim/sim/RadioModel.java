package br.os308.nwdsim.sim;

/**
 * Rádio SINTÉTICO. Bandas 0..2 = FM (unidades de 10 kHz, 8750..10800), 3..5 = AM (kHz, 520..1710), como o Shell decodifica
 * (NwdMediaDecode.frequencyLabel). Comandos do RadioFeature: tx 3 seek, tx 4 search (arg 1 = para cima), tx 5 changeBand,
 * tx 26 prefeb (arg 1 = próxima predefinida). Estações/predefinidas fictícias.
 */
public final class RadioModel {
    public static final int FM_MIN = 8750, FM_MAX = 10800, AM_MIN = 520, AM_MAX = 1710;
    public static final int[] FM_STATIONS = {8810, 9150, 9770, 10130, 10490};
    public static final int[] AM_STATIONS = {600, 890, 1130, 1390};
    public static final int[] PRESETS = {8810, 9770, 10490};

    private int band;
    private int freq = 9770;
    private int preset = 1;

    public synchronized int band() { return band; }

    public synchronized int freq() { return freq; }

    public synchronized boolean fm() { return band <= 2; }

    /** Define banda e frequência (do painel/replay); recusa frequência fora da faixa da banda. */
    public synchronized boolean set(int band, int freq) {
        if (band < 0 || band > 5) return false;
        boolean f = band <= 2;
        if (f ? (freq < FM_MIN || freq > FM_MAX) : (freq < AM_MIN || freq > AM_MAX)) return false;
        this.band = band;
        this.freq = freq;
        return true;
    }

    /** seek: passo fino (FM 10 = 0,1 MHz; AM 9 kHz) com volta nas pontas. */
    public synchronized void seek(boolean up) {
        int min = fm() ? FM_MIN : AM_MIN, max = fm() ? FM_MAX : AM_MAX, step = fm() ? 10 : 9;
        freq += up ? step : -step;
        if (freq > max) freq = min;
        if (freq < min) freq = max;
    }

    /** search: próxima/anterior estação da lista (volta nas pontas). */
    public synchronized void search(boolean up) {
        int[] st = fm() ? FM_STATIONS : AM_STATIONS;
        int best = -1;
        if (up) {
            for (int i = 0; i < st.length; i++) if (st[i] > freq) { best = i; break; }
            freq = st[best < 0 ? 0 : best];
        } else {
            for (int i = st.length - 1; i >= 0; i--) if (st[i] < freq) { best = i; break; }
            freq = st[best < 0 ? st.length - 1 : best];
        }
    }

    /** changeBand: próxima banda (0..5) com a primeira estação dela. */
    public synchronized void changeBand() {
        band = (band + 1) % 6;
        freq = fm() ? FM_STATIONS[0] : AM_STATIONS[0];
    }

    /** prefeb: próxima/anterior predefinida (só FM). */
    public synchronized void prefab(boolean next) {
        preset = ((preset + (next ? 1 : -1)) % PRESETS.length + PRESETS.length) % PRESETS.length;
        band = 0;
        freq = PRESETS[preset];
    }
}
