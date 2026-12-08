package br.os308.shell.visual;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Map;

import br.os308.shell.BuildConfig;
import br.os308.shell.MainActivity;
import br.os308.shell.media.CallStateHub;
import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NwdMediaDecode;
import br.os308.shell.projection.AaMode;
import br.os308.shell.projection.AaModeController;
import br.os308.shell.projection.AaSignals;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.projection.ProjectionHub;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.CallState;
import br.os308.shell.vehicle.NwdTripFrame;
import br.os308.shell.vehicle.NwdTripStore;
import br.os308.shell.vehicle.RaiseTrip;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.widget.AaSurfaceView;

/** State for one visual case. The instrumentation owns the lifetime and always closes it in its finally block. */
final class AaRaiseVisualFixture {
    private static final String TARGET = "br.os308.shell.eval";
    private static final String AA_LABEL = "SIMULADO · superfície de teste";
    private static final String FM = "Rádio FM";
    private static final String BT = "Bluetooth";
    private static final long RAISE_CLOCK_MS = 180_000L;
    private static final long RAISE_AGE_MS = 120_000L;

    private static AaRaiseVisualFixture active;

    private final String id;
    private final String variant;
    private final ArrayDeque<Runnable> undo = new ArrayDeque<>();
    private final AaModeController modes = AaModeController.get();
    private MainActivity host;
    private VisualAaEngine engine;
    private EmbeddedAaProjection projection;
    private CallStateHub callHub;
    private TextView badge;

    private AaRaiseVisualFixture(String id, String variant) {
        this.id = id;
        this.variant = variant;
    }

    static boolean supports(String id) {
        return "UI-21".equals(id) || "UI-22".equals(id) || "UI-03".equals(id) || "UI-04".equals(id) || "UI-09".equals(id) || "UI-10".equals(id)
                || "UI-11".equals(id) || "UI-14".equals(id) || "UI-15".equals(id)
                || "UI-16".equals(id) || "UI-18".equals(id) || "UI-19".equals(id);
    }

    static AaRaiseVisualFixture install(String id, String requested) {
        onMain();
        need(BuildConfig.SIM_PANEL && TARGET.equals(BuildConfig.APPLICATION_ID) && Build.VERSION.SDK_INT == 25,
                "fixture restrita ao flavor Eval API 25");
        need(active == null, "estado simulado ainda instalado");
        if (!supports(id)) throw new IllegalArgumentException("caso fora do fixture AA/Raise: " + id);
        AaRaiseVisualFixture fixture = new AaRaiseVisualFixture(id, normalize(id, requested));
        active = fixture;
        try {
            if (fixture.isProjection()) fixture.installProjection();
            if ("UI-18".equals(id) || "UI-19".equals(id)) fixture.installRaise();
            if ("UI-21".equals(id) || "UI-22".equals(id)) fixture.installGrades();
            return fixture;
        } catch (RuntimeException | Error failure) {
            try {
                cleanup();
            } catch (RuntimeException | Error cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    private static String normalize(String id, String variant) {
        boolean useDefault = variant == null || variant.isEmpty() || "default".equals(variant);
        switch (id) {
            case "UI-03":
            case "UI-04":
            case "UI-10":
            case "UI-11":
                if (useDefault) return "UI-11".equals(id) ? "inverted" : "normal";
                if ("normal".equals(variant) || "inverted".equals(variant)) return variant;
                break;
            case "UI-21":
            case "UI-22":
                if (useDefault) return "live";
                if ("live".equals(variant) || "stale".equals(variant) || "held".equals(variant)) return variant;
                break;
            case "UI-14":
                if (useDefault || "fm".equals(variant)) return "fm";
                if ("bt".equals(variant)) return variant;
                break;
            case "UI-16":
                if (useDefault || "call".equals(variant)) return "call";
                if ("reverse".equals(variant)) return variant;
                break;
            case "UI-19":
                if (useDefault || "missing".equals(variant)) return "missing";
                if ("incomplete".equals(variant)) return variant;
                break;
            default:
                if (useDefault) return "default";
        }
        throw new IllegalArgumentException("variante desconhecida para " + id + ": " + variant);
    }

    private boolean isProjection() {
        return "UI-21".equals(id) || "UI-03".equals(id) || "UI-04".equals(id) || "UI-09".equals(id) || "UI-10".equals(id)
                || "UI-11".equals(id) || "UI-15".equals(id) || "UI-16".equals(id);
    }

    private void installProjection() {
        AaMode savedMode = modes.mode();
        AaMode savedPref = modes.pref();
        boolean savedInversion = modes.inverted();
        boolean savedScale = modes.scaleFit();
        boolean savedKeep = (Boolean) read(AaModeController.class, modes, "keepFocus");
        undo.push(() -> {
            modes.configure(savedPref.id, savedInversion, savedKeep ? "keep" : "release", savedScale ? "scale" : "crop");
            modes.setMode(savedMode);
            need(modes.mode() == savedMode && modes.pref() == savedPref && modes.inverted() == savedInversion,
                    "estado do singleton de modo não foi restaurado");
        });

        // The production hub can only be given an alternate backend through its constructor.
        // Save the previous reference and the two shared media registrations before constructing the fake backend.
        ProjectionHub previousHub = ProjectionHub.peek();
        MediaCommandRouter router = MediaCommandRouter.shared();
        Map<?, ?> sinks = (Map<?, ?>) read(MediaCommandRouter.class, router, "sinks");
        MediaCommandRouter.Sink previousSink = (MediaCommandRouter.Sink) sinks.get(MediaCommand.Target.AA);
        Object previousProbe = read(MediaCommandRouter.class, router, "aaPlaying");
        undo.push(() -> {
            write(ProjectionHub.class, null, "instance", previousHub);
            router.setSink(MediaCommand.Target.AA, previousSink);
            write(MediaCommandRouter.class, router, "aaPlaying", previousProbe);
            need(ProjectionHub.peek() == previousHub && sinks.get(MediaCommand.Target.AA) == previousSink
                            && read(MediaCommandRouter.class, router, "aaPlaying") == previousProbe,
                    "registro de projeção não foi restaurado");
        });

        CallStateHub sharedCalls = CallStateHub.shared();
        CallStateHub.Snapshot previousCall = sharedCalls.snapshot();
        boolean previousCallListeners = sharedCalls.hasListeners();
        callHub = new CallStateHub(SystemClock::elapsedRealtime);
        engine = new VisualAaEngine(callHub);
        projection = new EmbeddedAaProjection(engine);
        ProjectionHub testHub = new ProjectionHub(SystemClock::elapsedRealtime, projection);
        write(ProjectionHub.class, null, "instance", testHub);
        undo.push(() -> {
            projection.disconnect();
            projection.onDeselected();
            need(!engine.bound() && !callHub.hasListeners() && !projection.sessionLive() && !engine.surfaceAttached,
                    "motor ou listener simulado continuou ativo");
            need(sharedCalls.snapshot() == previousCall && sharedCalls.hasListeners() == previousCallListeners,
                    "hub compartilhado de chamada foi alterado");
        });
        engine.bind(projection);
        projection.onBound();
        engine.reportRunning(projection);
    }

    private void installRaise() {
        NwdTripStore isolated = new NwdTripStore(() -> RAISE_CLOCK_MS);
        if ("UI-18".equals(id)) {
            // FD type 34: consumption 8.3 L/100 km, average speed 32 km/h, distance 314 km.
            putRaise(isolated, "FD093400530020013AEB", RAISE_CLOCK_MS - RAISE_AGE_MS);
        } else if ("incomplete".equals(variant)) {
            // FD type 35: invalid consumption and speed sentinels, valid distance 271 km.
            putRaise(isolated, "FD0935FFFFFFFF010F4A", RAISE_CLOCK_MS);
        }
        need(isolated.save() == null, "o quadro simulado entrou no formato persistente");
        BoardFeed feed = BoardFeed.get();
        BoardModel model = feed.model();
        Object previousStore = read(BoardModel.class, model, "raiseStore");
        NwdTripStore shared = NwdTripStore.get();
        int previousCount = shared.count();
        undo.push(() -> {
            isolated.clear();
            model.setRaiseStore((NwdTripStore) previousStore);
            feed.refresh();
            need(read(BoardModel.class, model, "raiseStore") == previousStore && shared.count() == previousCount
                            && isolated.count() == 0,
                    "o store original de Raise não foi restaurado");
        });
        model.setRaiseStore(isolated);
        feed.refresh();
    }

    private final java.util.concurrent.atomic.AtomicLong gradeClock = new java.util.concurrent.atomic.AtomicLong(RAISE_CLOCK_MS);

    /**
     * V6 U1 (AVD, NÃO é dado real): quadros FD sintéticos gravados como NÃO simulados só para exercitar os rótulos de fonte/grau
     * (confirmado/provável) do AA e do Dividido; a tela leva o selo de simulação. Armazenamento isolado, nunca salvo, restaurado na limpeza.
     */
    private void installGrades() {
        NwdTripStore isolated = new NwdTripStore(gradeClock::get);
        boolean stale = "stale".equals(variant);
        long at = stale ? RAISE_CLOCK_MS - RAISE_AGE_MS : RAISE_CLOCK_MS;
        if (stale) gradeClock.set(RAISE_CLOCK_MS + RAISE_AGE_MS);
        for (String hex : new String[] {"FD0E33FFFF008C199900000000007D", "FD093400610032003D0D", "FD093500A1001505F1EA"}) {
            NwdTripFrame frame = NwdTripFrame.fromLog("SourceFile--distribution--1------" + hex);
            need(frame != null, "quadro sintético inválido");
            isolated.put(frame, at, false);
        }
        BoardFeed feed = BoardFeed.get();
        BoardModel model = feed.model();
        Object previousStore = read(BoardModel.class, model, "raiseStore");
        undo.push(() -> { isolated.clear(); model.setRaiseStore((NwdTripStore) previousStore); feed.refresh(); });
        model.setRaiseStore(isolated);
        feed.refresh();
    }

    private void verifyGrades() {
        View root = decor();
        if ("held".equals(variant)) {   // ao vivo exibido; agora o quadro vence e a histerese segura o valor ("retido")
            gradeClock.set(RAISE_CLOCK_MS + RAISE_AGE_MS);
            BoardFeed.get().refresh();
            SystemClock.sleep(1100L);
        }
        if ("UI-22".equals(id)) {   // o Dividido só relê a média em onVehicle: empurra o último snapshot (ou vazio) para a tela
            Object screen = ((Map<?, ?>) read(MainActivity.class, host, "screens")).get("splitmedia");
            br.os308.shell.vehicle.VehicleSnapshot last = VehicleApi.get().last();
            ((br.os308.shell.screens.SplitScreen) screen).onVehicle(last != null ? last : new br.os308.shell.vehicle.VehicleSnapshot());
        }
        needText(root, "UI-21".equals(id) ? "Média · Trip A" : "Consumo médio", false);
        attachTopBadge("SIMULAÇÃO AVD · quadro Raise sintético (não é dado real)");
    }

    private static void putRaise(NwdTripStore store, String hex, long atMs) {
        NwdTripFrame frame = NwdTripFrame.fromLog("SourceFile--distribution--1------" + hex);
        need(frame != null, "quadro sintético Raise inválido");
        store.put(frame, atMs, true);
    }

    void apply(Activity activity) {
        onMain();
        need(active == this && activity instanceof MainActivity && TARGET.equals(activity.getPackageName()),
                "Activity inválida para fixture");
        host = (MainActivity) activity;
        switch (id) {
            case "UI-22":
                break;
            case "UI-03":
            case "UI-04":
            case "UI-10":
            case "UI-11":
            case "UI-15":
            case "UI-21":
                applyProjection();
                break;
            case "UI-09":
            case "UI-16":
                modes.setMode(AaMode.MINIMIZED);
                host.applyAaStrategy();
                if ("call".equals(variant)) {
                    need(callHub.update(CallState.ACTIVE, SystemClock.elapsedRealtime()), "chamada simulada recusada");
                }
                host.show("home");
                break;
            case "UI-14":
                installAudio();
                host.show("eq");
                break;
            default:
                host.show("tripab");
                click("UI-18".equals(id) ? "Trip A" : "Trip B");
        }
    }

    private void applyProjection() {
        boolean inverted = "inverted".equals(variant);
        modes.setInverted(inverted);
        host.setAaMode(AaMode.SPLIT);
        need(modes.mode() == AaMode.SPLIT && projection.sessionLive(), "sessão simulada não dividiu");
        host.setAaMode(AaMode.FULL);
        need(modes.mode() == AaMode.FULL && projection.sessionLive(), "sessão simulada não expandiu");
        host.setAaMode(AaMode.MINIMIZED);
        need(modes.mode() == AaMode.MINIMIZED && projection.sessionLive()
                        && !modes.surfaceAllowed(projection.wantsSurface(), projection.isSuspended()),
                "minimizar expôs uma Surface ou encerrou a sessão");
        host.setAaMode("UI-15".equals(id) ? AaMode.FULL : AaMode.SPLIT);
    }

    private void installAudio() {
        boolean fm = "fm".equals(variant);
        MediaHub media = MediaHub.get(host);
        Object monitor = read(MediaHub.class, media, "nwd");
        Class<?> type = monitor.getClass();
        change(MediaHub.class, media, "radioFreqRequested", true);
        change(type, monitor, "freqLabel", fm ? "96,5 MHz" : null);
        change(type, monitor, "call", NwdMediaDecode.Call.NONE);
        change(type, monitor, "a2dp", fm ? NwdMediaDecode.A2dp.UNKNOWN : NwdMediaDecode.A2dp.PLAYING);
        change(type, monitor, "radioSource", fm);
        need(media.current().pick == (fm ? NwdMediaDecode.Pick.RADIO : NwdMediaDecode.Pick.BLUETOOTH),
                "fonte simulada não assumiu o caminho de leitura");
    }

    void verify(Activity activity) {
        onMain();
        need(active == this && activity == host, "verificação sem aplicação do fixture");
        switch (id) {
            case "UI-21":
            case "UI-22":
                verifyGrades();
                break;
            case "UI-03":
            case "UI-04":
            case "UI-10":
            case "UI-11":
            case "UI-15":
                verifyProjection();
                break;
            case "UI-09":
                need(modes.mode() == AaMode.MINIMIZED && projection.sessionLive() && shownSurface(decor()) == null,
                        "Android Auto minimizado deveria estar ativo sem Surface");
                break;
            case "UI-16":
                verifyBlock();
                break;
            case "UI-14":
                verifyAudio();
                break;
            default:
                verifyRaise();
        }
    }

    private void verifyProjection() {
        View root = decor();
        AaSurfaceView surface = shownSurface(root);
        need(surface != null && engine.surfaceAttached && engine.paintCount > 0 && projection.sessionLive(),
                "Surface de teste não foi criada e preenchida");
        FrameLayout box = (FrameLayout) surface.getParent();
        attachBadge(box, AA_LABEL, Gravity.CENTER);
        if ("UI-15".equals(id)) {
            need(modes.mode() == AaMode.FULL && box.getWidth() == root.getWidth(), "modo cheio fora da geometria esperada");
            TextView split = fullControl(root, "Dividir");
            fullControl(root, "Minimizar");
            int sent = engine.touches;
            tap(box, false);
            need(engine.touches >= sent + 2, "toque sintético da Surface não chegou à costura simulada");
            sent = engine.touches;
            tap(split, true);
            need(engine.touches == sent && modes.mode() == AaMode.FULL,
                    "controle do Shell repassou toque à Surface simulada");
        } else {
            ViewGroup layer = (ViewGroup) box.getParent();
            boolean inverted = "inverted".equals(variant);
            need(modes.mode() == AaMode.SPLIT && layer.getChildCount() == 2 && layer.getChildAt(inverted ? 1 : 0) == box,
                    "ordem dos lados no modo dividido não corresponde à variante");
            int expected = AaModeController.splitWidths(layer.getWidth())[0];
            need(Math.abs(box.getWidth() - expected) <= 2, "largura da projeção difere da proporção do Shell");
            View column = layer.getChildAt(inverted ? 0 : 1);
            needText(column, "Minha viagem", true);
            needText(column, "Distância", true);
            needText(column, "Consumo médio", true);
            needText(column, "Duração", true);
            needText(column, "Inverter", true);
            needText(column, "Expandir", true);
            needText(column, "Minimizar", true);
        }
    }

    private void verifyBlock() {
        boolean reversing = "reverse".equals(variant);
        need(AaSignals.reverseActive(VehicleApi.get().bodySnapshot()) == reversing, "ré não corresponde à variante");
        need(engine.reverse == reversing && engine.call != reversing, "máscaras de chamada e ré não estão isoladas");
        host.setAaMode(AaMode.FULL);
        String reason = reversing ? "ré engatada" : "chamada em curso";
        need(modes.mode() == AaMode.MINIMIZED && projection.sessionLive() && host.aaBlockNote() != null
                        && host.aaBlockNote().contains(reason),
                "bloqueio alterou modo, sessão ou motivo");
        host.show("home");
        needText(decor(), reason, false);
        need(shownSurface(decor()) == null, "bloqueio mostrou uma Surface");
        attachTopBadge("SIMULADO · " + (reversing ? "ré" : "chamada"));
    }

    private void verifyAudio() {
        String source = "fm".equals(variant) ? FM : BT;
        needText(decor(), source + ": sem DSP", false);
        TextView title = needText(decor(), source, true);
        ViewGroup card = (ViewGroup) title.getParent().getParent();
        needText(card, "SEM DSP", true);
        needText(card, "EM USO", true);
        needText(card, "O DSP do app não está nesta rota.", false);
        card.requestRectangleOnScreen(new android.graphics.Rect(0, 0, card.getWidth(), card.getHeight()), true);
        attachTopBadge("SIMULADO · " + source);
    }

    private void verifyRaise() {
        RaiseTrip raise = BoardFeed.get().model().raise();
        View root = decor();
        needText(root, "Origem: Peugeot original (Raise)", false);
        if ("UI-18".equals(id)) {
            needText(root, "Computador original · Trip A", true);
            needText(root, "vencido há 2 min", false);
            need(raise.aKm.simulated && raise.aKm.state == BoardModel.State.STALE && raise.aKm.ageMs == RAISE_AGE_MS,
                    "Trip A perdeu origem simulada ou idade");
        } else {
            needText(root, "Computador original · Trip B", true);
            needText(root, "—", true);
            need(raise.bAvg.state == BoardModel.State.MISSING && raise.bSpeed.state == BoardModel.State.MISSING,
                    "Trip B inventou valores ausentes");
            need(raise.bKm.state == ("missing".equals(variant) ? BoardModel.State.MISSING : BoardModel.State.LIVE),
                    "ausência e quadro parcial de Trip B foram confundidos");
        }
        attachTopBadge("SIMULADO · Raise");
    }

    static void cleanup() {
        onMain();
        AaRaiseVisualFixture fixture = active;
        if (fixture == null) return;
        RuntimeException failure = null;
        try {
            if (fixture.host != null) {
                if (fixture.badge != null) ((ViewGroup) fixture.badge.getParent()).removeView(fixture.badge);
                fixture.host.show("home");
            }
        } catch (RuntimeException e) {
            failure = e;
        } finally {
            while (!fixture.undo.isEmpty()) {
                try {
                    fixture.undo.pop().run();
                } catch (RuntimeException e) {
                    if (failure == null) failure = e;
                    else failure.addSuppressed(e);
                }
            }
            active = null;
        }
        if (failure != null) throw failure;
        // Keep this check free of UI side effects: a failure still lets the runner restore its theme and vehicle source.
        need(active == null, "fixture ativa após limpeza");
    }

    private void change(Class<?> type, Object owner, String name, Object value) {
        Object previous = read(type, owner, name);
        undo.push(() -> {
            write(type, owner, name, previous);
            need(java.util.Objects.equals(read(type, owner, name), previous), "campo não restaurado: " + name);
        });
        write(type, owner, name, value);
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Object read(Class<?> type, Object owner, String name) {
        try {
            return field(type, name).get(owner);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(type.getSimpleName() + "." + name, e);
        }
    }

    private static void write(Class<?> type, Object owner, String name, Object value) {
        try {
            field(type, name).set(owner, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(type.getSimpleName() + "." + name, e);
        }
    }

    private void attachBadge(ViewGroup root, String label, int gravity) {
        if (badge != null) return;
        badge = new TextView(host);
        badge.setText(label);
        badge.setTextSize(16);
        badge.setTextColor(Color.WHITE);
        badge.setBackgroundColor(0xFF70238A);
        badge.setPadding(12, 5, 12, 5);
        badge.setElevation(8f);
        FrameLayout.LayoutParams size = new FrameLayout.LayoutParams(-2, -2, gravity);
        size.setMargins(8, 8, 8, 8);
        root.addView(badge, size);
    }

    private void attachTopBadge(String label) {
        attachBadge((ViewGroup) decor(), label, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        badge.setTranslationX(135);
    }

    private View decor() {
        return host.getWindow().getDecorView();
    }

    private void click(String label) {
        need(needText(decor(), label, true).performClick(), "ação indisponível: " + label);
    }

    private void tap(View target, boolean cancel) {
        int[] point = new int[2];
        target.getLocationInWindow(point);
        float x = point[0] + target.getWidth() / 2f;
        float y = point[1] + target.getHeight() / 2f;
        long now = SystemClock.uptimeMillis();
        sendTouch(now, MotionEvent.ACTION_DOWN, x, y);
        sendTouch(now, cancel ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP, x, y);
    }

    private void sendTouch(long at, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(at, at, action, x, y, 0);
        try {
            host.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }

    private static TextView needText(View view, String label, boolean exact) {
        TextView found = text(view, label, exact);
        need(found != null, "texto visível ausente: " + label);
        return found;
    }

    private static TextView fullControl(View root, String label) {
        TextView button = visibleFullControl(root, label);
        need(button != null, "controle AA visível abaixo de 64 dp ou ausente: " + label);
        return button;
    }

    private static TextView visibleFullControl(View view, String label) {
        if (!view.isShown()) return null;
        if (view instanceof TextView && view.isClickable() && label.contentEquals(((TextView) view).getText())) {
            Rect bounds = new Rect();
            if (view.getGlobalVisibleRect(bounds) && bounds.height() >= 64 && bounds.top < 16) return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView button = visibleFullControl(group.getChildAt(i), label);
                if (button != null) return button;
            }
        }
        return null;
    }

    private static TextView text(View view, String label, boolean exact) {
        if (!view.isShown()) return null;
        if (view instanceof TextView) {
            TextView candidate = (TextView) view;
            String value = candidate.getText().toString();
            if (exact ? value.equals(label) : value.contains(label)) return candidate;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = text(group.getChildAt(i), label, exact);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static AaSurfaceView shownSurface(View view) {
        if (!view.isShown()) return null;
        if (view instanceof AaSurfaceView) return (AaSurfaceView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                AaSurfaceView found = shownSurface(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void onMain() {
        need(Looper.myLooper() == Looper.getMainLooper(), "fixture exige a thread principal");
    }

    private static void need(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
