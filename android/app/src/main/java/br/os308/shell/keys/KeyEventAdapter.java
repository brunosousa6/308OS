package br.os308.shell.keys;

import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;

/**
 * Adaptador PURO dos eventos de tecla da NWD (sem android.*, testável por replay offline). Faz três coisas e nada além:
 * <ol>
 *   <li>registra cada evento no {@link KeyEventLog} (action, código e tipo COMO RECEBIDOS, extras, fase, fonte ativa);</li>
 *   <li>classifica a fase por IDENTIDADE (código+tipo): o primeiro evento é FIRST; o seguinte da mesma tecla dentro de
 *       {@link #REPEAT_GAP_MS} é REPEAT; uma segunda entrega do mesmo evento em menos de {@link #DUP_MS} é DUPLICATE (entrega dupla,
 *       não um segundo toque). Não há debounce amplo: dois toques legítimos separados por mais de {@link #DUP_MS} passam;</li>
 *   <li>só encaminha ao roteador se o par (código, tipo) estiver VALIDADO em {@link SteeringKeyMap}. A decisão de agir é de
 *       {@link WheelGesturePolicy} (UD-08s): duplicata e tecla segurada (a partir do 3º evento) são descartadas; cada toque separado
 *       por mais de {@link #DUP_MS} age, mesmo a menos de {@link #REPEAT_GAP_MS} (a fase REPEAT é só diagnóstico). Mapeamento com
 *       pressão longa mantém a semântica antiga (clique no FIRST, longa uma vez por pressão ao passar de {@link #LONG_MS}).</li>
 * </ol>
 * Janelas e a semântica down/up/repetição são INFERIDAS do tempo de chegada: a NWD não publica um campo de fase confirmado
 * ({@code extra_key_type} ainda sem significado verificado). Origem do encaminhamento: STEERING com destino ACTIVE.
 */
public final class KeyEventAdapter {
    public static final long REPEAT_GAP_MS = 350;
    /** Entrega dupla (UD-08s): vem de {@link WheelGesturePolicy#DUP_MS}, único lugar da constante. */
    public static final long DUP_MS = WheelGesturePolicy.DUP_MS;
    public static final long LONG_MS = 600;

    public interface Forward { MediaCommandRouter.Result send(MediaCommand c); }

    private final KeyEventLog log;
    private final SteeringKeyMap map;
    private final Forward forward;

    // estado da pressão corrente (uma tecla por vez basta: o volante não envia duas simultâneas)
    private String curId;
    private long firstAt, lastAt;
    private boolean longFired;
    private long seq;

    /** Observador opcional (blackbox): recebe cada evento já decidido; nunca altera a decisão e falha dele é ignorada. */
    public interface Observer { void onWheel(long nowMs, Integer code, Integer type, KeyEventLog.Record.Phase phase, String fwd); }

    private final Observer observer;
    /** UD-08s: único decisor de gesto (duplicata, toque, tecla segurada). */
    private final WheelGesturePolicy policy = new WheelGesturePolicy();

    public KeyEventAdapter(KeyEventLog log, SteeringKeyMap map, Forward forward) { this(log, map, forward, null); }

    public KeyEventAdapter(KeyEventLog log, SteeringKeyMap map, Forward forward, Observer observer) {
        this.log = log;
        this.map = map;
        this.forward = forward;
        this.observer = observer;
    }

    /**
     * @param code {@code extra_key_value} como recebido (Byte, Integer...) ou null; {@code type} idem para {@code extra_key_type}.
     * @return o registro criado.
     */
    public synchronized KeyEventLog.Record onEvent(long nowMs, String action, Object code, Object type, String extras,
                                                   String activeSource) {
        Integer c = asInt(code), t = asInt(type);
        String id = c + "/" + t;
        KeyEventLog.Record.Phase phase;
        long since;
        WheelGesturePolicy.Decision d = c == null ? WheelGesturePolicy.ACT
                : policy.decide(nowMs, c, WheelGesturePolicy.kindOfNwd(c), WheelGesturePolicy.Source.NWD_BROADCAST, null);
        if (d.action == WheelGesturePolicy.Action.DROP_DUPLICATE) {
            phase = KeyEventLog.Record.Phase.DUPLICATE;
            since = nowMs - firstAt;
        } else if (curId != null && curId.equals(id) && nowMs - lastAt >= 0 && nowMs - lastAt <= REPEAT_GAP_MS) {
            phase = KeyEventLog.Record.Phase.REPEAT;
            since = nowMs - firstAt;
            lastAt = nowMs;
        } else {
            phase = KeyEventLog.Record.Phase.FIRST;
            since = 0;
            curId = id;
            firstAt = nowMs;
            lastAt = nowMs;
            longFired = false;
        }
        String fwd = "-";
        SteeringKeyMap.Mapping m = c == null ? null : map.lookup(c, t);
        if (m != null && d.action != WheelGesturePolicy.Action.DROP_DUPLICATE) {
            MediaCommand.Action a = null;
            if (m.longPress != null) {   // pressão longa: semântica antiga (um clique no FIRST, a longa uma vez por pressão)
                if (phase == KeyEventLog.Record.Phase.FIRST) a = m.click;
                else if (!longFired && since >= LONG_MS) { a = m.longPress; longFired = true; }
            } else if (d.act()) {
                a = m.click;   // UD-08s: cada toque separado por > DUP_MS age; REPEAT_GAP_MS não engole mais o 2º toque
            } else {
                fwd = "DROP:" + d.reason;
            }
            if (a != null) fwd = forward.send(MediaCommand.steering(a)).name() + ":" + a;
        }
        KeyEventLog.Record r = new KeyEventLog.Record(++seq, nowMs, action == null ? "?" : action, text(code), text(type),
                extras == null ? "" : extras, activeSource == null ? "" : activeSource, phase, since, fwd);
        log.add(r);
        if (observer != null) { try { observer.onWheel(nowMs, c, t, phase, fwd); } catch (RuntimeException ignored) { } }
        return r;
    }

    private static Integer asInt(Object o) {
        if (o instanceof Number) return Integer.valueOf(((Number) o).intValue());
        return null;
    }

    private static String text(Object o) {
        return o == null ? "ausente" : o.getClass().getSimpleName() + ":" + o;
    }
}
