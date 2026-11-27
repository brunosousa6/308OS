package br.os308.shell.vehicle;

/**
 * Comandos de texto para a fonte manual (laboratório/eval): permitem roteirizar o painel SIMULADO por `adb shell am start
 * --es sim "..."` no EMULADOR (galeria, 100 ciclos). Java puro. Formato: itens separados por vírgula, "chave=valor".
 * Valor: 1 (aberta/ligado/ativa), 0 (fechada/apagado/inativa), x (desconhecido/indisponível). Nada é escrito no carro.
 * Chaves: base, reset, fl, fr, rl, rr, trunk, hood, doors, all, head, tl, tr, rev, speed=N, rpm=N, park=N|x, p0..p7=N|x, loss, stale.
 */
public final class SimCommands {
    private SimCommands() {}

    private static Boolean tri(String v) {
        if ("1".equals(v)) return Boolean.TRUE;
        if ("0".equals(v)) return Boolean.FALSE;
        return null;
    }

    private static Integer lvl(String v) {
        if (v == null || v.equals("x")) return null;
        try { return Integer.valueOf(v); } catch (NumberFormatException e) { return null; }
    }

    private static Float num(String v) {
        if (v == null || v.equals("x")) return null;
        try { return Float.valueOf(v); } catch (NumberFormatException e) { return null; }
    }

    /** Aplica os comandos; devolve quantos foram reconhecidos (chaves desconhecidas são ignoradas). */
    public static int apply(ManualSimSource m, String script) {
        if (m == null || script == null) return 0;
        int n = 0;
        for (String item : script.split(",")) {
            String it = item.trim();
            if (it.isEmpty()) continue;
            int eq = it.indexOf('=');
            String k = eq < 0 ? it : it.substring(0, eq).trim();
            String v = eq < 0 ? "" : it.substring(eq + 1).trim();
            boolean ok = true;
            switch (k) {
                case "base": m.baseline(); break;
                case "reset": m.reset(); break;
                case "fl": m.setDoor(ManualSimSource.Door.FRONT_LEFT, tri(v)); break;
                case "fr": m.setDoor(ManualSimSource.Door.FRONT_RIGHT, tri(v)); break;
                case "rl": m.setDoor(ManualSimSource.Door.REAR_LEFT, tri(v)); break;
                case "rr": m.setDoor(ManualSimSource.Door.REAR_RIGHT, tri(v)); break;
                case "trunk": m.setTailgate(tri(v)); break;
                case "hood": m.setHood(tri(v)); break;
                case "doors": m.setAllDoors(tri(v)); break;
                case "all": m.setAllOpenings(tri(v)); break;
                case "head": m.setHeadlights(tri(v)); break;
                case "tl": m.setTurnLeft(tri(v)); break;
                case "tr": m.setTurnRight(tri(v)); break;
                case "rev": m.setReverse(tri(v)); break;
                case "speed": m.setSpeedKmh(num(v)); break;
                case "rpm": m.setRpm(num(v)); break;
                case "park": m.setAllParking(lvl(v)); break;
                case "loss": m.setCommLoss("1".equals(v)); break;
                case "stale": m.setStale("1".equals(v)); break;
                default:
                    if (k.length() == 2 && k.charAt(0) == 'p' && k.charAt(1) >= '0' && k.charAt(1) <= '7') {
                        m.setParking(ManualSimSource.Sector.values()[k.charAt(1) - '0'], lvl(v));
                    } else ok = false;
            }
            if (ok) n++;
        }
        return n;
    }
}
