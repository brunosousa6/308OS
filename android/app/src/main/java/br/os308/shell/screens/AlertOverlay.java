package br.os308.shell.screens;

import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

import br.os308.shell.MainActivity;
import br.os308.shell.adas.RearHub;
import br.os308.shell.core.OverlayPolicy;
import br.os308.shell.core.Ui;
import br.os308.shell.radar.RadarAlertPolicy;
import br.os308.shell.radar.RadarHub;
import br.os308.shell.widget.RadarChip;
import br.os308.shell.widget.RearChip;
import br.os308.shell.vehicle.AlertHistory;
import br.os308.shell.vehicle.VehicleAlertController;
import br.os308.shell.vehicle.VehicleAlertController.Reason;
import br.os308.shell.vehicle.VehicleAlertController.Result;
import br.os308.shell.vehicle.VehicleAlertController.State;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleBodyState;
import br.os308.shell.vehicle.VehicleBodyState.Opening;
import br.os308.shell.vehicle.VehicleSnapshot;
import br.os308.shell.widget.VehicleGeometry;
import br.os308.shell.widget.VehicleInteractiveView;

/**
 * Popup global de aberturas, dentro do root do Shell (vale para todas as telas; NÃO sobrepõe apps externos, não usa
 * SYSTEM_ALERT_WINDOW/Accessibility/root, não abre Activity à força e não toca som). Reutiliza o carro vetorial
 * compacto e é movido pelo {@link VehicleAlertController} (puro): este objeto só traduz Result em Views.
 *
 * Modos: FULL (card central: sobe de baixo com fade/scale; porta abre em âmbar depois da entrada; saída curta),
 * BANNER (compacto, persistente, área superior segura, toque expande) e NONE. A UI reage a result.version e nunca a
 * cada snapshot. Temporizadores do controlador usam UM postDelayed (nextWakeMs - now); nada roda em repouso.
 * onPause cancela animações/callbacks e esconde tudo; onResume espera o primeiro snapshot FRESCO (evita um falso
 * "indisponível" por dado velho) e reavalia o estado atual, não apenas bordas.
 */
public final class AlertOverlay {
    private static final int ENTER_MS = 230, EXIT_MS = 200, DOOR_DELAY_MS = 220;
    private enum Mode { NONE, FULL, BANNER }

    private final MainActivity host;
    private final Ui ui;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final VehicleAlertController ctrl = new VehicleAlertController();
    private final FrameLayout layer;
    private final View scrim;
    private final LinearLayout card, banner;
    private final TextView title, list, status, bannerText;
    private final TextView simChip, bannerSim;
    private final VehicleInteractiveView car, miniCar;

    private Mode mode = Mode.NONE;
    private boolean resumed, awaitFresh;
    private int shownVersion = -1;
    private int gen;                          // invalida saídas animadas obsoletas
    private final RadarChip radarChip;
    private final RadarHub radarHub;
    private final RearHub rearHub;        // K15: desligado de fábrica nas duas versões
    private RadarAlertPolicy.Alert radarAlert = RadarAlertPolicy.NONE;
    private VehicleBodyState lastDisplay, lastBody;
    private VehicleAlertController.UiContext lastCtx;
    private String lastSource = "";

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            long now = System.currentTimeMillis();
            apply(ctrl.tick(now), now);
            reschedule(now);
        }
    };
    private final Runnable doorRun = new Runnable() {
        @Override public void run() {
            car.setAnimationsEnabled(true);
            if (lastDisplay != null) car.setBodyState(lastDisplay);
        }
    };

    public AlertOverlay(MainActivity host, Ui ui, FrameLayout root) {
        this.host = host;
        this.ui = ui;
        layer = new FrameLayout(host);
        layer.setVisibility(View.GONE);

        scrim = new View(host);
        scrim.setBackgroundColor(0x66000000);   // levemente escurecido, sem blur
        scrim.setVisibility(View.GONE);
        scrim.setOnClickListener(v -> collapse());
        layer.addView(scrim, Ui.fill());

        // ---- card central
        card = ui.row();
        card.setBackground(ui.cardBg(solid()));   // opaco: o popup não pode ficar translúcido sobre conteúdo
        card.setPadding(ui.dp(22), ui.dp(18), ui.dp(22), ui.dp(18));
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setClickable(true);                 // não deixa o toque vazar para a tela atrás
        card.setVisibility(View.GONE);
        car = new VehicleInteractiveView(host, ui.p);
        car.setCompact(true);
        card.addView(car, new LinearLayout.LayoutParams(ui.dp(190), ui.dp(234)));
        LinearLayout info = ui.col();
        simChip = ui.chip(simText(), 0xFFFFFFFF, 0xFF8E2DA8);   // faixa SIMULADO persistente
        info.addView(simChip, ui.wrap());
        title = ui.text("", 26, ui.p.text, true);
        info.addView(title, ui.margins(ui.matchW(), 0, 6, 0, 0));
        list = ui.text("", 20, ui.p.warn, true);
        info.addView(list, ui.margins(ui.matchW(), 0, 8, 0, 0));
        status = ui.text("", 16, ui.p.textDim, false);
        info.addView(status, ui.margins(ui.matchW(), 0, 8, 0, 0));
        TextView collapse = ui.button("Recolher", false, v -> collapse());
        collapse.setMinHeight(ui.dp(52));
        info.addView(collapse, ui.margins(ui.matchW(), 0, 14, 0, 0));
        card.addView(info, ui.margins(new LinearLayout.LayoutParams(ui.dp(340), ViewGroup.LayoutParams.WRAP_CONTENT), 20, 0, 0, 0));
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(ui.dp(600), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        layer.addView(card, cp);

        // ---- banner compacto persistente (barra superior: nunca sobre câmera nem controles)
        banner = ui.row();
        banner.setBackground(ui.cardBg(solid()));
        banner.setPadding(ui.dp(12), ui.dp(3), ui.dp(14), ui.dp(3));
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setClickable(true);
        banner.setOnClickListener(v -> expand());
        banner.setVisibility(View.GONE);
        miniCar = new VehicleInteractiveView(host, ui.p);
        miniCar.setCompact(true);
        banner.addView(miniCar, new LinearLayout.LayoutParams(ui.dp(34), ui.dp(42)));
        bannerText = ui.text("", 18, ui.p.warn, true);
        banner.addView(bannerText, ui.margins(ui.wrap(), 12, 0, 0, 0));
        bannerSim = ui.chip(simText(), 0xFFFFFFFF, 0xFF8E2DA8);
        banner.addView(bannerSim, ui.margins(ui.wrap(), 12, 0, 0, 0));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        bp.topMargin = ui.dp(1);   // cobre o relógio da barra superior: nunca o conteúdo da tela
        layer.addView(banner, bp);
        // C23 (D3): aviso de radar, 1 linha no topo do root (Home, mapa e projeção do AA embutida). Antes do layer: o popup de
        // aberturas fica por cima. Sem janela de sistema/permissão nova. Chave radar_enabled desligada = hub ocioso e chip GONE.
        radarChip = new RadarChip(ui);
        root.addView(radarChip.view(), radarChip.layoutParams(ui));
        radarHub = new RadarHub(host, host.prefs(), alert -> {
            radarAlert = alert;
            paintRadar();
        });
        // K15: faixas nas bordas, no mesmo encaixe do RadarChip (sem janela de sistema, sem capturar toque)
        final RearChip rearChip = new RearChip(ui, root);
        rearHub = new RearHub(host, host.prefs(), rearChip::show);
        root.addView(layer, Ui.fill());
    }

    /** C23: aviso de radar some com ré confirmada ou câmera ativa (mesma regra dos painéis do Shell: OverlayPolicy). */
    private void paintRadar() {
        VehicleAlertController.UiContext c = lastCtx;
        boolean ok = c == null || OverlayPolicy.panelAllowed(c.reverse, c.cameraActive);
        radarChip.show(radarAlert, ok);
    }

    private int solid() { return br.os308.shell.core.Palette.opaque(ui.p.bgTop); }

    private String simText() { return ui.theme.text("sim_label").toUpperCase(Locale.getDefault()); }

    // ------------------------------------------------------------------ ciclo de vida

    public void onResume() {
        resumed = true;
        awaitFresh = true;           // só reavalia com snapshot fresco (VehicleApi.refreshNow() o entrega em seguida)
        shownVersion = -1;
        radarHub.setVisible(true);   // C23: só liga algo com radar_enabled
        rearHub.setVisible(true);
    }

    public void onPause() {
        long now = System.currentTimeMillis();
        resumed = false;
        rearHub.setVisible(false);
        radarHub.setVisible(false);  // GPS do radar desligado e aviso apagado com o Shell fora de vista
        handler.removeCallbacks(tick);
        handler.removeCallbacks(doorRun);
        gen++;
        if (lastBody != null && lastCtx != null) {   // registra que o Shell saiu de primeiro plano (retomada reavalia o nível)
            VehicleAlertController.UiContext c = lastCtx;
            ctrl.update(lastBody, new VehicleAlertController.UiContext(false, c.motion, c.reverse, c.cameraActive, true, c.providerId), now);
        }
        killAnimations();
        mode = Mode.NONE;
        layer.setVisibility(View.GONE);
        scrim.setVisibility(View.GONE);
        card.setVisibility(View.GONE);
        banner.setVisibility(View.GONE);
    }

    private void killAnimations() {
        card.animate().cancel();
        banner.animate().cancel();
        scrim.animate().cancel();
        car.setAnimationsEnabled(false);
        miniCar.setAnimationsEnabled(false);
    }

    // ------------------------------------------------------------------ entrada de dados

    /**
     * Snapshot de CARROCERIA (ver {@code VehicleApi.bodySnapshot()}), entregue pela ponte de processo mesmo com o Shell
     * pausado (Android Auto). Pausado: só o controlador (parte pura) é alimentado, com o Shell fora de primeiro plano e sem
     * tocar em View, handler nem histórico; ao retomar, {@code awaitFresh} reavalia com snapshot fresco como antes.
     */
    public void onVehicle(VehicleSnapshot s) {
        if (s == null) return;
        long now = System.currentTimeMillis();
        String source = s.source != null && !s.source.isEmpty() ? s.source : VehicleApi.get().active().id();
        if (!resumed) {
            lastBody = VehicleBodyState.fromSnapshot(s);
            lastCtx = VehicleAlertController.UiContext.fromSnapshot(s, false, false, true, source);
            lastSource = source;
            ctrl.update(lastBody, lastCtx, now);
            return;
        }
        if (awaitFresh) {
            if (now - s.timestampMs > 2000) return;
            awaitFresh = false;
        }
        lastBody = VehicleBodyState.fromSnapshot(s);
        lastCtx = VehicleAlertController.UiContext.fromSnapshot(s, true, false, false, source);
        lastSource = source;
        if (radarChip.isShowing()) paintRadar();   // C23: ré/câmera esconde o aviso na hora
        apply(ctrl.update(lastBody, lastCtx, now), now);
        reschedule(now);
    }

    private void reschedule(long now) {
        handler.removeCallbacks(tick);
        long w = ctrl.nextWakeMs();
        if (w >= 0) handler.postDelayed(tick, Math.max(1, w - now));
    }

    private void collapse() {
        long now = System.currentTimeMillis();
        apply(ctrl.collapse(now), now);
        reschedule(now);
    }

    private void expand() {
        long now = System.currentTimeMillis();
        apply(ctrl.expand(now), now);
        reschedule(now);
    }

    /** O popup modal está visível (para o "voltar" recolher em vez de sair). */
    public boolean isModalShown() { return mode == Mode.FULL && card.getVisibility() == View.VISIBLE; }

    public boolean handleBack() {
        if (!isModalShown()) return false;
        collapse();
        return true;
    }

    // ------------------------------------------------------------------ Result -> Views

    private void apply(Result r, long now) {
        if (r.version == shownVersion) return;
        shownVersion = r.version;
        AlertHistory.get().onResult(r, now, lastSource);
        lastDisplay = r.display;

        Mode m = r.state == State.EXPANDED ? Mode.FULL
                : (r.state == State.COMPACT || (r.state == State.DEFERRED && r.bannerAllowed && r.reason == Reason.REVERSE_UNKNOWN)) ? Mode.BANNER
                : Mode.NONE;
        fillTexts(r);
        simChip.setVisibility(r.simulated ? View.VISIBLE : View.GONE);
        bannerSim.setVisibility(r.simulated ? View.VISIBLE : View.GONE);
        Mode prev = mode;
        mode = m;
        gen++;
        final int g = gen;
        if (m == Mode.FULL) {
            if (prev != Mode.FULL) enterCard(r);
            else car.setBodyState(r.display);
            if (prev == Mode.BANNER) hide(banner, g, false);
        } else if (m == Mode.BANNER) {
            miniCar.setAnimationsEnabled(false);
            miniCar.setBodyState(r.display);
            if (prev == Mode.FULL) hideCard(g);
            if (prev != Mode.BANNER) enterBanner();
        } else {
            if (prev == Mode.FULL) hideCard(g);
            if (prev == Mode.BANNER) hide(banner, g, true);
        }
    }

    private void fillTexts(Result r) {
        int open = r.openMask;
        String t;
        if (open != 0) t = VehicleBodyState.title(open);
        else if (r.unavailable) t = AlertHistory.UNAVAILABLE_TEXT;
        else if (r.allClosedConfirmed) t = VehicleBodyState.closedLabel(r.display.hoodMonitored(), true);   // capô não monitorado: ressalva
        else t = "Aberturas: parte sem dados";                 // nunca "verificadas" com abertura sem dado
        title.setText(t);
        bannerText.setText(open != 0 && !r.unavailable ? t : (r.unavailable ? AlertHistory.UNAVAILABLE_TEXT : t));
        StringBuilder b = new StringBuilder();
        if (Integer.bitCount(open) > 1) {
            for (Opening o : Opening.values()) if ((open & o.bit()) != 0) b.append("• ").append(o.openTitle()).append('\n');
        }
        list.setText(b.toString().trim());
        list.setVisibility(b.length() == 0 ? View.GONE : View.VISIBLE);
        String s;
        if (r.unavailable) s = "Sem dado atual das portas: o estado não pode ser confirmado.";
        else if (r.reason == Reason.MOVING) s = "Veículo em movimento.";
        else if (r.reason == Reason.SPEED_UNKNOWN) s = "Velocidade desconhecida: aviso compacto.";
        else if (r.unknownPresent) s = "Outras aberturas sem dado: não é possível afirmar que está tudo fechado.";
        else s = "Fecha sozinho quando a abertura for confirmada fechada.";
        status.setText(s);
    }

    private void enterCard(Result r) {
        handler.removeCallbacks(doorRun);
        scrim.animate().cancel();
        card.animate().cancel();
        layer.setVisibility(View.VISIBLE);
        scrim.setVisibility(View.VISIBLE);
        scrim.setAlpha(0f);
        card.setVisibility(View.VISIBLE);
        card.setAlpha(0f);
        card.setTranslationY(ui.dp(90));
        card.setScaleX(0.94f);
        card.setScaleY(0.94f);
        // carro entra fechado; a porta abre em âmbar logo depois do card (porta 300-400 ms)
        car.setAnimationsEnabled(false);
        car.setBodyState(closedOf(r.display));
        scrim.animate().alpha(1f).setDuration(ENTER_MS).start();
        card.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(ENTER_MS)
                .setInterpolator(new DecelerateInterpolator(1.6f)).start();
        handler.postDelayed(doorRun, DOOR_DELAY_MS);
    }

    private void enterBanner() {
        banner.animate().cancel();
        layer.setVisibility(View.VISIBLE);
        banner.setVisibility(View.VISIBLE);
        banner.setAlpha(0f);
        banner.setTranslationY(-ui.dp(18));
        banner.animate().alpha(1f).translationY(0f).setDuration(ENTER_MS - 30).setInterpolator(new DecelerateInterpolator()).start();
    }

    private void hideCard(final int g) {
        handler.removeCallbacks(doorRun);
        scrim.animate().cancel();
        card.animate().cancel();
        scrim.animate().alpha(0f).setDuration(EXIT_MS).start();
        card.animate().alpha(0f).translationY(ui.dp(40)).scaleX(0.97f).scaleY(0.97f).setDuration(EXIT_MS)
                .setInterpolator(new AccelerateInterpolator()).withEndAction(() -> {
                    if (mode == Mode.FULL) return;   // reaberto no meio da saída
                    card.setVisibility(View.GONE);
                    scrim.setVisibility(View.GONE);
                    car.setAnimationsEnabled(false);
                    if (mode == Mode.NONE) layer.setVisibility(View.GONE);
                }).start();
    }

    private void hide(final View v, final int g, final boolean maybeLayer) {
        v.animate().cancel();
        v.animate().alpha(0f).setDuration(EXIT_MS - 20).withEndAction(() -> {
            if (v == banner && mode == Mode.BANNER) return;   // voltou a ser banner
            v.setVisibility(View.GONE);
            if (maybeLayer && mode == Mode.NONE) layer.setVisibility(View.GONE);
        }).start();
    }

    private static VehicleBodyState closedOf(VehicleBodyState d) {
        VehicleBodyState.Builder b = d.toBuilder();
        for (Opening o : Opening.values()) b.opening(o, VehicleBodyState.Status.CLOSED);
        return b.build();
    }

    /** Camadas do carro no popup: compacto (sem luzes/sensores). Exposto para testes de integração/galeria. */
    static int popupLayers() { return VehicleGeometry.LAYERS_COMPACT; }
}
