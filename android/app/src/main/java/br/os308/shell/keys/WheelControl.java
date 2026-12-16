package br.os308.shell.keys;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.diagnostics.DiagnosticsHub;
import br.os308.shell.keys.WheelEvent.LogicalKey;
import br.os308.shell.keys.WheelEvent.Phase;
import br.os308.shell.keys.WheelEvent.Provenance;
import br.os308.shell.keys.WheelEvent.Role;
import br.os308.shell.keys.WheelGestureInterpreter.Gesture;
import br.os308.shell.keys.WheelGestureInterpreter.Type;
import br.os308.shell.keys.WheelRouteCoordinator.Decision;
import br.os308.shell.keys.WheelRouteCoordinator.Destination;
import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;
import br.os308.shell.media.MediaHub;
import br.os308.shell.media.NwdMediaDecode;
import br.os308.shell.projection.AaSignals;
import br.os308.shell.vehicle.VehicleApi;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Fluxo do volante na thread principal, compartilhado entre o receiver e a Activity. */
public final class WheelControl {
    private static volatile WheelControl instance;

    interface Scheduler {
        void postDelayed(Runnable task, long delayMs);
    }

    static final class State {
        final Role role;
        final boolean reversing, nativeA2dp, aaPaused;

        State(Role role, boolean reversing, boolean nativeA2dp, boolean aaPaused) {
            this.role = role;
            this.reversing = reversing;
            this.nativeA2dp = nativeA2dp;
            this.aaPaused = aaPaused;
        }
    }

    private final LongSupplier clock;
    private final Scheduler scheduler;
    private final Supplier<State> state;
    private final KeyEventAdapter.Forward forward;
    private final Provenance nwdProvenance;
    private final WheelEventNormalizer normalizer;
    private final WheelProfileStore profileStore;
    private final WheelRouteCoordinator coordinator;
    private final WheelGestureInterpreter immediate;
    private final EnumMap<Role, WheelGestureInterpreter> grouped = new EnumMap<>(Role.class);
    private final WheelGesturePolicy nwdCadence = new WheelGesturePolicy();
    private final Map<Long, Long> handledDownTimes = new HashMap<>();
    private final Map<Integer, Long> handledTrackTimes = new HashMap<>();

    public static synchronized void initialize(Context context, KeyValueStore.Writable prefs) {
        if (instance != null) return;
        Context app = context.getApplicationContext();
        Handler handler = new Handler(Looper.getMainLooper());
        MediaCommandRouter router = MediaCommandRouter.shared();
        instance = new WheelControl(prefs, SystemClock::elapsedRealtime, handler::postDelayed,
                () -> readState(app, router), router::dispatch, Provenance.FIELD,
                decision -> DiagnosticsHub.publish("wheel", "WHEEL", decisionPayload(decision)));
    }

    WheelControl(KeyValueStore.Writable prefs, LongSupplier clock, Scheduler scheduler, Supplier<State> state,
                 KeyEventAdapter.Forward forward, Provenance nwdProvenance, WheelRouteCoordinator.Listener listener) {
        this.clock = clock;
        this.scheduler = scheduler;
        this.state = state;
        this.forward = forward;
        this.nwdProvenance = nwdProvenance;
        normalizer = new WheelEventNormalizer(SteeringKeyMap.production());
        profileStore = new WheelProfileStore(prefs);
        coordinator = new WheelRouteCoordinator(clock, this::resolve, listener);
        immediate = new WheelGestureInterpreter(clock);
    }

    public static WheelControl get() { return instance; }
    public WheelEventNormalizer normalizer() { return normalizer; }
    public WheelRouteCoordinator coordinator() { return coordinator; }
    public WheelProfileStore profileStore() { return profileStore; }

    public static List<Decision> recentDecisions() {
        WheelControl wheel = get();
        return wheel == null ? Collections.emptyList() : wheel.coordinator.recentDecisions();
    }

    public boolean onAndroidKey(KeyEvent event) {
        int code = event.getKeyCode();
        WheelGesturePolicy.Kind kind = WheelGesturePolicy.kindOfAndroid(code);
        if (kind == WheelGesturePolicy.Kind.OTHER) return false;
        long identity = ((long) event.getDeviceId() << 32) | code;
        if (event.getAction() == KeyEvent.ACTION_UP) {
            Long handled = handledDownTimes.remove(identity);
            return handled != null && handled == event.getDownTime();
        }
        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
        if (event.getRepeatCount() != 0 && kind == WheelGesturePolicy.Kind.TRACK) {
            Long handled = handledDownTimes.get(identity);
            return handled != null && handled == event.getDownTime();
        }
        handledDownTimes.remove(identity);
        boolean handled = onAndroidDown(code, clock.getAsLong(), Provenance.UNKNOWN);
        if (handled) handledDownTimes.put(identity, event.getDownTime());
        return handled;
    }

    boolean onAndroidDown(int code, long nowMs, Provenance provenance) {
        if (!accepts(provenance)) return false;
        State current = state.get();
        return onAndroidDelivery(normalizer.fromAndroid(code, nowMs, provenance, current.role, Phase.DOWN),
                code, nowMs, current);
    }

    boolean onAa(int code, Integer keyType, long nowMs, WheelGesturePolicy.Source captureSource,
                 Provenance provenance) {
        if (!accepts(provenance) || (nwdProvenance == Provenance.FIELD
                && captureSource == WheelGesturePolicy.Source.SIMULATED)) return false;
        State current = state.get();
        return onAndroidDelivery(normalizer.fromAa(code, keyType, nowMs, captureSource, provenance, Phase.DOWN),
                code, nowMs, current);
    }

    private boolean accepts(Provenance provenance) {
        return nwdProvenance != Provenance.FIELD
                || (provenance != Provenance.SYNTHETIC && provenance != Provenance.REPLAY);
    }

    private boolean onAndroidDelivery(WheelEventNormalizer.Result result, int code, long nowMs, State current) {
        if (result.event == null) {
            Long handled = handledTrackTimes.get(code);
            return result.dropReason == WheelEventNormalizer.DropReason.DUP_CROSS_ROUTE
                    && handled != null && nowMs >= handled && nowMs - handled <= WheelGesturePolicy.DUP_MS;
        }
        return claimsKey(accept(result.event, current, WheelGesturePolicy.ACT));
    }

    String onNwd(int code, Integer type, long nowMs) {
        State current = state.get();
        WheelEventNormalizer.Result result = normalizer.fromNwd(code, type, nowMs, nwdProvenance, current.role);
        if (result.dropReason == WheelEventNormalizer.DropReason.DUP_CROSS_ROUTE) {
            return "DROP:" + result.dropReason;
        }
        WheelGesturePolicy.Decision cadence = nwdCadence.decide(nowMs, code, WheelGesturePolicy.kindOfNwd(code),
                WheelGesturePolicy.Source.NWD_BROADCAST, null);
        return result.event == null ? "-" : accept(result.event, current, cadence);
    }

    private String accept(WheelEvent event, State current, WheelGesturePolicy.Decision cadence) {
        String outcome = routeEvent(event, current, cadence);
        if (event.kind == WheelGesturePolicy.Kind.TRACK) {
            int code = androidTrackCode(event.logicalKey);
            if (claimsKey(outcome)) handledTrackTimes.put(code, event.tMs);
            else handledTrackTimes.remove(code);
        }
        return outcome;
    }

    private static boolean claimsKey(String outcome) {
        return "PENDING".equals(outcome) || outcome.startsWith("DELIVERED:");
    }

    private static int androidTrackCode(LogicalKey key) {
        switch (key) {
            case NEXT: return KeyEvent.KEYCODE_MEDIA_NEXT;
            case PREVIOUS: return KeyEvent.KEYCODE_MEDIA_PREVIOUS;
            case PLAY_PAUSE: return KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
            case PLAY: return KeyEvent.KEYCODE_MEDIA_PLAY;
            case PAUSE: return KeyEvent.KEYCODE_MEDIA_PAUSE;
            default: throw new IllegalArgumentException("Tecla fora do conjunto de mídia: " + key);
        }
    }

    private String routeEvent(WheelEvent event, State current, WheelGesturePolicy.Decision cadence) {
        LogicalKey key = event.logicalKey;
        boolean nativeKey = WheelGestureInterpreter.isNativeKey(key);
        boolean trackOwnedByA2dp = current.nativeA2dp && current.role == Role.AA
                && (key == LogicalKey.NEXT || key == LogicalKey.PREVIOUS);
        if (!nativeKey && canGroup(current) && !trackOwnedByA2dp && hasGroupedBinding(key, current.role)) {
            WheelGestureInterpreter interpreter = grouped.computeIfAbsent(current.role,
                    ignored -> new WheelGestureInterpreter(clock));
            dispatchReady(interpreter.onEvent(event), current);
            scheduler.postDelayed(() -> {
                List<Gesture> ready = interpreter.flush();
                if (!ready.isEmpty()) dispatchReady(ready, state.get());
            },
                    Math.max(0L, event.tMs + WheelGestureInterpreter.GROUP_WINDOW_MS - clock.getAsLong()));
            return "PENDING";
        }
        if (!nativeKey && !cadence.act()) return "DROP:" + cadence.reason;
        List<Gesture> ready = immediate.onEvent(event);
        // Fecha apenas o grupo deste toque. O coordenador mede a latência com o relógio real.
        if (ready.isEmpty()) ready = immediate.flush(event.tMs + WheelGestureInterpreter.GROUP_WINDOW_MS);
        return dispatch(ready.get(0), current);
    }

    private static boolean canGroup(State state) {
        return !state.reversing && (state.role == Role.AA || state.role == Role.LOCAL);
    }

    private boolean hasGroupedBinding(LogicalKey key, Role role) {
        return hasAction(key, Type.DOUBLE, role) || hasAction(key, Type.MULTI, role)
                || hasAction(key, Type.LONG, role);
    }

    private boolean hasAction(LogicalKey key, Type type, Role role) {
        return !WheelProfileStore.ACTION_NONE.equals(profileStore.resolve(key, type.name(), role));
    }

    private String resolve(LogicalKey key, Gesture gesture, Role role) {
        String action = profileStore.resolve(key, gesture.type.name(), role);
        // Se só outro gesto foi configurado, dois toques continuam valendo dois toques curtos.
        if (gesture.type == Type.DOUBLE && !profileStore.current().bindings.containsKey(
                new WheelProfileStore.BindingKey(key, Type.DOUBLE.name(), role))) {
            return profileStore.resolve(key, Type.SHORT.name(), role);
        }
        return action;
    }

    private void dispatchReady(List<Gesture> ready, State current) {
        for (Gesture gesture : ready) dispatch(gesture, current);
    }

    private String dispatch(Gesture gesture, State current) {
        Role role = current.role;
        if (role != gesture.firstEvent.role && canGroup(current)) role = Role.UNKNOWN;
        if (role == Role.AA && current.aaPaused && gesture.firstEvent.logicalKey != LogicalKey.PLAY_PAUSE) {
            role = Role.UNKNOWN;
        }
        Decision decision = coordinator.route(gesture, role, current.role == Role.CALL, current.reversing,
                current.nativeA2dp);
        if (decision.destino != Destination.AA && decision.destino != Destination.LOCAL) return "-";

        MediaCommand.Action action;
        try {
            action = MediaCommand.Action.valueOf(decision.actionId);
        } catch (IllegalArgumentException e) {
            return "DROP:UNSUPPORTED_ACTION";
        }
        // O sink tipado atual identifica STEERING como broadcast NWD.
        MediaCommand.Origin origin = decision.destino == Destination.AA
                && gesture.firstEvent.source != WheelEvent.Source.NWD_BROADCAST
                ? MediaCommand.Origin.CARD_AA : MediaCommand.Origin.STEERING;
        MediaCommand.Target target = decision.destino == Destination.AA
                ? MediaCommand.Target.AA : MediaCommand.Target.SESSION;
        boolean delivered = false;
        MediaCommandRouter.Result result = MediaCommandRouter.Result.IGNORED;
        for (int i = 0; i < decision.actionCount; i++) {
            result = forward.send(MediaCommand.of(action, origin, target));
            delivered |= result == MediaCommandRouter.Result.DELIVERED;
        }
        return (delivered ? MediaCommandRouter.Result.DELIVERED : result).name() + ":" + action;
    }

    static String decisionPayload(Decision decision) {
        return "origem=" + decision.origem + " destino=" + decision.destino
                + " latenciaMs=" + decision.latenciaMs + " motivo="
                + (decision.motivoDescarte == null ? "-" : decision.motivoDescarte);
    }

    private static State readState(Context app, MediaCommandRouter router) {
        MediaHub hub = MediaHub.get(app);
        MediaHub.NowPlaying playing = hub.current();
        Integer a2dpRaw = hub.control().readSetting(NwdMediaDecode.KEY_BT_A2DP_STATE);
        NwdMediaDecode.A2dp a2dp = NwdMediaDecode.a2dp(a2dpRaw == null ? null : a2dpRaw.toString());
        boolean aaPaused = !router.isAaPlaying() && router.isAaPaused();
        Role role;
        switch (playing.pick) {
            case CALL: role = Role.CALL; break;
            case RADIO: role = Role.FM; break;
            case BLUETOOTH: role = Role.BT_NATIVE; break;
            default:
                if (playing.playing) role = Role.LOCAL;
                else if (router.isAaPlaying() || aaPaused) role = Role.AA;
                else role = playing.sessionPackage == null ? Role.UNKNOWN : Role.LOCAL;
                break;
        }
        VehicleApi vehicle = VehicleApi.peek();
        boolean reversing = vehicle != null && AaSignals.reverseActive(vehicle.bodySnapshot());
        return new State(role, reversing, a2dp == NwdMediaDecode.A2dp.CONNECTED
                || a2dp == NwdMediaDecode.A2dp.PLAYING, aaPaused);
    }
}
