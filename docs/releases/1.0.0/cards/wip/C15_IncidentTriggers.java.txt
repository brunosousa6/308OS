package br.os308.shell.diagnostics;

import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.provider.Settings;

import java.util.EnumMap;

import br.os308.shell.keys.WheelControl;
import br.os308.shell.keys.WheelEvent;
import br.os308.shell.keys.WheelGestureInterpreter;
import br.os308.shell.keys.WheelProfileStore;
import br.os308.shell.keys.WheelRouteCoordinator.Decision;
import br.os308.shell.keys.WheelRouteCoordinator.Destination;
import br.os308.shell.media.NwdMediaDecode;
import br.os308.shell.projection.AaUpdateHold;
import br.os308.shell.projection.EmbeddedAaProjection;
import br.os308.shell.projection.ProjectionBackend.State;
import br.os308.shell.projection.ProjectionHub;
import br.os308.shell.vehicle.BluetoothTransport;
import br.os308.shell.vehicle.Obd2VehicleProvider;
import br.os308.shell.vehicle.ObdCause;
import br.os308.shell.vehicle.ObdLinkState;
import br.os308.shell.vehicle.SettingsMcuState;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleProvider;

/** Detecta transições nas fontes observadas pelo Shell. Toda a lógica roda no worker da BlackBox. */
final class IncidentTriggers {
    static final long DEBOUNCE_MS = 60_000L;

    enum Kind {
        MANUAL(null),
        OBD_TIMEOUT("OBD_TIMEOUT", IncidentTrigger.OBD_AGE),
        BT_DISCONNECTED("BT_DISCONNECTED"),
        BT_STACK_RESTART(null),
        AA_DISCONNECTED("AA_DISCONNECTED"),
        LOW_VOLTAGE("LOW_VOLTAGE"),
        HIGH_VOLTAGE(null),
        WHEEL_DOUBLE_TAP("WHEEL_DOUBLE_TAP", IncidentTrigger.WHEEL_DOUBLE_TAP),
        UNEXPECTED_REBOOT(null);

        final String event;
        final IncidentTrigger existing;

        Kind(String event) { this(event, null); }
        Kind(String event, IncidentTrigger existing) {
            this.event = event;
            this.existing = existing;
        }
    }

    interface Sink { boolean trigger(Kind kind, String source); }

    private final Sink sink;
    private final EnumMap<Kind, Long> last = new EnumMap<>(Kind.class);
    private ObdCause previousCause;
    private boolean ecuResponding;
    private boolean sppConnected;
    private int adapterState = BluetoothAdapter.ERROR;
    private boolean adapterWasOn;
    private long adapterOffAt = -1;
    private boolean mediaConnected;
    private State aaState;
    private Obd2VehicleProvider observedObd;
    private EmbeddedAaProjection observedAa;
    private Decision lastWheel;

    IncidentTriggers(Sink sink) { this.sink = sink; }

    boolean fire(Kind kind, String source, long now) {
        Long previous = last.get(kind);
        if (previous != null && now - previous < DEBOUNCE_MS) return false;
        if (!sink.trigger(kind, source)) return false;
        last.put(kind, now);
        return true;
    }

    void obd(ObdLinkState state, ObdCause cause, boolean responding, boolean bluetooth,
             boolean simulated, long now) {
        if (simulated || state == null) {
            previousCause = null;
            ecuResponding = false;
            sppConnected = false;
            return;
        }
        boolean timeout = cause == ObdCause.CONNECT_TIMEOUT || cause == ObdCause.WRITE_TIMEOUT
                || cause == ObdCause.ADAPTER_TIMEOUT;
        boolean intentional = state == ObdLinkState.STANDBY || state == ObdLinkState.OTHER_INSTANCE
                || cause == ObdCause.CANCELLED || cause == ObdCause.SETTLING
                || state == ObdLinkState.CALL_ACTIVE || cause == ObdCause.CALL_ACTIVE;
        boolean ended = cause == ObdCause.EOF || cause == ObdCause.PEER_CLOSED
                || cause == ObdCause.BT_UNAVAILABLE;
        if (bluetooth && (ended && cause != previousCause || sppConnected && !intentional
                && state != ObdLinkState.CONNECTED && state != ObdLinkState.VERIFYING_ELM)) {
            fire(Kind.BT_DISCONNECTED, "spp", now);
        }
        if (timeout && cause != previousCause || ecuResponding && !responding && !intentional) {
            fire(Kind.OBD_TIMEOUT, "obd", now);
        }
        if (state != ObdLinkState.CALL_ACTIVE) {
            ecuResponding = responding && !intentional;
            sppConnected = bluetooth && state == ObdLinkState.CONNECTED;
        }
        previousCause = cause;
    }

    void adapter(int state, long now) {
        if (state == BluetoothAdapter.ERROR) {
            adapterWasOn = false;
            adapterOffAt = -1;
        } else if (state == BluetoothAdapter.STATE_OFF && adapterState != state && adapterWasOn) {
            adapterOffAt = now;
            fire(Kind.BT_DISCONNECTED, "adaptador_bluetooth", now);
        } else if (state == BluetoothAdapter.STATE_ON) {
            if (adapterOffAt >= 0 && now - adapterOffAt <= DEBOUNCE_MS) {
                fire(Kind.BT_STACK_RESTART, "ciclo_adaptador_bluetooth", now);
            }
            adapterOffAt = -1;
            adapterWasOn = true;
        }
        adapterState = state;
    }

    void media(NwdMediaDecode.A2dp state, long now) {
        if (state == NwdMediaDecode.A2dp.DISCONNECTED && mediaConnected) {
            fire(Kind.BT_DISCONNECTED, "a2dp", now);
        }
        if (state != NwdMediaDecode.A2dp.CONNECTING) {
            mediaConnected = state == NwdMediaDecode.A2dp.CONNECTED || state == NwdMediaDecode.A2dp.PLAYING;
        }
    }

    void aa(State state, boolean intentional, long now) {
        if (aaState == State.CONNECTED && !intentional
                && (state == State.DISCONNECTED || state == State.FAILED)) {
            fire(Kind.AA_DISCONNECTED, "android_auto", now);
        }
        aaState = state;
    }

    void sample(Context app, long now) {
        sampleObd(now);

        int state = BluetoothAdapter.ERROR;
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter != null) state = adapter.getState();
        } catch (SecurityException ignored) { }
        adapter(state, now);
        String a2dp = Settings.System.getString(app.getContentResolver(), NwdMediaDecode.KEY_BT_A2DP_STATE);
        media(NwdMediaDecode.a2dp(a2dp), now);

        ProjectionHub hub = ProjectionHub.peek();
        EmbeddedAaProjection active = hub == null ? null : hub.activeEmbedded();
        if (active != observedAa) aa(null, true, now);
        observedAa = active;
        if (active != null && !active.simulated()) {
            State current;
            String detail;
            synchronized (active) {
                current = active.state();
                detail = active.detail();
            }
            boolean intentional = AaUpdateHold.isHeld(now)
                    || detail.startsWith("Sessão encerrada pelo Shell.")
                    || detail.startsWith("Atualização em preparação");
            aa(current, intentional, now);
        }
        sampleWheel(now);
    }

    private void sampleObd(long now) {
        VehicleApi api = VehicleApi.peek();
        VehicleProvider active = api == null ? null : api.active();
        Obd2VehicleProvider provider = active instanceof Obd2VehicleProvider
                ? (Obd2VehicleProvider) active : null;
        if (provider != observedObd) obd(null, null, false, false, false, now);
        observedObd = provider;
        Obd2VehicleProvider.ObdInfo info = provider == null ? null : provider.lastInfo();
        if (info != null) {
            obd(provider.linkState(), info.cause, info.ecuResponding,
                    provider.transport() instanceof BluetoothTransport, provider.isSimulated(), now);
        }
    }

    private void sampleWheel(long now) {
        WheelControl wheel = WheelControl.get();
        if (wheel == null) return;
        WheelProfileStore.Profile profile = wheel.profileStore().current();
        java.util.List<Decision> decisions = wheel.coordinator().recentDecisions();
        if (decisions.isEmpty()) return;
        int previous = decisions.indexOf(lastWheel);
        for (int i = previous + 1; i < decisions.size(); i++) {
            Decision decision = decisions.get(i);
            WheelEvent first = decision.gesto.firstEvent;
            if (decision.gesto.type != WheelGestureInterpreter.Type.DOUBLE
                    || first.provenance == WheelEvent.Provenance.SYNTHETIC
                    || first.provenance == WheelEvent.Provenance.REPLAY
                    || decision.destino != Destination.AA && decision.destino != Destination.LOCAL) continue;
            String action = profile.bindings.get(new WheelProfileStore.BindingKey(
                    first.logicalKey, WheelProfileStore.GESTURE_DOUBLE, first.role));
            if (action != null && action.equals(decision.actionId)) {
                fire(Kind.WHEEL_DOUBLE_TAP, "volante", now);
            }
        }
        lastWheel = decisions.get(decisions.size() - 1);
    }

    static Boolean centralActive(SettingsMcuState source) {
        Integer state = source.mcuState();
        if (state == null || state != 0 && state != 1) return null;
        return state == 1;
    }
}
