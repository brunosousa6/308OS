package br.os308.shell.core;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Contrato Cockpit V3 (etapa 1): estado do menu de DEMONSTRAÇÃO (só flavor eval, {@code BuildConfig.SIM_PANEL}). O menu (SimPanel)
 * escreve; a Home V3 e o AaHomeCard leem. Tudo aqui é SIMULADO: nunca grava no banco real e nunca é usado no launcher.
 * {@link #media} != null substitui o estado real do Android Auto no card (o card mostra a faixa SIMULADO).
 * {@link #lightMotion} força o modo leve (sem animações) para a demonstração.
 */
public final class DemoState {
    public interface Listener { void onDemoChanged(); }

    private static volatile br.os308.shell.widget.AaMediaUi media;
    private static volatile boolean lightMotion;
    /** Orientação SIMULADA já passada por NavigationUiPolicy.render (pode ser HIDDEN); null = usar a real. */
    private static volatile br.os308.shell.navigation.NavigationUiPolicy.Model nav;
    private static volatile String scenario = "";
    private static final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    private DemoState() {}

    public static br.os308.shell.widget.AaMediaUi media() { return media; }
    public static boolean lightMotion() { return lightMotion; }
    public static br.os308.shell.navigation.NavigationUiPolicy.Model nav() { return nav; }

    /** Só aceita modelo simulado (simulated=true) ou oculto; qualquer outro é ignorado. Não notifica: quem chama notifica via {@link #set}. */
    public static void setNav(br.os308.shell.navigation.NavigationUiPolicy.Model m) {
        nav = m != null && (m.simulated || !m.visible()) ? m : null;
    }

    /** Nome do cenário ativo ("" = nenhum), para o selo SIMULADO e para os testes. */
    public static String scenario() { return scenario; }
    public static boolean active() { return !scenario.isEmpty(); }

    /** @param m mídia simulada (simulated=true obrigatório; senão é ignorada) ou null para voltar ao real. */
    public static void set(String name, br.os308.shell.widget.AaMediaUi m, boolean light) {
        scenario = name == null ? "" : name;
        media = m != null && m.simulated ? m : null;
        lightMotion = light;
        for (Listener l : listeners) l.onDemoChanged();
    }

    public static void clear() { nav = null; set("", null, false); }

    public static void addListener(Listener l) { if (l != null) listeners.addIfAbsent(l); }
    public static void removeListener(Listener l) { listeners.remove(l); }
}
