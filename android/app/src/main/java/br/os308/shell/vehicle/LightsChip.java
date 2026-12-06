package br.os308.shell.vehicle;

import br.os308.shell.vehicle.VehicleBodyState.Light;
import br.os308.shell.vehicle.VehicleBodyState.OnOff;

/** Texto/estado do indicador de faróis e setas na Início. Lógica pura; desconhecido nunca vira "apagado". */
public final class LightsChip {
    public enum Tone { ON, OFF, UNKNOWN }

    public final String text;
    public final Tone tone;

    private LightsChip(String text, Tone tone) { this.text = text; this.tone = tone; }

    /** @param probable true quando a fonte só segue o ILL (NWD CAN): faróis são "provável", não confirmados. */
    public static LightsChip of(VehicleBodyState b, boolean probable) {
        if (b == null) return new LightsChip("Faróis: sem dado", Tone.UNKNOWN);
        OnOff h = b.light(Light.HEADLIGHTS);
        OnOff l = b.light(Light.TURN_LEFT), r = b.light(Light.TURN_RIGHT);
        String turn = l == OnOff.ON && r == OnOff.ON ? " · ◄ ►" : l == OnOff.ON ? " · ◄" : r == OnOff.ON ? " · ►" : "";
        if (h == OnOff.ON) return new LightsChip("Faróis ligados" + (probable ? " (provável)" : "") + turn, Tone.ON);
        if (h == OnOff.OFF) return new LightsChip("Faróis apagados" + (probable ? " (provável)" : "") + turn, Tone.OFF);
        return new LightsChip("Faróis: sem dado" + turn, Tone.UNKNOWN);
    }

    public static boolean probable(VehicleSnapshot s) { return s != null && s.source != null && s.source.startsWith("nwd_can"); }
}
