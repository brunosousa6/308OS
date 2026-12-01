package br.os308.shell.media;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;

/**
 * Leitura passiva do estado Bluetooth/rádio da NWD (fonte "somente exibição"). Só escuta:
 *  - dois broadcasts sem permissão: ID3 (título/artista) e frequência do rádio;
 *  - três chaves de Settings.System (key_bt_state, key_bt_a2dp_state, mcu_current_source).
 * Esta classe só LÊ: não envia broadcast, não faz bind, não lê provider, não lê número/nome de contato (os comandos do
 * ADR-008 ficam em NwdMediaControl/NwdMediaBinderLink/NwdRadioCommands, sempre atrás do NwdMediaGuard). O ID3 e a frequência não são sticky: sem pedido de reenvio, ficam indisponíveis
 * até a próxima mudança. Registrar em {@link #start} e desregistrar em {@link #stop} (limpa o cache).
 */
final class NwdMediaMonitor {
    private final Context app;
    private final Handler handler;
    private final Runnable onChange;
    private boolean started;

    private NwdMediaDecode.Call call = NwdMediaDecode.Call.NONE;
    private NwdMediaDecode.A2dp a2dp = NwdMediaDecode.A2dp.UNKNOWN;
    private boolean radioSource;
    private String title, artist, freqLabel;
    /** Última banda vista (0..2 FM, 3..5 AM); lida pela thread de comandos. */
    private volatile Integer radioBand;
    /** Última frequência vista (FM em 10 kHz, AM em kHz); null = desconhecida. */
    private volatile Integer radioFreq;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (i == null || i.getAction() == null) return;
            Bundle b;
            try {
                b = i.getExtras();
            } catch (RuntimeException e) {   // extras corrompidos: indisponível
                return;
            }
            if (b == null) return;
            boolean changed = false;
            try {
                if (NwdMediaDecode.ACTION_ID3.equals(i.getAction())) {
                    title = NwdMediaDecode.id3Text(b.get(NwdMediaDecode.EXTRA_ID3_TITLE));
                    artist = NwdMediaDecode.id3Text(b.get(NwdMediaDecode.EXTRA_ID3_ARTIST));
                    changed = true;
                } else if (NwdMediaDecode.ACTION_RADIO_FREQ.equals(i.getAction())) {
                    Object band = b.get(NwdMediaDecode.EXTRA_BAND);
                    Object freq = b.get(NwdMediaDecode.EXTRA_FREQ);
                    freqLabel = NwdMediaDecode.frequencyLabel(band, freq);
                    radioBand = freqLabel != null && band instanceof Byte ? Integer.valueOf(((Byte) band).intValue()) : null;
                    radioFreq = freqLabel != null ? (Integer) freq : null;
                    changed = true;
                }
            } catch (RuntimeException e) {
                return;
            }
            if (changed) onChange.run();
        }
    };

    private final ContentObserver observer;

    NwdMediaMonitor(Context app, Handler handler, Runnable onChange) {
        this.app = app;
        this.handler = handler;
        this.onChange = onChange;
        this.observer = new ContentObserver(handler) {
            @Override public void onChange(boolean selfChange) {
                readSettings();
                NwdMediaMonitor.this.onChange.run();
            }
        };
    }

    /** Idempotente. A flag de exportação só existe no API 33+; abaixo disso o registro já é exportado. */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    void start() {
        if (started) return;
        started = true;
        IntentFilter f = new IntentFilter();
        f.addAction(NwdMediaDecode.ACTION_ID3);
        f.addAction(NwdMediaDecode.ACTION_RADIO_FREQ);
        // emissor é outro app (NWD): exportado; sem permissão (ver NwdBroadcastReceiverLink)
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, f, null, handler, Context.RECEIVER_EXPORTED);
        else app.registerReceiver(receiver, f, null, handler);
        String[] keys = {NwdMediaDecode.KEY_BT_STATE, NwdMediaDecode.KEY_BT_A2DP_STATE, NwdMediaDecode.KEY_CURRENT_SOURCE};
        for (String k : keys) app.getContentResolver().registerContentObserver(Settings.System.getUriFor(k), false, observer);
        readSettings();
    }

    /** Idempotente; descarta ID3 e frequência (sem eventos durante a pausa, o cache poderia ficar velho). */
    void stop() {
        if (!started) return;
        started = false;
        try { app.unregisterReceiver(receiver); } catch (IllegalArgumentException ignored) { }
        app.getContentResolver().unregisterContentObserver(observer);
        title = null;
        artist = null;
        freqLabel = null;
        radioFreq = null;
        radioBand = null;
        call = NwdMediaDecode.Call.NONE;
        a2dp = NwdMediaDecode.A2dp.UNKNOWN;
        radioSource = false;
    }

    private String setting(String key) {
        try {
            return Settings.System.getString(app.getContentResolver(), key);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void readSettings() {
        call = NwdMediaDecode.call(setting(NwdMediaDecode.KEY_BT_STATE));
        a2dp = NwdMediaDecode.a2dp(setting(NwdMediaDecode.KEY_BT_A2DP_STATE));
        boolean wasRadio = radioSource;
        radioSource = NwdMediaDecode.radioSource(setting(NwdMediaDecode.KEY_CURRENT_SOURCE));
        if (wasRadio && !radioSource) {   // o serviço não emite nada ao sair do rádio
            freqLabel = null;
            radioFreq = null;
            radioBand = null;
        }
        if (a2dp != NwdMediaDecode.A2dp.CONNECTED && a2dp != NwdMediaDecode.A2dp.PLAYING) {
            title = null;
            artist = null;
        }
    }

    NwdMediaDecode.Call call() { return call; }
    NwdMediaDecode.A2dp a2dp() { return a2dp; }
    boolean radioSource() { return radioSource; }
    String title() { return title; }
    String artist() { return artist; }
    String freqLabel() { return freqLabel; }
    Integer radioBand() { return radioBand; }

    /** Frequência numérica da última leitura (FM em 10 kHz); null = desconhecida. */
    public Integer radioFreq() { return radioFreq; }
}
