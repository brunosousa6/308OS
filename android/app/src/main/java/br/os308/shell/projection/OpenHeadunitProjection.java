package br.os308.shell.projection;

import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Backend do Open Headunit (OHU, AGPL-3.0; commit 388a2a2f293b, ver. docs/research/OPEN_HEADUNIT_ARCH.md), Etapa A do ADR-015:
 * o OHU roda como APK separado e este backend só usa a superfície de automação PÚBLICA dele (contract/HeadUnitIntent.kt e
 * wiki "Automation"). Não toca em certificado, autenticação ou configuração do Android Auto, não escreve nas configurações
 * do OHU e não inventa intents: o que a API não oferece fica como capacidade indisponível ({@link Capability}).
 *
 * <p>Estados: UNAVAILABLE (OHU ausente ou sem AutomationReceiver) · IDLE · CONNECTING (ACTION_CONNECT enviado, ou
 * SESSION_STATE connecting/connected) · CONNECTED (SESSION_STATE projecting) · DISCONNECTED · FAILED.
 * Sem dependência de android.*: a costura com o sistema é {@link Control}.
 */
public final class OpenHeadunitProjection extends BaseProjection {
    public static final String ID = "openheadunit";

    // --- Constantes da API do OHU (cada uma conferida em contract/HeadUnitIntent.kt; os testes as fixam) ---
    /** applicationId (HeadUnitIntent.kt:15). Difere do prefixo das ações de comando. */
    public static final String PACKAGE = "com.andrerinas.headunitrevived";
    /** Componente que recebe os comandos (HeadUnitIntent.kt:179; AndroidManifest.xml:336-338, exported=true, sem permissão). */
    public static final String RECEIVER_CLASS = "com.andrerinas.openheadunit.automation.AutomationReceiver";
    /** Prefixo das ações de COMANDO (HeadUnitIntent.kt:181). */
    private static final String CMD = "com.andrerinas.openheadunit.";
    public static final String ACTION_CONNECT = CMD + "ACTION_CONNECT";                       // :184 sem extras = checagem de USB
    public static final String ACTION_DISCONNECT = CMD + "ACTION_DISCONNECT";                 // :185
    public static final String ACTION_SET_NIGHT_MODE = CMD + "ACTION_SET_NIGHT_MODE";         // :199, extra state
    public static final String ACTION_RAISE_PROJECTION = CMD + "ACTION_RAISE_PROJECTION";     // :232
    public static final String ACTION_QUERY_STATE = CMD + "ACTION_QUERY_STATE";               // :241 resposta JSON no resultData
    public static final String EXTRA_STATE = "state";                                         // :261
    /** Ação do broadcast de ESTADO (prefixo do PACOTE, não o dos comandos): HeadUnitIntent.kt:308. */
    public static final String SESSION_STATE_ACTION = PACKAGE + ".SESSION_STATE";
    public static final String STATE_CONNECTING = "connecting";                               // :325
    public static final String STATE_CONNECTED = "connected";                                 // :326
    public static final String STATE_PROJECTING = "projecting";                               // :329
    public static final String STATE_DISCONNECTED = "disconnected";                           // :330
    public static final String STATE_FAILED = "failed";                                       // :333

    public static final String NIGHT_DAY = "day", NIGHT_NIGHT = "night", NIGHT_AUTO = "auto";

    /** Capacidades pedidas na Etapa A; as que não têm ação pública ficam indisponíveis com o motivo. */
    public enum Capability {
        CONNECT_USB, DISCONNECT, SESSION_STATE, NIGHT_MODE, RAISE_PROJECTION, AUTO_START, RETURN_TO_SHELL
    }

    /** Presença do OHU no aparelho. */
    public enum Presence { ABSENT, NO_AUTOMATION, READY }

    /** Costura com o Android (PackageManager/Context) para teste JVM. */
    public interface Control {
        Presence presence();

        /** Broadcast explícito ao AutomationReceiver; extras em pares chave,valor. false se o sistema recusou. */
        boolean send(String action, String... extras);

        /** ACTION_QUERY_STATE ordenado; o callback recebe o resultData (null se o OHU não respondeu). */
        void query(QueryCallback cb);

        /** Registra (sink != null) ou remove (null) o ouvinte do broadcast SESSION_STATE. */
        void listen(SessionSink sink);
    }

    public interface QueryCallback { void onReply(String json); }

    public interface SessionSink { void onSession(String state, String transport, String reason, long uptimeMs); }

    /** Sem resposta do telefone depois do ACTION_CONNECT: volta a IDLE (o OHU não emite evento se não há aparelho USB). */
    static final long CONNECT_TIMEOUT_MS = 20_000;
    /** Intervalo mínimo entre sondagens QUERY_STATE (cada uma pode acordar o processo do OHU). */
    static final long PROBE_MIN_GAP_MS = 5_000;

    private static final Pattern CONNECTED = Pattern.compile("\"connected\"\\s*:\\s*(true|false)");

    private final Control control;
    private final LongSupplier clock;
    private boolean selected;            // o hub escolheu este backend (onSelected)
    private boolean listening;           // ouvinte do SESSION_STATE registrado
    private boolean awaiting;            // ACTION_CONNECT enviado e nenhum SESSION_STATE desde então
    private long awaitingSinceMs = -1;
    private long lastProbeMs = -1;

    public OpenHeadunitProjection(Control control, LongSupplier clock) {
        super(State.UNAVAILABLE, "");
        this.control = control;
        this.clock = clock;
        refresh();
    }

    public OpenHeadunitProjection(Control control) { this(control, System::currentTimeMillis); }

    @Override public String id() { return ID; }
    @Override public String label() { return "Open Headunit"; }
    @Override public boolean simulated() { return false; }

    /** Reavalia a presença do OHU; true se a API de automação está utilizável. */
    public synchronized boolean refresh() {
        Presence p = control.presence();
        if (p == Presence.ABSENT) {
            set(State.UNAVAILABLE, "Open Headunit (" + PACKAGE + ") não instalado nesta central.");
            return false;
        }
        if (p == Presence.NO_AUTOMATION) {
            set(State.UNAVAILABLE, "Open Headunit instalado, mas sem o AutomationReceiver exportado (versão sem API de automação; "
                    + "segundo o wiki ela existe desde a v3.4.0). Atualize o app.");
            return false;
        }
        if (state() == State.UNAVAILABLE) {
            set(State.IDLE, "Open Headunit pronto. O Shell o comanda pela API de automação; o vídeo e o áudio ficam no app dele.");
        }
        return true;
    }

    @Override
    public synchronized void connect() {
        boolean ready = refresh();
        ensureListening(ready);
        if (!ready) return;
        if (state() == State.CONNECTED) return;
        if (!control.send(ACTION_CONNECT)) {
            awaiting = false;
            set(State.FAILED, "O sistema recusou o comando de conexão ao Open Headunit.");
            return;
        }
        awaiting = true;
        awaitingSinceMs = -1;
        set(State.CONNECTING, "Pedido enviado ao Open Headunit (checa o USB). Conecte o telefone por cabo; o estado real vem do app.");
    }

    /** Só encerra de fato uma sessão em andamento: trocar de backend chama disconnect() no anterior e não pode matar sessão alheia. */
    @Override
    public synchronized void disconnect() {
        State s = state();
        if (s != State.CONNECTING && s != State.CONNECTED) return;
        control.send(ACTION_DISCONNECT);
        awaiting = false;
        set(State.DISCONNECTED, "Sessão encerrada pelo Shell (ACTION_DISCONNECT). O Open Headunit continua em segundo plano.");
    }

    /** Relógio determinístico: expira o ACTION_CONNECT sem resposta (não há evento quando nenhum telefone é achado). */
    @Override
    public synchronized void tick(long nowMs) {
        if (!awaiting || state() != State.CONNECTING) return;
        if (awaitingSinceMs < 0) { awaitingSinceMs = nowMs; return; }
        if (nowMs - awaitingSinceMs >= CONNECT_TIMEOUT_MS) {
            awaiting = false;
            set(State.IDLE, "Nenhum telefone respondeu ao Open Headunit em " + (CONNECT_TIMEOUT_MS / 1000)
                    + " s. Confira o cabo/modo do telefone e toque em conectar de novo.");
        }
    }

    /** O estado da sessão vive no serviço do OHU, não na tela: ao voltar ao Shell mantém o último estado e só confere. */
    @Override
    public synchronized void onReturnedToShell() {
        State s = state();
        if (s == State.CONNECTING || s == State.CONNECTED) probe();
    }

    @Override public synchronized void onSelected() {
        selected = true;
        ensureListening(refresh());
    }

    @Override public synchronized void onDeselected() {
        selected = false;
        listening = false;
        control.listen(null);
    }

    /** O OHU pode ficar pronto (instalado/atualizado) depois do onSelected: registra o ouvinte assim que for possível. */
    private void ensureListening(boolean ready) {
        if (ready && selected && !listening) {
            listening = true;
            control.listen(this::onSession);
        }
    }

    /** Sondagem ACTION_QUERY_STATE (acorda o processo do OHU: chamada só ao exibir a tela e ao voltar com sessão ativa). */
    public synchronized void probe() {
        boolean ready = refresh();
        ensureListening(ready);
        if (!ready) return;
        long now = clock.getAsLong();
        if (lastProbeMs >= 0 && now - lastProbeMs < PROBE_MIN_GAP_MS) return;
        lastProbeMs = now;
        control.query(this::onQueryReply);
    }

    synchronized void onQueryReply(String json) {
        Boolean connected = parseConnected(json);
        if (connected == null) return;                 // sem resposta/formato desconhecido: não inventa estado
        State s = state();
        if (connected && (s == State.IDLE || s == State.DISCONNECTED || s == State.FAILED)) {
            set(State.CONNECTING, "Sessão ativa no Open Headunit (QUERY_STATE); aguardando o estado de projeção.");
        } else if (!connected && s == State.CONNECTED) {
            set(State.DISCONNECTED, "O Open Headunit informa que não há sessão (QUERY_STATE).");
        }
    }

    /** Lê só o booleano "connected" (o campo "state" do QUERY_STATE é nome de classe e pode ser ofuscado). null = ausente. */
    static Boolean parseConnected(String json) {
        if (json == null) return null;
        Matcher m = CONNECTED.matcher(json);
        return m.find() ? Boolean.valueOf(m.group(1)) : null;
    }

    /** Evento SESSION_STATE. Valores desconhecidos de `state` são ignorados; `reason` é string aberta (contrato). */
    public synchronized void onSession(String state, String transport, String reason, long uptimeMs) {
        if (state == null) return;
        awaiting = false;
        String via = transport == null || transport.isEmpty() || "unknown".equals(transport) ? "" : " [" + transport + "]";
        switch (state) {
            case STATE_CONNECTING:
                set(State.CONNECTING, "Open Headunit conectando ao telefone" + via + ".");
                break;
            case STATE_CONNECTED:
                set(State.CONNECTING, "Telefone conectado" + via + "; aguardando o vídeo da projeção.");
                break;
            case STATE_PROJECTING:
                set(State.CONNECTED, "Android Auto projetando" + via + " (vídeo e áudio no Open Headunit).");
                break;
            case STATE_DISCONNECTED:
                set(State.DISCONNECTED, "Sessão encerrada" + via + reasonText(reason) + ".");
                break;
            case STATE_FAILED:
                set(State.FAILED, "Falha na conexão" + via + reasonText(reason) + ".");
                break;
            default:
                break;
        }
    }

    static String reasonText(String r) {
        if (r == null || r.isEmpty()) return "";
        switch (r) {
            case "user_exit": return ": encerrada pelo usuário";
            case "settings_restart": return ": reinício por mudança de configuração";
            case "link_lost": return ": enlace perdido";
            case "phone_left": return ": o telefone saiu";
            case "handshake_failed": return ": falha no handshake";
            case "peer_silent": return ": telefone sem resposta";
            case "connect_failed": return ": falha ao conectar";
            default: return ": motivo '" + r + "'";
        }
    }

    /** Traz a projeção de volta à frente (ACTION_RAISE_PROJECTION); só com sessão projetando. */
    public synchronized boolean raiseProjection() {
        if (state() != State.CONNECTED) return false;
        return control.send(ACTION_RAISE_PROJECTION);
    }

    /**
     * Modo noturno do OHU (day|night|auto). ATENÇÃO: o OHU grava isso na configuração dele (persistente), não é só da sessão
     * (AutomationEffectRunner.kt:88-93). Não exige "configuração externa". Valor inválido é recusado sem enviar nada.
     */
    public synchronized boolean setNightMode(String mode) {
        if (!NIGHT_DAY.equals(mode) && !NIGHT_NIGHT.equals(mode) && !NIGHT_AUTO.equals(mode)) return false;
        if (state() == State.UNAVAILABLE) return false;
        return control.send(ACTION_SET_NIGHT_MODE, EXTRA_STATE, mode);
    }

    /** null = a API pública do OHU cobre; caso contrário, o motivo honesto da indisponibilidade. */
    public static String unavailableReason(Capability c) {
        switch (c) {
            case AUTO_START:
                return "Início automático só é configurável por ACTION_SET_SETTINGS, que o OHU recusa sem o usuário ligar "
                        + "\"Allow external configuration\" e cujo JSON não foi verificado. O Shell não escreve nas configurações do OHU.";
            case RETURN_TO_SHELL:
                return "O OHU não tem comando de retorno ao 308 OS; o retorno é pela Home do próprio Shell (a sessão fica no serviço do OHU).";
            default:
                return null;
        }
    }
}
