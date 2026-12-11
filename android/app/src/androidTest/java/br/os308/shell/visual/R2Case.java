package br.os308.shell.visual;

/** Casos de captura R2 (ECO + Cockpit V2). Só no APK de teste; cada caso roda em processo novo (ver scripts/avd_r2_fixtures.sh). */
final class R2Case {
    final String id, screen, trip, sim;
    final boolean night, v2, baseline, week, l100;
    final int select;
    boolean worst;    // pior caso da Home V2 (R2Fixture.forceHomeWorst)
    String tone;      // força o painel ECO num estado (ver R2Fixture.forceEco): o dado simulado nunca compara com o histórico real
    boolean scroll;   // rola a página até o fim (rótulos dos dias e detalhe ficam abaixo da dobra a 1024x600)

    private R2Case(String id, String screen, boolean night, boolean v2, String trip, boolean baseline, String sim,
                   boolean week, boolean l100, int select) {
        this.id = id; this.screen = screen; this.night = night; this.v2 = v2; this.trip = trip; this.baseline = baseline;
        this.sim = sim; this.week = week; this.l100 = l100; this.select = select;
    }

    static final String[] IDS = {
            "R2-01-home-v2-noite-cheia", "R2-02-home-classico-noite-cheia", "R2-03-home-v2-dia-cheia", "R2-04-home-v2-vazio",
            "R2-05-eco-plus", "R2-06-eco-normal", "R2-07-eco-alto-consumo", "R2-08-eco-sem-referencia",
            "R2-09-eco-marcha-lenta", "R2-10-eco-stale",
            "R2-11-7d-kml", "R2-12-7d-l100-barra", "R2-13-carro", "R2-14-motor", "R2-15-midia", "R2-16-ajustes", "R2-17-cmdstatus",
            "R2-18-7d-l100-rolado", "R2-19-7d-kml-rolado",
            "R2-20-eco-forcado-bom", "R2-21-eco-forcado-normal", "R2-22-eco-forcado-alto", "R2-23-home-pior-caso-aa"
    };

    static R2Case find(String id) {
        if (id == null) return null;
        switch (id) {
            case "R2-01-home-v2-noite-cheia": return home(id, true, true, "r2-full", true, "base");
            case "R2-02-home-classico-noite-cheia": return home(id, true, false, "r2-full", true, "base");
            case "R2-03-home-v2-dia-cheia": return home(id, false, true, "r2-full", true, "base");
            case "R2-04-home-v2-vazio": return home(id, true, true, "trip-empty", false, "base");
            case "R2-05-eco-plus": return home(id, true, true, "r2-plus", true, "base");
            case "R2-06-eco-normal": return home(id, true, true, "r2-normal", true, "base");
            case "R2-07-eco-alto-consumo": return home(id, true, true, "r2-alto", true, "base");
            case "R2-08-eco-sem-referencia": return home(id, true, true, "r2-full", false, "base");
            case "R2-09-eco-marcha-lenta": return home(id, true, true, "r2-idle", true, "base");
            case "R2-10-eco-stale": return home(id, true, true, "r2-full", true, "base,stale=1");
            case "R2-11-7d-kml": return new R2Case(id, "tripcost", true, true, "trip-empty", false, "base", true, false, -1);
            case "R2-12-7d-l100-barra": return new R2Case(id, "tripcost", true, true, "trip-empty", false, "base", true, true, 4);
            case "R2-13-carro": return other(id, "trip");
            case "R2-14-motor": return other(id, "obd");
            case "R2-15-midia": return other(id, "music");
            case "R2-16-ajustes": return other(id, "settings");
            case "R2-17-cmdstatus": return other(id, "cmdstatus");
            case "R2-18-7d-l100-rolado": { R2Case c = new R2Case(id, "tripcost", true, true, "trip-empty", false, "base", true, true, 4); c.scroll = true; return c; }
            case "R2-19-7d-kml-rolado": { R2Case c = new R2Case(id, "tripcost", true, true, "trip-empty", false, "base", true, false, 4); c.scroll = true; return c; }
            case "R2-20-eco-forcado-bom": { R2Case c = home(id, true, true, "r2-plus", true, "base"); c.tone = "GOOD"; return c; }
            case "R2-21-eco-forcado-normal": { R2Case c = home(id, true, true, "r2-normal", true, "base"); c.tone = "NORMAL"; return c; }
            case "R2-22-eco-forcado-alto": { R2Case c = home(id, true, true, "r2-alto", true, "base"); c.tone = "WARN"; return c; }
            case "R2-23-home-pior-caso-aa": { R2Case c = home(id, true, true, "r2-full", true, "base"); c.worst = true; return c; }
            default: return null;
        }
    }

    private static R2Case home(String id, boolean night, boolean v2, String trip, boolean baseline, String sim) {
        return new R2Case(id, "home", night, v2, trip, baseline, sim, false, false, -1);
    }

    private static R2Case other(String id, String screen) {
        return new R2Case(id, screen, true, true, "r2-full", false, "base", false, false, -1);
    }
}
