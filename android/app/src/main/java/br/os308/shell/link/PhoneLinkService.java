package br.os308.shell.link;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.DhcpInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.io.File;
import java.net.InetAddress;

import br.os308.shell.core.Prefs;
import br.os308.shell.vehicle.MonoClock;

/**
 * Mantém a ponte com o celular viva (C12, ADR-023). Serviço comum, SEM primeiro plano, SEM wakelock e SEM permissão nova: o
 * Wi-Fi é lido só pelo {@link WifiManager} (ACCESS_WIFI_STATE, que o app já tem). Só existe com a chave "Celular (ponte)" ligada
 * (desligada de fábrica): desligada, {@link #apply} não inicia nada e o serviço se encerra sozinho. O trabalho fica em
 * {@link LinkDriver}/{@link LinkController}; aqui só há o relógio de 3 s na thread principal (sem rede) e a leitura do Wi-Fi.
 *
 * <p>Não verificado no aparelho: o comportamento do {@code WifiManager} da central (NWD) e a chave de TLS no Android 7.1 (F06).
 */
public final class PhoneLinkService extends Service {
    static final long TICK_MS = 3_000;
    static final String DEVICE_NAME = "308 OS";

    private static final Object LOCK = new Object();
    private static LinkController controller;
    private static MessageInbox inbox;
    private static LinkDriver driver;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            LinkDriver d;
            synchronized (LOCK) { d = driver; }
            if (d == null) return;
            d.tick();
            handler.postDelayed(this, TICK_MS);
        }
    };

    // ---- acesso estático (tela e Home) ----

    /** Controlador compartilhado; criado sob demanda (não abre nada). */
    public static LinkController controller() {
        synchronized (LOCK) {
            if (controller == null) controller = new LinkController(MonoClock.ELAPSED);
            return controller;
        }
    }

    /** Mensagens em memória (C14 consome). Vazia com a função desligada. */
    public static MessageInbox inbox() {
        synchronized (LOCK) {
            if (inbox == null) inbox = new MessageInbox();
            return inbox;
        }
    }

    private static PhoneStatusModel status;

    /** Bateria do celular em memória (C17). Vazia com a função desligada ou o enlace caído. */
    public static PhoneStatusModel status() {
        synchronized (LOCK) {
            if (status == null) status = new PhoneStatusModel();
            return status;
        }
    }

    /** O motor da ponte, se o serviço estiver de pé (null com a função desligada). */
    public static LinkDriver driver() {
        synchronized (LOCK) { return driver; }
    }

    /**
     * Aplica a chave: ligada inicia o serviço; desligada derruba tudo (thread, socket, mensagens) e NÃO inicia nada.
     * Chamar na thread principal.
     */
    public static void apply(Context c, boolean on) {
        Context app = c.getApplicationContext();
        Intent i = new Intent(app, PhoneLinkService.class);
        if (on) {
            controller().setEnabled(true);
            app.startService(i);
            return;
        }
        synchronized (LOCK) {
            if (controller != null) controller.setEnabled(false);
            if (driver != null) driver.stop();
            if (status != null) status.clear();
        }
        br.os308.shell.link.MessageSpeaker speaker = br.os308.shell.link.MessageSpeaker.peek();
        if (speaker != null) speaker.release();   // C15: ponte desligada solta o motor de voz
        app.stopService(i);
    }

    // ---- ciclo de vida ----

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (!new Prefs(this).phoneLinkEnabled()) {   // chave desligada (ex.: reinício do serviço pelo sistema): nada sobe
            stopSelf();
            return START_NOT_STICKY;
        }
        Context app = getApplicationContext();
        synchronized (LOCK) {
            if (driver == null) {
                if (controller == null) controller = new LinkController(MonoClock.ELAPSED);
                if (inbox == null) inbox = new MessageInbox();
                driver = new LinkDriver(controller, MonoClock.ELAPSED, new FilePinStore(new File(app.getFilesDir(), "link")),
                        new WifiNet(app), inbox, DEVICE_NAME);
                if (status == null) status = new PhoneStatusModel();
                driver.attachStatus(status);
            }
            controller.setEnabled(true);
        }
        handler.removeCallbacks(tick);
        handler.post(tick);
        return START_STICKY;
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(tick);
        synchronized (LOCK) {
            if (driver != null) driver.stop();
            if (controller != null) controller.setEnabled(false);
            driver = null;
        }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    /** Wi-Fi pelo WifiManager (sem ConnectivityManager: exigiria ACCESS_NETWORK_STATE). */
    private static final class WifiNet implements LinkDriver.Net {
        private final WifiManager wm;

        WifiNet(Context app) { wm = (WifiManager) app.getSystemService(Context.WIFI_SERVICE); }

        @Override public int networkId() {
            try {
                if (wm == null || !wm.isWifiEnabled()) return 0;
                WifiInfo wi = wm.getConnectionInfo();
                DhcpInfo d = wm.getDhcpInfo();
                if (wi == null || wi.getNetworkId() < 0 || d == null || d.gateway == 0) return 0;
                int id = 31 * d.gateway + wi.getNetworkId();
                return id == 0 ? 1 : id;
            } catch (RuntimeException e) { return 0; }
        }

        @Override public InetAddress target() {
            try {
                DhcpInfo d = wm == null ? null : wm.getDhcpInfo();
                return d == null ? null : LinkDriver.gatewayAddress(d.gateway);
            } catch (RuntimeException e) { return null; }
        }
    }
}
