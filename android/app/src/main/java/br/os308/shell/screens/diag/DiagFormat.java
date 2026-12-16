package br.os308.shell.screens.diag;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;

import br.os308.shell.diagnostics.BlackBoxEvent;
import br.os308.shell.vehicle.TripSegment;

/** Formatadores PUROS (sem android.*) das telas de diagnóstico somente leitura (T09). Texto em pt-BR. */
public final class DiagFormat {
    private DiagFormat() { }

    public static final String WHEEL_TWO_TAPS_NOTE = "2 toques = 2 ações: pendente de captura de campo";
    public static final String NO_VOLTAGE = "sem fonte de tensão confirmada";

    /** Idade legível: "agora", "há 12 s", "há 3 min", "há 2 h". Negativo vale agora. */
    public static String ago(long deltaMs) {
        if (deltaMs < 1500) return "agora";
        long s = deltaMs / 1000;
        if (s < 60) return "há " + s + " s";
        if (s < 3600) return "há " + (s / 60) + " min";
        return "há " + (s / 3600) + " h";
    }

    // ---- Volante ----
    public static String bridgeState(boolean on) {
        return on ? "wheel_typed_bridge: LIGADA (evento tipado ao AA)" : "wheel_typed_bridge: DESLIGADA (padrão: sendKey)";
    }

    public static String route(String forwarded) {
        return forwarded == null || forwarded.length() == 0 ? "não encaminhado" : forwarded;
    }

    public static String wheelRow(long seq, String code, String type, String phase, String forwarded, long ageMs) {
        return "#" + seq + " · tecla " + nz(code) + " · tipo " + nz(type) + " · " + nz(phase) + " · rota: " + route(forwarded)
                + " · " + ago(ageMs);
    }

    // ---- BlackBox ----
    public static String incidentRow(String trigger, long ageMs, int events, String detail) {
        String d = detail == null || detail.length() == 0 ? "" : " · " + detail;
        return nz(trigger) + " · " + ago(ageMs) + " · " + events + (events == 1 ? " evento" : " eventos") + d;
    }

    /** União ordenada por tempo monotônico, sem repetir o mesmo objeto (incidentes com janelas sobrepostas). */
    public static List<BlackBoxEvent> mergeEvents(List<List<BlackBoxEvent>> groups) {
        IdentityHashMap<BlackBoxEvent, Boolean> seen = new IdentityHashMap<BlackBoxEvent, Boolean>();
        List<BlackBoxEvent> out = new ArrayList<BlackBoxEvent>();
        if (groups != null) for (List<BlackBoxEvent> g : groups) {
            if (g == null) continue;
            for (BlackBoxEvent e : g) if (e != null && seen.put(e, Boolean.TRUE) == null) out.add(e);
        }
        Collections.sort(out, new Comparator<BlackBoxEvent>() {
            @Override public int compare(BlackBoxEvent a, BlackBoxEvent b) {
                return a.monoMs < b.monoMs ? -1 : a.monoMs > b.monoMs ? 1 : 0;
            }
        });
        return out;
    }

    /** Exportar só fora de ré e com algo a exportar. Devolve o motivo do bloqueio ou null se liberado. */
    public static String exportBlockReason(boolean reversing, int events) {
        if (reversing) return "bloqueado em ré";
        if (events <= 0) return "nada a exportar";
        return null;
    }

    // ---- Trip Xray ----
    public static String segmentRow(TripSegment s) {
        String km = String.format(Locale.US, "%.1f km", s.km);
        if (s.noData()) return "#" + s.idx + " · " + km + " · sem dado de combustível";
        String eff = String.format(Locale.US, "%.1f km/L", s.kmPerL().doubleValue());
        return "#" + s.idx + " · " + km + " · " + eff + " · cobertura " + Math.round(s.coverage() * 100) + "%"
                + (s.partial() ? " (parcial)" : "");
    }

    public static String calibration(String status, int n, double factor, double sd) {
        if (status == null) return "calibração: sem amostrador (sem dado)";
        String f = Double.isNaN(factor) ? "—" : String.format(Locale.US, "%.3f", factor);
        String d = Double.isNaN(sd) ? "—" : String.format(Locale.US, "%.3f", sd);
        return "calibração: " + status + " · amostras aceitas " + n + " · fator " + f + " · desvio " + d + " (só leitura, não aplicado)";
    }

    // ---- Saúde elétrica ----
    /** @return "LIVE" | "STALE" | "SIMULADO" | "SEM FONTE" */
    public static String voltageState(Float volts, boolean simulated, boolean stale) {
        if (volts == null || volts.isNaN()) return stale ? "STALE" : "SEM FONTE";
        if (simulated) return "SIMULADO";
        return stale ? "STALE" : "LIVE";
    }

    public static String voltageText(Float volts, boolean simulated, boolean stale) {
        String st = voltageState(volts, simulated, stale);
        if ("SEM FONTE".equals(st)) return NO_VOLTAGE;
        if (volts == null || volts.isNaN()) return "tensão desatualizada (STALE), sem valor";
        return String.format(Locale.US, "%.1f V · %s", volts, st);
    }

    private static String nz(String s) { return s == null || s.length() == 0 ? "—" : s; }
}
