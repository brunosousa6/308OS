package br.os308.shell.vehicle.command;

import android.content.Context;

import java.util.function.BooleanSupplier;

import br.os308.shell.vehicle.MonoClock;
import br.os308.shell.core.Emulator;
import br.os308.shell.media.CallStateHub;
import br.os308.shell.vehicle.CallState;
import br.os308.shell.vehicle.CanProfile;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * C41 (D6): fachada do botão "Atualizar Trip e autonomia" da tela Caixa CAN. É o ÚNICO chamador de
 * {@link VehicleCommandExecutor#requestTrio()} fora dos testes e não aceita byte, texto ou número do chamador: o que pode sair
 * é só o trio {@code FD 04 8F 33 / 34 / 35} (payload do Binder {@code ... 00}; checksum reescrito pela NWD), conferido por
 * {@link NwdQueryGuard} imediatamente antes de cada escrita. {@link NwdTxGuard} continua recusando a transação 5.
 *
 * <ul>
 *   <li>Chave de Ajustes ({@code Prefs.tripQueryEnabled}) DESLIGADA: {@link #request} devolve OFF e nada é chamado.</li>
 *   <li>Confirmação em dois toques ({@link #confirm}) e carro parado (pré-condição VEHICLE_STATIONARY do executor, modo real).</li>
 *   <li>Taxa: {@link CommandPolicy} (1 operação em voo, no máximo 3 quadros por 10 s, backoff 10/30/60 s depois de falha).</li>
 *   <li>Só se a caixa estiver presente: sem Binder vivo do CanService o executor recusa (BINDER_CONNECTED).</li>
 *   <li>Modo REAL (exceção nominal D6): só com {@link RealModeGate#tripButtonPermission} = chave ligada + identidade do APK da NWD
 *       ({@link NwdApkIdentity}: versionCode analisado e certificado esperado) TRUE, mais maturidade do trio PARKED_PILOT_APPROVED
 *       e todas as pré-condições (ACC, parado, sem ré, sem chamada, dados reais, RX observável). Qualquer falha = SIMULADO ou recusa.</li>
 *   <li>Resultado nunca é "sucesso" pelo retorno do Binder: sem RX do log da NWD vale "enviado, sem confirmação".</li>
 * </ul>
 * Nenhum dado de viagem, nome, número ou texto de mensagem passa por aqui.
 */
public final class TripQueryAction {
    /** Janela entre o primeiro e o segundo toque (confirmação). */
    public static final long CONFIRM_WINDOW_MS = 5_000L;

    /** Estado apresentado ao usuário. */
    public enum State { OFF, REFUSED, SIMULATED, AWAITING, ANSWERED, SENT_UNCONFIRMED, FAILED }

    /** Resultado só para exibição (texto fixo em pt-BR). */
    public static final class Outcome {
        public final State state;
        public final String text;
        public final QueryReport report;

        Outcome(State state, String text, QueryReport report) {
            this.state = state;
            this.text = text;
            this.report = report;
        }
    }

    private final BooleanSupplier switchOn;
    private final VehicleCommandExecutor ex;
    private final EmergencyStop stop;
    private final VehicleFactsReadOnlyAdapter facts;
    private final MonoClock clock;
    private long confirmUntilMs = -1;

    private static TripQueryAction shared;

    /** Instância única do processo (política, parada de emergência e auditoria sobrevivem à recriação da tela). */
    public static synchronized TripQueryAction shared(Context ctx, BooleanSupplier switchOn, NwdTripQueryTransport.BinderSource src) {
        if (shared == null) {
            VehicleFactsReadOnlyAdapter facts = new VehicleFactsReadOnlyAdapter(MonoClock.ELAPSED);
            facts.setIdentitySource(identitySource(NwdApkIdentity.androidProbe(ctx)));
            EmergencyStop stop = new EmergencyStop();
            VehicleCommandExecutor ex = new VehicleCommandExecutor(facts, new LiveRx(ctx),
                    new NwdTripQueryTransport(src), RealModeGate.tripButtonPermission(switchOn, facts), stop, new CommandAudit());
            shared = new TripQueryAction(switchOn, ex, stop, facts, MonoClock.ELAPSED);
        }
        return shared;
    }

    static VehicleFactsReadOnlyAdapter.IdentitySource identitySource(final NwdApkIdentity.Probe probe) {
        return new VehicleFactsReadOnlyAdapter.IdentitySource() {
            @Override public Tri identity() { return NwdApkIdentity.verify(probe); }
        };
    }

    /**
     * Observador de RX sobre o caminho existente (via NwdStoreRxObserver), com o perfil CAN relido a cada saúde (a chave
     * canapp_debug pode mudar entre consultas). Só lê; nunca grava no store nem abre logcat.
     */
    private static final class LiveRx implements RxObserver {
        private final Context ctx;
        private final NwdStoreRxObserver base;

        LiveRx(Context ctx) {
            this.ctx = ctx;
            this.base = NwdStoreRxObserver.ofSharedStore(ctx, null);
        }

        @Override public long nowMs() { return base.nowMs(); }

        @Override public Arrival latest(RaiseTripQuery q) { return base.latest(q); }

        @Override public Health health() {
            CanProfile prof = null;
            try {
                prof = CanProfile.read(new CanProfile.AndroidSource(ctx.getContentResolver(), Emulator.is()), false);
            } catch (RuntimeException e) { /* sem perfil: canapp_debug "não lido" bloqueia */ }
            return NwdStoreRxObserver.ofSharedStore(ctx, prof).health();
        }
    }

    /** Fronteira testável (executor/relógio injetados). */
    TripQueryAction(BooleanSupplier switchOn, VehicleCommandExecutor ex, EmergencyStop stop, VehicleFactsReadOnlyAdapter facts,
                    MonoClock clock) {
        this.switchOn = switchOn;
        this.ex = ex;
        this.stop = stop;
        this.facts = facts;
        this.clock = clock;
    }

    public boolean enabled() {
        try {
            return switchOn != null && switchOn.getAsBoolean();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Alimenta as pré-condições (carro parado, ré, ACC) com o snapshot que a tela já recebe. */
    public void observe(VehicleSnapshot s) { facts.observe(s); }

    /** Idem, com o OBD-II lido em paralelo (velocidade para "carro parado" quando a fonte ativa é o CAN). */
    public void observe(VehicleSnapshot s, VehicleSnapshot obd) { facts.observe(s, obd); }

    /** Informa se o Binder do CanService está vivo (caixa presente). */
    public void observeBinder(boolean connected) { facts.observeBinder(connected); }

    /** Parada de emergência de software: bloqueia tudo até reiniciar o app. */
    public void emergencyStop() { stop.trip(EmergencyStop.Cause.USER_BUTTON); }

    public boolean stopped() { return stop.isStopped(); }

    /**
     * Primeiro toque arma; segundo toque dentro de {@link #CONFIRM_WINDOW_MS} confirma e consome a armação.
     * Chave desligada nunca arma.
     */
    public synchronized boolean confirm() {
        if (!enabled()) {
            confirmUntilMs = -1;
            return false;
        }
        long now = clock.nowMs();
        if (confirmUntilMs >= 0 && now <= confirmUntilMs) {
            confirmUntilMs = -1;
            return true;
        }
        confirmUntilMs = now + CONFIRM_WINDOW_MS;
        return false;
    }

    /** Pedido do trio. Chamar FORA da thread de UI. Chave desligada: não toca em nada. Nunca lança. */
    public Outcome request() {
        if (!enabled()) return new Outcome(State.OFF, "Consulta desligada em Ajustes.", null);
        try {
            ex.policy().enableByUser();   // a chave de Ajustes É o consentimento do usuário para a política de taxa
            observeCallState();
            return map(ex.requestTrio());
        } catch (RuntimeException e) {
            return new Outcome(State.FAILED, "Falha ao consultar: " + e.getClass().getSimpleName(), null);
        }
    }

    /** Estado de chamada vindo do CallStateHub (só leitura); desconhecido ou velho = null = o executor recusa o envio real. */
    private void observeCallState() {
        Boolean active = null;
        try {
            CallStateHub.Snapshot c = CallStateHub.shared().snapshot();
            if (c != null && c.known && c.fresh() && c.state != CallState.UNKNOWN) active = c.state != CallState.IDLE;
        } catch (RuntimeException e) { /* desconhecido */ }
        facts.observePhoneCall(active);
    }

    /** Avalia a janela de resposta (1 s). Seguro de chamar sem consulta pendente. */
    public Outcome poll() {
        try {
            QueryReport r = ex.poll();
            return r == null ? new Outcome(State.OFF, "", null) : map(r);
        } catch (RuntimeException e) {
            return new Outcome(State.FAILED, "Falha ao consultar: " + e.getClass().getSimpleName(), null);
        }
    }

    /** Pedido + espera da janela, para thread de fundo (nunca a de UI). Espera no máximo ~1,5 s. */
    public Outcome requestAndWait() {
        Outcome o = request();
        long limit = System.currentTimeMillis() + CommandPolicy.TIMEOUT_MS + 500;
        while (o.state == State.AWAITING && System.currentTimeMillis() < limit) {
            try {
                Thread.sleep(150);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            o = poll();
        }
        return o;
    }

    static Outcome map(QueryReport r) {
        switch (r.status()) {
            case SIMULATED:
                return new Outcome(State.SIMULATED, "SIMULADO: nada foi enviado à caixa (identidade da NWD não confirmada ou modo real fechado).", r);
            case AWAITING_RX:
                return new Outcome(State.AWAITING, "Enviado. Aguardando resposta da caixa...", r);
            case ANSWERED:
                return new Outcome(State.ANSWERED, "Caixa respondeu (conferir nos cartões 0x33 e 0x35).", r);
            case REFUSED: {
                String why = r.reasons().isEmpty() ? "sem motivo registrado" : r.reasons().get(0);
                return new Outcome(State.REFUSED, "Não enviado: " + why, r);
            }
            case TX_FAILED:
            case ABORTED:
                return new Outcome(State.FAILED, "Falhou antes de terminar o pedido (ver auditoria).", r);
            default:   // ANSWERED_AMBIGUOUS_ONLY, NO_RESPONSE, SEM_RX_OBSERVAVEL
                return new Outcome(State.SENT_UNCONFIRMED, "Enviado, sem confirmação.", r);
        }
    }
}
