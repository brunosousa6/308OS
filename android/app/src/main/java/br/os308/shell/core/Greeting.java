package br.os308.shell.core;

/** Saudação por horário (pura): 5–11 bom dia, 12–17 boa tarde, resto boa noite. */
public final class Greeting {
    private Greeting() { }

    public static String text(String name, int hour) {
        String g = hour >= 5 && hour < 12 ? "Bom dia" : hour >= 12 && hour < 18 ? "Boa tarde" : "Boa noite";
        return name == null || name.trim().isEmpty() ? g : g + ", " + name.trim();
    }
}
