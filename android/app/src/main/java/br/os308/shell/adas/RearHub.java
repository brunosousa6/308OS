package br.os308.shell.adas;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;

import java.util.List;

import br.os308.shell.core.KeyValueStore;
import br.os308.shell.kit.KitHub;
import br.os308.shell.kit.KitPacket;
import br.os308.shell.kit.KitStore;
import br.os308.shell.vehicle.BoardFeed;
import br.os308.shell.vehicle.BoardModel;
import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.vehicle.SettingsCallState;
import br.os308.shell.vehicle.VehicleApi;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * K15: aviso de carro chegando por trás. Lê o radar traseiro do {@link KitStore}, decide com {@link RearWatch} e entrega o
 * estado à tela. Ajuda, não substitui o espelho. Radar calado é NO_DATA, nunca "livre". Só roda com o Shell visível; com a
 * chave desligada (padrão nas duas versões) só relê a chave. Não envia nada ao carro.
 */
public final class RearHub {
    public static final String KEY_ENABLED = "rear_watch_enabled";
    public static final String NO_SIGNAL = "radar sem sinal";
    static final long TARGET_MS = 100, WATCH_MS = 250, OFF_MS = 2000;
    /** O pisca vai e volta na leitura: continua "ligado" por este tempo depois do último aceso. */
    static final long BLINK_HOLD_MS = 1200;

    public interface Listener { void onRear(State s); }

    /** Desligado de fábrica também na versão TESTE: só faz sentido com o radar instalado. */
    public static boolean enabled(KeyValueStore s) { return s.getBool(KEY_ENABLED, false); }

    /** O que a tela mostra. {@code active} falso = nada na tela (desligado, em ré ou Shell escondido). */
    public static final class State {
        static final State OFF = new State(false, RearWatch.Level.NO_DATA, RearWatch.Level.NO_DATA, false, false);
        public final boolean active, simulated, beep;
        public final RearWatch.Level left, right;

        State(boolean active, RearWatch.Level left, RearWatch.Level right, boolean simulated, boolean beep) {
            this.active = active;
            this.left = left;
            this.right = right;
            this.simulated = simulated;
            this.beep = beep;
        }

        /** Mesmo desenho; o som não conta. */
        boolean sameLook(State o) {
            return active == o.active && left == o.left && right == o.right && simulated == o.simulated;
        }

        public boolean noData() { return active && left == RearWatch.Level.NO_DATA; }
    }

    /** Parte pura: pisca que oscila, ré e um som por episódio de cada lado. */
    static final class Logic {
        private final RearWatch watch = new RearWatch();
        private final long[] blinkAt = {Long.MIN_VALUE, Long.MIN_VALUE};
        private final boolean[] beeped = new boolean[2];

        State step(List<KitPacket.Target> targets, long sampleAt, boolean simulated, Double ownKmh, Boolean left, Boolean right,
                   Boolean reverse, long nowMs) {
            if (Boolean.TRUE.equals(reverse)) { reset(); return State.OFF; }
            RearWatch.Level[] l = watch.update(targets, sampleAt, ownKmh, blink(0, left, nowMs), blink(1, right, nowMs), nowMs);
            boolean beep = false;
            for (int i = 0; i < 2; i++) {
                if (l[i] == RearWatch.Level.WARN) { beep |= !beeped[i]; beeped[i] = true; }
                else if (l[i] != RearWatch.Level.PRESENT) beeped[i] = false;      // o episódio acaba quando o alvo some
            }
            return new State(true, l[0], l[1], simulated, beep);
        }

        private Boolean blink(int i, Boolean on, long nowMs) {
            if (Boolean.TRUE.equals(on)) blinkAt[i] = nowMs;
            return blinkAt[i] != Long.MIN_VALUE && nowMs - blinkAt[i] <= BLINK_HOLD_MS ? Boolean.TRUE : on;
        }

        void reset() {
            watch.reset();
            blinkAt[0] = blinkAt[1] = Long.MIN_VALUE;
            beeped[0] = beeped[1] = false;
        }
    }

    /**
     * K16: radar da frente em ensaio. Só conta, para decidir depois de 10 horas se um aviso valeria a pena; por isso o total
     * atravessa as sessões. Simulado fica à parte e nunca é gravado.
     */
    static final class FrontLog {
        static final String KEY = "front_trial_totals";
        private static final long SAVE_MS = 60_000;
        private final KeyValueStore.Writable prefs;
        private final FrontTrial real = new FrontTrial(), fake = new FrontTrial();
        private double hours, far;
        private long moving, stationary, savedAt = Long.MIN_VALUE;
        private String saved;
        private boolean sim;

        FrontLog(KeyValueStore.Writable prefs) {
            this.prefs = prefs;
            saved = prefs.getString(KEY, "");
            try {
                String[] v = saved.split(";");
                double h = Double.parseDouble(v[0]), f = Double.parseDouble(v[3]);
                long m = Long.parseLong(v[1]), s = Long.parseLong(v[2]);
                if (h >= 0 && f >= 0 && m >= 0 && s >= 0) { hours = h; moving = m; stationary = s; far = f; }
            } catch (RuntimeException none) { /* nada gravado ainda */ }
        }

        void update(List<KitPacket.Target> targets, boolean simulated, Double ownKmh, long nowMs) {
            if (targets != null) sim = simulated;
            (simulated ? fake : real).update(targets, ownKmh, nowMs);
            if (savedAt == Long.MIN_VALUE) savedAt = nowMs;
            if (nowMs - savedAt >= SAVE_MS) save(nowMs);
        }

        void save(long nowMs) {
            savedAt = nowMs;
            String now = totalHours() + ";" + (moving + real.movingEpisodes()) + ";" + (stationary + real.stationaryEpisodes()) + ";" + farthest();
            if (now.equals(saved) || totalHours() == 0 && farthest() == 0) return;
            saved = now;
            prefs.putString(KEY, now);
        }

        private double totalHours() { return hours + real.drivenHours(); }

        private double farthest() { return Math.max(far, real.farthestMeters()); }

        String text() {
            if (sim) return line(fake.drivenHours(), fake.movingEpisodes(), fake.stationaryEpisodes(), fake.farthestMeters()) + " (SIMULADO)";
            if (totalHours() == 0 && farthest() == 0) return "Ainda sem leitura do radar da frente.";
            return line(totalHours(), moving + real.movingEpisodes(), stationary + real.stationaryEpisodes(), farthest());
        }

        private static String line(double h, long m, long s, double f) {
            return String.format(new java.util.Locale("pt", "BR"),
                    "%.1f h rodadas · com alvo em movimento: %d · com coisa parada: %d · mais longe: %.0f m", h, m, s, f);
        }
    }

    private static FrontLog front;

    private static synchronized FrontLog front(KeyValueStore.Writable prefs) {
        if (front == null) front = new FrontLog(prefs);
        return front;
    }

    /** Contagem do radar da frente para a tela do kit. Chamar na thread da tela. */
    public static String frontText(KeyValueStore.Writable prefs) { return front(prefs).text(); }

    private final Context app;
    private final KeyValueStore.Writable prefs;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Logic logic = new Logic();
    private final Runnable tick = new Runnable() {
        @Override public void run() { step(); }
    };
    private boolean visible;
    private State shown = State.OFF;
    private AudioManager am;
    private SettingsCallState call;

    public RearHub(Context ctx, KeyValueStore.Writable prefs, Listener listener) {
        this.app = ctx.getApplicationContext();
        this.prefs = prefs;
        this.listener = listener;
    }

    /** onResume/onPause do Shell. */
    public void setVisible(boolean v) {
        visible = v;
        handler.removeCallbacks(tick);
        if (v) step();
        else { logic.reset(); publish(State.OFF); if (front != null) front.save(MonoClock.ELAPSED.nowMs()); }
    }

    private void step() {
        handler.removeCallbacks(tick);
        if (!visible) return;
        long now = MonoClock.ELAPSED.nowMs();
        KitHub hub = KitHub.peek();
        KitStore store = hub != null && hub.running() ? hub.store() : null;
        boolean counting = store != null && store.node("radar_f") != null;
        if (counting) {
            boolean sim = store.node("radar_f").simulated;
            front(prefs).update(store.frontTargets(now, RearWatch.MAX_AGE_MS), sim, ownKmh(sim), now);
        }
        if (!enabled(prefs)) {
            logic.reset();
            publish(State.OFF);
            handler.postDelayed(tick, counting ? WATCH_MS : OFF_MS);
            return;
        }
        List<KitPacket.Target> targets = store == null ? null : store.rearTargets(now, RearWatch.MAX_AGE_MS);
        KitStore.Node node = store == null ? null : store.node("radar_t");
        boolean sim = targets != null && node != null && node.simulated;
        VehicleApi api = VehicleApi.peek();
        VehicleSnapshot body = api == null ? null : api.bodySnapshot();
        if (body != null && body.simulated && !sim) body = null;       // dado simulado do carro não decide sobre radar real
        State s = logic.step(targets, store == null ? Long.MIN_VALUE : store.rearAt(), sim, ownKmh(sim),
                body == null ? null : body.lights.turnLeft, body == null ? null : body.lights.turnRight,
                body == null ? null : body.reverse, now);
        publish(s);
        if (s.beep) beep();
        boolean busy = targets != null && !targets.isEmpty() || s.left.ordinal() >= RearWatch.Level.PRESENT.ordinal()
                || s.right.ordinal() >= RearWatch.Level.PRESENT.ordinal();
        handler.postDelayed(tick, busy ? TARGET_MS : WATCH_MS);
    }

    private static Double ownKmh(boolean sim) {
        BoardModel.Reading r = BoardFeed.get().model().reading(BoardModel.Metric.SPEED);
        return r.state == BoardModel.State.LIVE && r.isSimulated() == sim ? r.value : null;
    }

    /** Só muda a tela quando o desenho muda. */
    private void publish(State s) {
        boolean same = s.sameLook(shown);
        shown = s;
        if (!same) listener.onRear(s);
    }

    /** Curto; calado em ligação, para não baixar a chamada. Sem foco de áudio, sem som. */
    private void beep() {
        try {
            if (am == null) am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            if (call == null) call = new SettingsCallState(app);
            if (am == null || am.getMode() != AudioManager.MODE_NORMAL || call.inCall()) return;
            final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() {
                @Override public void onAudioFocusChange(int change) { }
            };
            if (am.requestAudioFocus(focus, AudioManager.STREAM_NOTIFICATION, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
            ToneGenerator made = null;
            try { made = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90); made.startTone(ToneGenerator.TONE_PROP_BEEP2, 200); }
            catch (RuntimeException semAudio) { /* o foco é devolvido abaixo */ }
            final ToneGenerator tone = made;
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (tone != null) tone.release();
                    am.abandonAudioFocus(focus);
                }
            }, 400);
        } catch (RuntimeException ignored) { /* áudio indisponível: a faixa na tela basta */ }
    }
}
