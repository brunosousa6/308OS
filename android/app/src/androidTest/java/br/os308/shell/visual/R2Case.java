package br.os308.shell.visual;

/** Casos de captura R2 (ECO + Cockpit V2 salvo = Home V3 de 3 colunas). Só no APK de teste; cada caso roda em processo novo (ver scripts/avd_r2_fixtures.sh). */
final class R2Case {
    final String id, screen, trip, sim;
    final boolean night, v2, baseline, week, l100;
    final int select;
    boolean worst;    // pior caso da Home V3 (R2Fixture.forceHomeWorst)
    String tone;      // força o painel ECO num estado (ver R2Fixture.forceEco): PREVIEW de cor/forma, NÃO valida a regra
    String expectEco; // estado ECO (EcoPanelPresenter.Model.state, campo ecoStateName da Home V3) que a regra real (EcoWeekly, mundo simulado) DEVE produzir; o texto grande (headline) tem de ser coerente; verificado em runR2 (gate funcional)
    boolean preview;  // true = só pré-visualização visual (R2-20/21/22): não conta no gate funcional
    String click;     // texto de botão clicado após abrir (sub-aba/página)
    boolean trips;    // injeta viagens sintéticas na tela tripcost (R2Fixture.injectTrips)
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
            "R2-20-eco-forcado-bom", "R2-21-eco-forcado-normal", "R2-22-eco-forcado-alto", "R2-23-home-pior-caso-aa", "R2-24-painel", "R2-25-computador", "R2-26-navegacao", "R2-27-apps", "R2-28-sensores", "R2-29-historico", "R2-30-eq", "R2-31-radio", "R2-32-manutencao", "R2-33-diagnostico", "R2-34-estacionamento", "R2-35-bluetooth", "R2-36-viagens-resumo", "R2-37-viagens-graficos", "R2-38-viagens-lista", "R2-39-carro-veiculo", "R2-40-carro-mais"
    };

    static R2Case find(String id) {
        if (id == null) return null;
        switch (id) {
            case "R2-01-home-v2-noite-cheia": return home(id, true, true, "r2-full", true, "base");
            case "R2-02-home-classico-noite-cheia": return home(id, true, false, "r2-full", true, "base");
            case "R2-03-home-v2-dia-cheia": return home(id, false, true, "r2-full", true, "base");
            case "R2-04-home-v2-vazio": return home(id, true, true, "trip-empty", false, "base");
            // R2-05/06/07: semana SIMULADA + viagem atual SIMULADA coerentes; o estado vem da regra real (expectEco é checado, nada é forçado)
            case "R2-05-eco-plus": { R2Case c = home(id, true, true, "r2-plus", true, "base"); c.expectEco = "MELHOR"; return c; }
            case "R2-06-eco-normal": { R2Case c = home(id, true, true, "r2-normal", true, "base"); c.expectEco = "NA REFERÊNCIA"; return c; }
            case "R2-07-eco-alto-consumo": { R2Case c = home(id, true, true, "r2-alto", true, "base"); c.expectEco = "PIOR"; return c; }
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
            // R2-20/21/22 = PREVIEW (modelo ECO forçado): só cor/forma; NÃO contam no gate funcional (ids mantidos: scripts os referenciam)
            case "R2-20-eco-forcado-bom": { R2Case c = home(id, true, true, "r2-plus", true, "base"); c.tone = "GOOD"; c.preview = true; return c; }
            case "R2-21-eco-forcado-normal": { R2Case c = home(id, true, true, "r2-normal", true, "base"); c.tone = "NORMAL"; c.preview = true; return c; }
            case "R2-22-eco-forcado-alto": { R2Case c = home(id, true, true, "r2-alto", true, "base"); c.tone = "WARN"; c.preview = true; return c; }
            case "R2-23-home-pior-caso-aa": { R2Case c = home(id, true, true, "r2-full", true, "base"); c.worst = true; return c; }
            case "R2-24-painel": return other(id, "bordo");
            case "R2-25-computador": return other(id, "tripab");
            case "R2-26-navegacao": return other(id, "nav");
            case "R2-27-apps": return other(id, "apps");
            case "R2-28-sensores": return other(id, "charts");
            case "R2-29-historico": return other(id, "history");
            case "R2-30-eq": return other(id, "eq");
            case "R2-31-radio": return other(id, "radio");
            case "R2-32-manutencao": return other(id, "maint");
            case "R2-33-diagnostico": return other(id, "diag");
            case "R2-34-estacionamento": return other(id, "parking");
            case "R2-35-bluetooth": return other(id, "bluetooth");
            case "R2-36-viagens-resumo": { R2Case c = new R2Case(id, "tripcost", true, true, "trip-empty", false, "base", false, false, -1); c.trips = true; c.click = "Resumo"; return c; }
            case "R2-37-viagens-graficos": { R2Case c = new R2Case(id, "tripcost", true, true, "trip-empty", false, "base", false, false, -1); c.trips = true; c.click = "Gráficos"; return c; }
            case "R2-38-viagens-lista": { R2Case c = new R2Case(id, "tripcost", true, true, "trip-empty", false, "base", false, false, -1); c.trips = true; c.click = "Viagens"; return c; }
            case "R2-39-carro-veiculo": { R2Case c = other(id, "trip"); c.click = "Veículo"; return c; }
            case "R2-40-carro-mais": { R2Case c = other(id, "trip"); c.click = "Mais"; return c; }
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
