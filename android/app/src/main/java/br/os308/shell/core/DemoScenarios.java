package br.os308.shell.core;

import br.os308.shell.navigation.NavigationSnapshot;
import br.os308.shell.navigation.NavigationSnapshot.Maneuver;
import br.os308.shell.navigation.NavigationSnapshot.Status;
import br.os308.shell.navigation.NavigationUiPolicy;
import br.os308.shell.vehicle.DailyEconomy;
import br.os308.shell.vehicle.DemoTripState;
import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.widget.AaMediaUi;

/**
 * Cockpit V3: catálogo dos cenários do menu de demonstração (só flavor eval; ver {@code SimPanelScreen}). Java puro: cada cenário é
 * um {@link Plan} com "camadas" independentes (mídia AA, modo leve, viagem/ECO, veículo simulado, tela a abrir); só as camadas marcadas
 * mudam, para os cenários poderem ser combinados (ex.: reproduzindo + velocidade 187). TUDO é SIMULADO: a mídia é simulated=true, a
 * viagem/referência vivem em {@link DemoTripState} (memória) e o veículo vai pela fonte manual (ManualSimSource, SIMULADO).
 * Nada grava em banco real. Capas: o caminho da fixture é gerado pela tela (bitmap desenhado em código, não é capa de artista real).
 */
public final class DemoScenarios {
    private DemoScenarios() {}

    public static final String TITLE = "Faixa de demonstração";
    public static final String ARTIST = "Artista fictício";
    public static final int DURATION_SEC = 214;

    // ids estáveis (também usados por testes/automação)
    public static final String NO_AA = "no_aa", AA_ART = "aa_art", AA_NOART = "aa_noart", PLAYING = "playing", PAUSED = "paused",
            SPEED0 = "speed0", SPEED187 = "speed187", ECO_BEST = "eco_best", ECO_NORMAL = "eco_normal", ECO_WORST = "eco_worst",
            TRIP_RUNNING = "trip_running", TRIP_NOPRICE = "trip_noprice", STALE = "stale", SPLIT = "split", LIGHT = "light", CLEAR = "clear",
            NAV_NONE = "nav_none", NAV_LEFT = "nav_left", NAV_RIGHT = "nav_right", NAV_STRAIGHT = "nav_straight", NAV_SLIGHT = "nav_slight",
            NAV_ROUNDABOUT = "nav_roundabout", NAV_FAR = "nav_far", NAV_LONGROAD = "nav_longroad", NAV_UNKNOWN = "nav_unknown",
            NAV_ENDED = "nav_ended", NAV_EXPIRED = "nav_expired", NAV_REVERSE = "nav_reverse", NAV_CALL = "nav_call", NAV_AADOWN = "nav_aadown";

    /** Ids na ordem exibida no menu. */
    public static final String[] ALL = {NO_AA, AA_ART, AA_NOART, PLAYING, PAUSED, SPEED0, SPEED187, ECO_BEST, ECO_NORMAL, ECO_WORST,
            TRIP_RUNNING, TRIP_NOPRICE, STALE, SPLIT, LIGHT, NAV_NONE, NAV_LEFT, NAV_RIGHT, NAV_STRAIGHT, NAV_SLIGHT, NAV_ROUNDABOUT, NAV_FAR,
            NAV_LONGROAD, NAV_UNKNOWN, NAV_ENDED, NAV_EXPIRED, NAV_REVERSE, NAV_CALL, NAV_AADOWN, CLEAR};

    public static String label(String id) {
        switch (id) {
            case NO_AA: return "Home sem Android Auto";
            case AA_ART: return "AA com capa (fixture)";
            case AA_NOART: return "AA sem capa";
            case PLAYING: return "Reproduzindo";
            case PAUSED: return "Pausado";
            case SPEED0: return "Velocidade 0";
            case SPEED187: return "Velocidade 187";
            case ECO_BEST: return "ECO melhor";
            case ECO_NORMAL: return "ECO normal";
            case ECO_WORST: return "ECO pior";
            case TRIP_RUNNING: return "Viagem em andamento";
            case TRIP_NOPRICE: return "Viagem sem preço";
            case STALE: return "CAN/OBD vencidos";
            case SPLIT: return "Split AA + Minha viagem";
            case LIGHT: return "Modo leve";
            case NAV_NONE: return "Nav: sem rota";
            case NAV_LEFT: return "Nav: esquerda 320 m";
            case NAV_RIGHT: return "Nav: direita 150 m";
            case NAV_STRAIGHT: return "Nav: reto";
            case NAV_SLIGHT: return "Nav: curva suave";
            case NAV_ROUNDABOUT: return "Nav: rotatória 2ª saída";
            case NAV_FAR: return "Nav: distância longa";
            case NAV_LONGROAD: return "Nav: rua com nome longo";
            case NAV_UNKNOWN: return "Nav: manobra desconhecida";
            case NAV_ENDED: return "Nav: rota encerrada";
            case NAV_EXPIRED: return "Nav: orientação vencida";
            case NAV_REVERSE: return "Nav: ré engatada";
            case NAV_CALL: return "Nav: chamada ativa";
            case NAV_AADOWN: return "Nav: AA caiu";
            case CLEAR: return "Limpar demonstração";
            default: return id;
        }
    }

    /** Uma demonstração: só as camadas {@code setX} mudam. */
    public static final class Plan {
        public final String id, label;
        public boolean setMedia;
        public AaMediaUi media;
        public boolean setLight, light;
        /** Orientação SIMULADA já renderizada pela política (pode ser HIDDEN). */
        public boolean setNav;
        public NavigationUiPolicy.Model nav;
        public boolean setTrip;
        public MyTrip trip;
        public DailyEconomy.WeekRef week;
        /** Comandos de SimCommands para a fonte manual; null = não mexe no veículo. */
        public String sim;
        /** Tela a abrir depois (chave de MainActivity.show); null = ficar no painel. */
        public String openScreen;
        /** true: limpa tudo (DemoState, DemoTripState, fonte manual). */
        public boolean clear;

        Plan(String id) { this.id = id; this.label = DemoScenarios.label(id); }
    }

    private static AaMediaUi track(AaMediaUi.State st, int pos, String artPath) {
        String key = AaMediaUi.trackKey(TITLE, ARTIST, DURATION_SEC);
        return new AaMediaUi(st, TITLE, ARTIST, DURATION_SEC, pos, key, artPath, true);
    }

    private static final long MIN = 60_000L;

    /**
     * @param artPath caminho CANÔNICO da capa de fixture dentro de cacheDir/aa_art (ou null se indisponível: o cenário vira "sem capa")
     * @param nowMs relógio (injetável para teste)
     * @return o plano, ou null para id desconhecido
     */
    public static Plan plan(String id, String artPath, long nowMs) {
        if (id == null) return null;
        Plan p = new Plan(id);
        switch (id) {
            case NO_AA:
                p.setMedia = true;
                p.media = new AaMediaUi(AaMediaUi.State.DISCONNECTED, "", "", -1, -1, "", null, true);
                break;
            case AA_ART:
            case PLAYING:
                p.setMedia = true;
                p.media = track(AaMediaUi.State.PLAYING, 83, artPath);
                break;
            case AA_NOART:
                p.setMedia = true;
                p.media = track(AaMediaUi.State.PLAYING, 83, null);
                break;
            case PAUSED:
                p.setMedia = true;
                p.media = track(AaMediaUi.State.PAUSED, 120, artPath);
                break;
            case SPEED0:
                p.sim = "base,speed=0,rpm=800";
                break;
            case SPEED187:
                p.sim = "base,speed=187,rpm=4200";
                break;
            case ECO_BEST:
                eco(p, nowMs, 10.84);   // 8,4% melhor que a referência de 10 km/L
                break;
            case ECO_NORMAL:
                eco(p, nowMs, 10.10);   // +1,0%: na média
                break;
            case ECO_WORST:
                eco(p, nowMs, 9.38);    // -6,2%: pior
                break;
            case TRIP_RUNNING:
            case SPLIT:
                trip(p, nowMs, Double.valueOf(5.89));
                if (SPLIT.equals(id)) p.openScreen = "auto";
                break;
            case TRIP_NOPRICE:
                trip(p, nowMs, null);
                break;
            case STALE:
                p.sim = "base,speed=60,rpm=2000,stale=1";
                break;
            case LIGHT:
                p.setLight = true;
                p.light = true;
                break;
            case NAV_NONE: nav(p, NavigationSnapshot.NONE, nowMs, true, false); break;
            case NAV_LEFT: nav(p, snap(Status.ACTIVE, Maneuver.LEFT, 320, "Vire à esquerda", "Av. República", 0, nowMs, 0), nowMs, true, false); break;
            case NAV_RIGHT: nav(p, snap(Status.ACTIVE, Maneuver.RIGHT, 150, "Vire à direita", "Rua das Flores", 0, nowMs, 0), nowMs, true, false); break;
            case NAV_STRAIGHT: nav(p, snap(Status.ACTIVE, Maneuver.STRAIGHT, 800, "Siga em frente", "Av. Brasil", 0, nowMs, 0), nowMs, true, false); break;
            case NAV_SLIGHT: nav(p, snap(Status.ACTIVE, Maneuver.SLIGHT_RIGHT, 450, "", "Rodovia BR-116", 0, nowMs, 0), nowMs, true, false); break;
            case NAV_ROUNDABOUT: nav(p, snap(Status.ACTIVE, Maneuver.ROUNDABOUT, 200, "", "Av. Central", 2, nowMs, 0), nowMs, true, false); break;
            case NAV_FAR: nav(p, snap(Status.ACTIVE, Maneuver.STRAIGHT, 12_000, "Siga em frente", "Rodovia dos Bandeirantes", 0, nowMs, 0), nowMs, true, false); break;
            case NAV_LONGROAD:
                nav(p, snap(Status.ACTIVE, Maneuver.LEFT, 320, "", "Avenida Presidente Juscelino Kubitschek de Oliveira, sentido centro", 0, nowMs, 0), nowMs, true, false);
                break;
            case NAV_UNKNOWN: nav(p, snap(Status.ACTIVE, Maneuver.UNKNOWN, 500, "Navegação ativa", "", 0, nowMs, 0), nowMs, true, false); break;
            case NAV_ENDED: nav(p, snap(Status.ENDED, Maneuver.RIGHT, 100, "Chegada", "", 0, nowMs, 0), nowMs, true, false); break;
            case NAV_EXPIRED: nav(p, snap(Status.ACTIVE, Maneuver.LEFT, 320, "", "Av. República", 0, nowMs, NavigationUiPolicy.MAX_AGE_MS + 5_000L), nowMs, true, false); break;
            case NAV_REVERSE:
            case NAV_CALL:
                nav(p, snap(Status.ACTIVE, Maneuver.LEFT, 320, "", "Av. República", 0, nowMs, 0), nowMs, true, true);   // ré/chamada = suspenso
                break;
            case NAV_AADOWN: nav(p, snap(Status.ACTIVE, Maneuver.LEFT, 320, "", "Av. República", 0, nowMs, 0), nowMs, false, false); break;
            case CLEAR:
                p.clear = true;
                p.setMedia = true;
                p.setTrip = true;
                p.setLight = true;
                break;
            default:
                return null;
        }
        return p;
    }

    private static final long NAV_SESSION = 1L;

    /** Snapshot SIMULADO (simulated=true) de [ageMs] atrás. */
    private static NavigationSnapshot snap(Status st, Maneuver m, int meters, String action, String road, int exit, long nowMs, long ageMs) {
        return new NavigationSnapshot(NavigationSnapshot.Source.ANDROID_AUTO, st, m, meters, action, road, exit, nowMs - ageMs, NAV_SESSION, true);
    }

    /** Passa pela MESMA política da Home real: o modelo nunca é montado à mão. */
    private static void nav(Plan p, NavigationSnapshot s, long nowMs, boolean sessionLive, boolean suspended) {
        p.setNav = true;
        p.nav = NavigationUiPolicy.render(s, nowMs, NAV_SESSION, sessionLive, suspended);
    }

    /** Viagem curta de 5 km/10 min com combustível medido a {@code kmPerL} contra a referência semanal SIMULADA de 10 km/L. */
    private static void eco(Plan p, long nowMs, double kmPerL) {
        p.setTrip = true;
        p.trip = DemoTripState.fixtureTrip(nowMs, 5.0, kmPerL, 10 * MIN, 0, null);
        p.week = DemoTripState.fixtureWeek(nowMs);
        p.sim = "base,speed=45,rpm=1800";   // snapshot simulated=true: o EcoWeekly só compara mundo simulado com viagem simulada
    }

    private static void trip(Plan p, long nowMs, Double price) {
        p.setTrip = true;
        p.trip = DemoTripState.fixtureTrip(nowMs, 18.4, 11.2, 34 * MIN, 8 * MIN, price);
        p.week = DemoTripState.fixtureWeek(nowMs);
        p.sim = "base,speed=48,rpm=1900";
    }

    /**
     * Aplica as camadas de MEMÓRIA do plano (mídia/leve/viagem). O veículo (plan.sim), a tela e o {@code Motion} ficam com quem chama
     * (dependem de Android). Notifica os ouvintes de {@link DemoState} uma vez, com a viagem já gravada.
     */
    public static void applyMemory(Plan p) {
        if (p.clear) {
            DemoTripState.clear();
            DemoState.clear();
            return;
        }
        if (p.setTrip) DemoTripState.set(p.trip, p.week);
        if (p.setNav) DemoState.setNav(p.nav);
        AaMediaUi m = p.setMedia ? p.media : DemoState.media();
        boolean light = p.setLight ? p.light : DemoState.lightMotion();
        DemoState.set(p.label, m, light);
    }
}
