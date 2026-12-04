package br.os308.shell.media;

import android.os.Handler;
import android.os.Looper;

/**
 * Reconexão automática ao último aparelho Bluetooth (onda 4a). Independe de tela: iniciada pelo MainActivity (idempotente),
 * vive enquanto o processo existir. Só usa o que a guarda NWD já permite (btStatus + btConnect, ADR-014); a guarda recusa
 * em chamada/ré/MCU desligado e essas recusas não contam como falha ({@link ReconnectBackoff}).
 * Sequência: estado -> se há aparelho conectado, memoriza e relaxa (confere a cada 30 s); se não, envia btConnect(último),
 * confere 10 s depois e recua 5 s, 10 s ... 5 min; para após N falhas até o próximo início do Shell ou toque manual.
 * "Ao ligar" = início do processo do Shell; o sinal de ignição/ACC não está verificado nesta fase.
 * Resultado só é "conectado" quando o btStatus da NWD confirma; nada é presumido.
 */
public final class BtAutoReconnect implements NwdMediaControl.Listener {
    private static final long FIRST_MS = 8000, VERIFY_MS = 10000, IDLE_MS = 30000, OFF_MS = 60000;
    private static BtAutoReconnect instance;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final ReconnectBackoff backoff = new ReconnectBackoff();
    private NwdMediaControl ctl;
    private BtDevicePrefs prefs;
    private boolean started, userStopped, verifying, refused, gaveUp;
    private String status = "Reconexão automática: aguardando.";

    private final Runnable tick = new Runnable() { @Override public void run() { check(); } };
    private final Runnable verify = new Runnable() { @Override public void run() { confirm(); } };

    public static synchronized BtAutoReconnect get() {
        if (instance == null) instance = new BtAutoReconnect();
        return instance;
    }

    /** Idempotente; chamar da main thread. */
    public void start(NwdMediaControl control, BtDevicePrefs p) {
        prefs = p;
        if (started) return;
        started = true;
        ctl = control;
        ctl.addListener(this);
        backoff.reset();
        h.postDelayed(tick, FIRST_MS);
    }

    public String status() { return status; }

    /** Usuário tocou em Desconectar: não reconecta sozinho até o próximo início do Shell. */
    public void onUserDisconnect() { userStopped = true; h.removeCallbacks(tick); h.removeCallbacks(verify); verifying = false; status = "Reconexão automática pausada (desconexão manual)."; }

    /** Usuário escolheu um aparelho: recomeça do zero (e volta a vigiar). */
    public void onUserConnect() { userStopped = false; gaveUp = false; backoff.reset(); }

    /** Chamada pelas telas quando a NWD reporta aparelho conectado. */
    public void noteConnected(String mac, String name) {
        if (prefs != null && mac != null) prefs.remember(mac, name);
    }

    /** Reativa depois de desistir ou de desligar/ligar a opção. */
    public void restart() {
        if (!started) return;
        userStopped = false; gaveUp = false; backoff.reset();
        h.removeCallbacks(tick); h.removeCallbacks(verify); verifying = false;
        h.postDelayed(tick, 1000);
    }

    @Override public void onOutcome(NwdMediaOutcome o) {
        if (verifying && o != null && o.state == NwdMediaOutcome.State.REFUSED) refused = true;
    }

    private void next(long ms) { h.removeCallbacks(tick); h.postDelayed(tick, ms); }

    private void check() {
        if (userStopped || gaveUp) return;
        final String target = prefs.reconnectTarget();
        if (target == null) { status = prefs.autoReconnect() ? "Reconexão automática: sem aparelho memorizado." : "Reconexão automática desligada."; next(OFF_MS); return; }
        ctl.btStatus((mac, name, hfp, call, err) -> {
            if (userStopped || gaveUp) return;
            if (err != null) { status = "Bluetooth da central indisponível; nova tentativa."; long d = backoff.deferred(); next(d < 0 ? OFF_MS : d); return; }
            if (mac != null) { prefs.remember(mac, name); backoff.reset(); status = "Conectado: " + (name == null ? mac : name) + "."; next(IDLE_MS); return; }
            if (backoff.exhausted()) { giveUp(); return; }
            refused = false;
            verifying = true;
            status = "Reconectando " + shown() + " (tentativa " + (backoff.failures() + 1) + ")…";
            ctl.btConnect(target);
            h.removeCallbacks(verify);
            h.postDelayed(verify, VERIFY_MS);
        });
    }

    private void confirm() {
        if (!verifying) return;
        ctl.btStatus((mac, name, hfp, call, err) -> {
            verifying = false;
            if (userStopped || gaveUp) return;
            if (err == null && mac != null) { prefs.remember(mac, name); backoff.reset(); status = "Reconectado: " + (name == null ? mac : name) + "."; next(IDLE_MS); return; }
            long d = refused || err != null ? backoff.deferred() : backoff.failed();
            if (d < 0) { giveUp(); return; }
            status = (refused ? "Comando recusado pela guarda; " : "Sem conexão; ") + "próxima tentativa em " + (d / 1000) + " s.";
            next(d);
        });
    }

    private String shown() {
        String n = prefs.lastName();
        return n == null || n.isEmpty() ? "último aparelho" : n;
    }

    private void giveUp() {
        gaveUp = true;
        status = "Reconexão automática desistiu após " + backoff.failures() + " tentativas. Conecte manualmente.";
    }
}
