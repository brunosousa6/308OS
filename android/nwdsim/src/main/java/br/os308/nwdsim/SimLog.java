package br.os308.nwdsim;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Registro dos comandos que o Shell envia e dos eventos do simulador. Logcat (tag "nwdsim") em todo app; a lista na tela
 * (anel de {@link #MAX} linhas) vive no hub (app CAN): os demais simuladores encaminham a linha ao hub por {@link SimBus}.
 */
public final class SimLog {
    private SimLog() {}

    public static final int INFO = 0, CMD = 1, WARN = 2, VIOL = 3;
    public static final int MAX = 300;
    private static final String TAG = "nwdsim";

    public static final class Line {
        public final long t;
        public final int level;
        public final String src, text;

        Line(long t, int level, String src, String text) {
            this.t = t;
            this.level = level;
            this.src = src;
            this.text = text;
        }
    }

    public interface Listener { void onLine(); }

    private static final ArrayDeque<Line> RING = new ArrayDeque<>();
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    /** true no app CAN (hub): as linhas ficam no anel local; nos outros apps são encaminhadas. */
    private static volatile boolean hubLocal;

    public static void setHubLocal(boolean v) { hubLocal = v; }

    public static void addListener(Listener l) { LISTENERS.add(l); }

    public static void removeListener(Listener l) { LISTENERS.remove(l); }

    /** Registra uma linha (em qualquer app). */
    public static void post(Context ctx, int level, String src, String text) {
        Log.println(level >= WARN ? Log.WARN : Log.INFO, TAG, "[" + src + "] " + (level == VIOL ? "VIOLACAO " : level == CMD ? "CMD " : "") + text);
        if (hubLocal) {
            add(level, src, text);
        } else if (ctx != null) {
            Intent i = new Intent().putExtra(SimBus.X_CMD, "log").putExtra(SimBus.X_LEVEL, level)
                    .putExtra(SimBus.X_SRC, src).putExtra(SimBus.X_TEXT, text);
            SimBus.toHub(ctx.getApplicationContext(), i);
        }
    }

    /** Só no hub: grava no anel (sem logcat) e avisa os ouvintes. */
    public static void add(int level, String src, String text) {
        synchronized (RING) {
            RING.addLast(new Line(System.currentTimeMillis(), level, src, text));
            while (RING.size() > MAX) RING.removeFirst();
        }
        for (Listener l : LISTENERS) l.onLine();
    }

    /** Cópia das últimas {@code n} linhas (mais antigas primeiro). */
    public static List<Line> last(int n) {
        synchronized (RING) {
            List<Line> all = new ArrayList<>(RING);
            return all.subList(Math.max(0, all.size() - n), all.size());
        }
    }

    public static void clear() {
        synchronized (RING) { RING.clear(); }
        for (Listener l : LISTENERS) l.onLine();
    }

    /** Quantas violações (transação fora da lista, descritor errado, precondição) foram vistas. */
    public static int violations() {
        int n = 0;
        synchronized (RING) {
            for (Iterator<Line> it = RING.iterator(); it.hasNext(); ) if (it.next().level == VIOL) n++;
        }
        return n;
    }
}
