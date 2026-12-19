package br.os308.shell.link;

import br.os308.shell.vehicle.MonoClock;

/**
 * Decisor puro da ponte com o celular (C12): sem thread, sem socket, sem Android; o relógio é injetado. Quem executa as ações
 * é {@link LinkDriver}. Estados: PARADO, AGUARDANDO_WIFI, CONECTANDO, CONECTADO, ESPERA.
 *
 * <p>Regras: só conecta com a função ligada, Wi-Fi ativo e celular pareado (ou um pareamento pedido pelo usuário, uma tentativa
 * por pedido, sem repetir sozinho). Falha de conexão: espera 2, 4, 8, 16, 32 e 60 s (teto); conexão que durou 10 s ou mais conta
 * como saudável e zera a espera. Troca de rede zera a espera e derruba a sessão. Sem tráfego por 60 s pede a bateria (qualquer
 * pacote que chegar conta como resposta); sem resposta em 10 s, fecha para reconectar. Falha que exige o usuário (certificado
 * mudou, pareamento recusado, hora inválida) para as tentativas até o usuário agir ou a rede mudar.
 *
 * <p>Nada aqui guarda nome, título ou texto de mensagem; só o nome do aparelho do celular (exibição) e o código de pareamento.
 */
public final class LinkController {
    public enum State { PARADO, AGUARDANDO_WIFI, CONECTANDO, CONECTADO, ESPERA }

    public enum Action { NADA, CONECTAR, PEDIR_BATERIA, FECHAR }

    public static final long BACKOFF_MIN_MS = 2_000, BACKOFF_MAX_MS = 60_000, SILENCE_MS = 60_000, REPLY_MS = 10_000,
            HEALTHY_MS = 10_000, CLOSE_RETRY_MS = 5_000;

    private enum CloseReason { NONE, REDE, DESLIGAR, SILENCIO }

    private final MonoClock clock;
    private boolean enabled, paired, pairingWanted, blocked;
    private int network;   // 0 = sem Wi-Fi
    private boolean sessionActive, sessionPairing, connected;
    private CloseReason closeReason = CloseReason.NONE;
    private long closeSentAt;
    private int failures;
    private long nextTryAt, connectedAt, lastTraffic, batteryAskedAt;
    private LinkFailure failure = LinkFailure.NENHUMA;
    private String pairCode = "", phoneName = "";

    public LinkController(MonoClock clock) { this.clock = clock; }

    // ---- entradas (qualquer thread) ----

    /** Chave "Celular (ponte)". Desligar derruba a sessão e apaga o estado de pareamento em curso (o pino em disco fica). */
    public synchronized void setEnabled(boolean on) {
        if (enabled == on) return;
        enabled = on;
        failures = 0;
        nextTryAt = 0;
        blocked = false;
        pairingWanted = false;
        pairCode = "";
        failure = LinkFailure.NENHUMA;
        if (!on && sessionActive) closeReason = CloseReason.DESLIGAR;
    }

    /** Há um celular pareado (pino gravado). */
    public synchronized void setPaired(boolean v) {
        paired = v;
        if (!v) phoneName = "";
    }

    /** Identificador da rede Wi-Fi atual (0 = sem Wi-Fi). Mudança zera a espera e derruba a sessão em curso. */
    public synchronized void setNetwork(int id) {
        if (id == network) return;
        network = id;
        failures = 0;
        nextTryAt = 0;
        blocked = false;
        if (sessionActive && closeReason == CloseReason.NONE) closeReason = CloseReason.REDE;
    }

    /** Pedido de pareamento (a tela só oferece com o carro parado). false = não dá, e {@link #failure()} diz por quê. */
    public synchronized boolean requestPairing() {
        if (!enabled) { failure = LinkFailure.CHAVE_DESLIGADA; return false; }
        if (network == 0) { failure = LinkFailure.SEM_WIFI; return false; }
        pairingWanted = true;
        blocked = false;
        failure = LinkFailure.NENHUMA;
        failures = 0;
        nextTryAt = 0;
        pairCode = "";
        return true;
    }

    public synchronized void cancelPairing() {
        pairingWanted = false;
        pairCode = "";
        if (sessionActive && sessionPairing && !connected && closeReason == CloseReason.NONE) closeReason = CloseReason.DESLIGAR;
    }

    /** Esquecer o celular: some pino, nome e código; derruba a sessão. */
    public synchronized void forget() {
        paired = false;
        phoneName = "";
        pairCode = "";
        pairingWanted = false;
        blocked = false;
        failure = LinkFailure.NENHUMA;
        failures = 0;
        nextTryAt = 0;
        if (sessionActive) closeReason = CloseReason.DESLIGAR;
    }

    /** A thread de enlace foi encerrada à força: nenhuma sessão está viva, qualquer fim tardio é ignorado. */
    public synchronized void abortSession() {
        sessionActive = false;
        connected = false;
        sessionPairing = false;
        closeReason = CloseReason.NONE;
        batteryAskedAt = 0;
        pairCode = "";
    }

    // ---- eventos da sessão (thread de enlace) ----

    public synchronized void onPairCode(String code) { pairCode = code == null ? "" : code; }

    /** O enlace está pareado e ativo (pareamento aceito ou reconexão com o pino). */
    public synchronized void onConnected(String name) {
        long now = clock.nowMs();
        connected = true;
        sessionPairing = false;
        pairingWanted = false;
        paired = true;
        connectedAt = now;
        lastTraffic = now;
        batteryAskedAt = 0;
        pairCode = "";
        failure = LinkFailure.NENHUMA;
        phoneName = name == null ? "" : name;
    }

    /** Chegou qualquer pacote do celular (inclusive a resposta ao pedido de bateria). */
    public synchronized void onPacket() {
        lastTraffic = clock.nowMs();
        batteryAskedAt = 0;
    }

    /** A sessão terminou (exceção de {@link PhoneLink#run}, ou null). */
    public synchronized void onEnded(Throwable t) {
        if (!sessionActive) return;   // fim tardio de uma sessão já abortada
        long now = clock.nowMs();
        boolean wasConnected = connected, wasPairing = sessionPairing;
        CloseReason reason = closeReason;
        sessionActive = false;
        connected = false;
        sessionPairing = false;
        closeReason = CloseReason.NONE;
        batteryAskedAt = 0;
        pairCode = "";
        if (reason == CloseReason.DESLIGAR) return;
        if (reason == CloseReason.REDE) { failures = 0; nextTryAt = 0; return; }
        LinkFailure f = reason == CloseReason.SILENCIO ? LinkFailure.ENLACE_CAIU : LinkFailure.of(t);
        // enlace que já estava pareado e cai por erro de leitura (reset, TLS cortado, tempo): para o usuário é "a conexão caiu"
        if (wasConnected && (f == LinkFailure.REDE || f == LinkFailure.SEGURANCA || f == LinkFailure.TEMPO_ESGOTADO)) f = LinkFailure.ENLACE_CAIU;
        if (wasPairing) { pairingWanted = false; failure = f; return; }   // uma tentativa por pedido
        failure = f;
        if (f.needsUser()) { blocked = true; return; }
        boolean healthy = wasConnected && now - connectedAt >= HEALTHY_MS;
        if (healthy || reason == CloseReason.SILENCIO) { failures = 0; nextTryAt = now + BACKOFF_MIN_MS; return; }
        nextTryAt = now + Math.min(BACKOFF_MAX_MS, BACKOFF_MIN_MS << Math.min(failures, 5));
        failures++;
    }

    // ---- decisão (thread que dá o "tick": a principal, a cada poucos segundos) ----

    public synchronized Action tick() {
        long now = clock.nowMs();
        if (sessionActive) {
            if (closeReason != CloseReason.NONE || !enabled || network == 0 || (!sessionPairing && !paired)) {
                if (closeReason == CloseReason.NONE) closeReason = !enabled ? CloseReason.DESLIGAR : network == 0 ? CloseReason.REDE : CloseReason.DESLIGAR;
                return sendClose(now);
            }
            if (connected) {
                if (batteryAskedAt != 0) {
                    if (now - batteryAskedAt >= REPLY_MS) { closeReason = CloseReason.SILENCIO; return sendClose(now); }
                    return Action.NADA;
                }
                if (now - lastTraffic >= SILENCE_MS) { batteryAskedAt = now; return Action.PEDIR_BATERIA; }
            }
            return Action.NADA;
        }
        if (idleState(now) != State.CONECTANDO) return Action.NADA;   // aqui CONECTANDO = pronto para iniciar a sessão
        sessionActive = true;
        connected = false;
        sessionPairing = pairingWanted;
        closeReason = CloseReason.NONE;
        closeSentAt = 0;
        return Action.CONECTAR;
    }

    private Action sendClose(long now) {
        if (closeSentAt != 0 && now - closeSentAt < CLOSE_RETRY_MS) return Action.NADA;
        closeSentAt = now;
        return Action.FECHAR;
    }

    /** Estado sem sessão ativa. CONECTANDO aqui = "pronto para iniciar a sessão". */
    private State idleState(long now) {
        if (!enabled) return State.PARADO;
        if (!paired && !pairingWanted) return State.PARADO;
        if (network == 0) return State.AGUARDANDO_WIFI;
        if (blocked && !pairingWanted) return State.PARADO;
        if (now < nextTryAt) return State.ESPERA;
        return State.CONECTANDO;
    }

    // ---- leitura para a tela ----

    public synchronized State state() {
        if (sessionActive) return connected ? State.CONECTADO : State.CONECTANDO;
        return idleState(clock.nowMs());
    }

    public synchronized boolean enabled() { return enabled; }
    public synchronized boolean paired() { return paired; }
    public synchronized boolean pairingWanted() { return pairingWanted; }
    public synchronized boolean sessionPairing() { return sessionPairing; }
    public synchronized boolean wifiUp() { return network != 0; }
    public synchronized LinkFailure failure() { return failure; }
    public synchronized String pairCode() { return pairCode; }
    public synchronized String phoneName() { return phoneName; }
    public synchronized void setPhoneName(String n) { phoneName = n == null ? "" : n; }

    /** Quanto falta para a próxima tentativa (0 fora de ESPERA). */
    public synchronized long waitLeftMs() {
        if (sessionActive) return 0;
        return Math.max(0, nextTryAt - clock.nowMs());
    }

    /** Número de falhas seguidas já contadas (teste e diagnóstico). */
    public synchronized int failures() { return failures; }
}
