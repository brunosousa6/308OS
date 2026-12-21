package br.os308.shell.vehicle;

import java.util.List;

/** Combustível de um abastecimento: os três presets do perfil e qual vem marcado. Puro (testado na JVM). */
public final class FuelChoice {
    private FuelChoice() {}

    public static final String[] NAMES = {"Gasolina", "Etanol", "Meio a meio"};

    /** % de etanol de cada nome em {@link #NAMES}. */
    public static int[] pcts() {
        return new int[]{BoardFeed.fuelGasoline(), BoardFeed.fuelEthanol(), BoardFeed.fuelMix()};
    }

    /** Índice do preset mais próximo do percentual. */
    public static int index(int pct) {
        int[] p = pcts();
        int best = 0;
        for (int i = 1; i < p.length; i++) if (Math.abs(p[i] - pct) < Math.abs(p[best] - pct)) best = i;
        return best;
    }

    private static int pending = -1;

    /** Escolha feita no diálogo ("Coloquei litros") a caminho do formulário: vence o último lançamento uma única vez. */
    public static void handOff(int pct) { pending = pct; }

    /** Devolve e esquece a escolha pendente; -1 = nenhuma. */
    public static int takePending() {
        int p = pending;
        pending = -1;
        return p;
    }

    public static String name(int pct) { return NAMES[index(pct)]; }

    /** Formulário de lançamento: o do abastecimento mais recente; sem histórico, o ajuste atual. */
    public static int forEntry(List<FuelLog.Entry> log, int settingPct) {
        FuelLog.Entry last = null;
        if (log != null) for (FuelLog.Entry e : log) if (last == null || e.atMs > last.atMs) last = e;
        return pcts()[index(last != null ? last.ethanolPct : settingPct)];
    }

    /**
     * "Enchi o tanque" grava o ajuste, não um lançamento: vem marcado o ajuste atual (confirmar sem tocar não muda a
     * estimativa); nunca ajustado ({@code settingPct < 0}), o do último abastecimento.
     */
    public static int forTank(int settingPct, List<FuelLog.Entry> log) {
        return settingPct >= 0 ? pcts()[index(settingPct)] : forEntry(log, BoardFeed.fuelGasoline());
    }
}
