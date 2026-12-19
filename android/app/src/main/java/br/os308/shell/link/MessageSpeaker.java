package br.os308.shell.link;

import android.content.Context;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.HashMap;
import java.util.Locale;

import br.os308.shell.vehicle.MonoClock;

/**
 * Lê a mensagem em voz alta (C15) SÓ com o {@link TextToSpeech} do próprio Android: sem biblioteca, sem rede, sem voz de
 * terceiros embutida (D2: se a central não tiver voz em português, o botão vira "Abrir no Android Auto"). Cria o motor de voz
 * apenas sob demanda (tela Celular aberta ou toque em Ouvir) e só com a ponte ligada. Foco de áudio transitório
 * ({@code AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK}, API 25) que abaixa a música e é devolvido pela {@link SpeakQueue} em todo fim.
 * Main thread. Nome, número e texto de mensagem nunca vão para log.
 *
 * <p>NÃO VERIFICADO na central: se há motor de voz pt-BR, se o foco do Android abaixa a música da NWD e se a saída sai pelo
 * canal certo (F08). A tela Celular mostra o resultado da medição.
 */
public final class MessageSpeaker implements SpeakQueue.Sink {
    /** Resultado da medição do motor de voz. */
    public enum Voice { NAO_MEDIDA, INICIANDO, PRONTA, SO_IDIOMA_GERAL, SEM_PTBR, SEM_MOTOR }

    private static MessageSpeaker instance;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SpeakQueue queue;
    private final AudioManager am;
    private TextToSpeech tts;
    private volatile Voice voice = Voice.NAO_MEDIDA;
    private boolean released;

    private final AudioManager.OnAudioFocusChangeListener focusListener;

    private final Runnable watchdog = new Runnable() {
        @Override public void run() {
            queue.tick();
            if (queue.speaking()) main.postDelayed(this, 2_000);
        }
    };

    private MessageSpeaker(Context c) {
        app = c.getApplicationContext();
        am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        queue = new SpeakQueue(this, MonoClock.ELAPSED);
        // outra fonte tomou o foco (chamada, navegação, outra mídia): para a leitura e devolve
        focusListener = change -> {
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) main.post(queue::interrupt);
        };
    }

    /** Instância única (cria só o objeto; o motor de voz só nasce em {@link #probe()}). Main thread. */
    public static synchronized MessageSpeaker get(Context c) {
        if (instance == null) instance = new MessageSpeaker(c);
        return instance;
    }

    /** A instância, se já existe (nunca cria nada). */
    public static synchronized MessageSpeaker peek() { return instance; }

    /** Cria o motor de voz e mede o pt-BR (assíncrono: o resultado fica em {@link #voice()}). Idempotente. */
    public void probe() {
        if (tts != null || released || voice != Voice.NAO_MEDIDA) return;   // medida uma vez; falha (SEM_MOTOR) não repete a 4 Hz
        voice = Voice.INICIANDO;
        try {
            tts = new TextToSpeech(app, status -> main.post(() -> onInit(status)));
        } catch (RuntimeException e) {
            tts = null;
            voice = Voice.SEM_MOTOR;
        }
    }

    private void onInit(int status) {
        TextToSpeech t = tts;
        if (t == null) return;
        if (status != TextToSpeech.SUCCESS) { shutdown(); voice = Voice.SEM_MOTOR; return; }
        int r;
        try { r = t.isLanguageAvailable(new Locale("pt", "BR")); } catch (RuntimeException e) { r = TextToSpeech.LANG_NOT_SUPPORTED; }
        if (r >= TextToSpeech.LANG_COUNTRY_AVAILABLE) voice = Voice.PRONTA;
        else if (r == TextToSpeech.LANG_AVAILABLE) voice = Voice.SO_IDIOMA_GERAL;   // só "pt", sem o país: serve, mas fica dito na tela
        else voice = Voice.SEM_PTBR;
        if (voice == Voice.PRONTA || voice == Voice.SO_IDIOMA_GERAL) {
            try { t.setLanguage(new Locale("pt", "BR")); } catch (RuntimeException ignored) { /* segue com o idioma do motor */ }
            t.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) { }

                @Override public void onDone(String utteranceId) { post(utteranceId, true); }

                @Override public void onError(String utteranceId) { post(utteranceId, false); }

                @Override public void onStop(String utteranceId, boolean interrupted) { post(utteranceId, false); }
            });
        }
    }

    private void post(String utteranceId, boolean ok) {
        final int id = parse(utteranceId);
        main.post(() -> { if (ok) queue.onDone(id); else queue.onError(id); });
    }

    private static int parse(String id) {
        try { return Integer.parseInt(id); } catch (RuntimeException e) { return -1; }
    }

    public Voice voice() { return voice; }

    /** Há voz que serve (o botão Ouvir lê). false = sem motor ou sem pt-BR: o botão vira "Abrir no Android Auto". */
    public boolean usable() { return voice == Voice.PRONTA || voice == Voice.SO_IDIOMA_GERAL; }

    /** Medida e sem voz: o cartão troca o botão. NAO_MEDIDA/INICIANDO não contam como "sem voz". */
    public boolean missing() { return voice == Voice.SEM_PTBR || voice == Voice.SEM_MOTOR; }

    /** Lê o texto (a política já foi consultada por quem chama). false = sem voz pronta ou foco negado. */
    public boolean speak(String text) {
        if (!usable()) return false;
        boolean ok = queue.enqueue(text);
        if (ok) { main.removeCallbacks(watchdog); main.postDelayed(watchdog, 2_000); }
        return ok;
    }

    public boolean speaking() { return queue.speaking(); }

    /** Chamada, ré ou toque de "parar": para e devolve o foco. Seguro sem motor. */
    public void interrupt() { queue.interrupt(); }

    /** Ponte desligada: para tudo e solta o motor de voz. */
    public void release() {
        queue.interrupt();
        main.removeCallbacks(watchdog);
        shutdown();
        voice = Voice.NAO_MEDIDA;
    }

    private void shutdown() {
        TextToSpeech t = tts;
        tts = null;
        if (t != null) { try { t.shutdown(); } catch (RuntimeException ignored) { /* motor já morreu */ } }
    }

    // ---- SpeakQueue.Sink ----

    @Override public boolean requestFocus() {
        if (am == null) return false;
        try {
            return am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        } catch (RuntimeException e) { return false; }
    }

    @Override public void abandonFocus() {
        if (am == null) return;
        try { am.abandonAudioFocus(focusListener); } catch (RuntimeException ignored) { /* nada a devolver */ }
    }

    @Override public void speak(int id, String text) {
        TextToSpeech t = tts;
        if (t == null) { queue.onError(id); return; }
        int r;
        try {
            if (Build.VERSION.SDK_INT >= 21) r = t.speak(text, TextToSpeech.QUEUE_FLUSH, null, String.valueOf(id));
            else {
                HashMap<String, String> p = new HashMap<>();
                p.put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, String.valueOf(id));
                r = t.speak(text, TextToSpeech.QUEUE_FLUSH, p);
            }
        } catch (RuntimeException e) { r = TextToSpeech.ERROR; }
        if (r != TextToSpeech.SUCCESS) main.post(() -> queue.onError(id));
    }

    @Override public void stop() {
        TextToSpeech t = tts;
        if (t != null) { try { t.stop(); } catch (RuntimeException ignored) { /* motor já morreu */ } }
    }
}
