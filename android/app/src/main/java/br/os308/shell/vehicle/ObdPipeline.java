package br.os308.shell.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * Diagnóstico do OBD por camadas: responde "qual camada falhou?" a partir do estado que o provedor JÁ calcula
 * ({@link ObdLinkState}, {@link ObdCause}, {@link ObdLayers}). Puro: não abre socket, não envia comando, não muda política.
 *
 * <p>Regra de honestidade: camada depois da que falhou fica {@link Level#PENDING}; camada antes dela só é {@link Level#OK}
 * com evidência (senão {@link Level#UNKNOWN}). A GOC não entrega ao app o motivo de uma recusa (ex.: HCI_ERROR_AUTH_FAIL só
 * aparece no log dela), então uma falha de RFCOMM nunca é apresentada como "PIN errado".
 *
 * <p>Os eventos trazem só enums e tempo monotônico: nenhum endereço, nome ou resposta bruta.
 */
public final class ObdPipeline {
    public enum Stage {
        OWNER("Trava de dono"), ADAPTER("Adaptador escolhido"), GOC("Bluetooth da central (GOC)"), RFCOMM("Canal serial (RFCOMM)"),
        ELM("Adaptador ELM responde"), ECU("Carro responde"), PIDS("PIDs ao vivo"), STABLE("Estável");

        public final String label;

        Stage(String label) { this.label = label; }
    }

    public enum Level { OK, RUNNING, WAITING, FAILED, UNKNOWN, PENDING, NOT_APPLICABLE }

    /** PIDs ao vivo sem interrupção por este tempo = estável. Critério de exibição, não medida do fabricante. */
    public static final long STABLE_MS = 60_000;
    static final int CAP = 48;

    /** Entrada: fotografia do estado do provedor num instante. */
    public static final class Input {
        public boolean configured;
        public boolean bluetooth;
        public boolean simulated;
        /** mcu_state já lido e ativo, fora da graça (null = desconhecido). */
        public Boolean gocReady;
        public ObdLinkState link = ObdLinkState.STANDBY;
        public ObdCause cause = ObdCause.UNKNOWN;
        public ObdLayers layers = new ObdLayers(false, false, null, 0, -1);
    }

    public static final class Event {
        public final long atMono;
        public final Stage stage;
        public final Level level;
        public final ObdCause cause;

        Event(long atMono, Stage stage, Level level, ObdCause cause) {
            this.atMono = atMono;
            this.stage = stage;
            this.level = level;
            this.cause = cause;
        }
    }

    /** Fotografia imutável para a tela. */
    public static final class View {
        public final Level[] levels;
        /** Camada em que o enlace está parado (STABLE/OK = tudo certo). */
        public final Stage at;
        public final Level level;
        public final ObdCause cause;
        public final boolean simulated;

        View(Level[] levels, Stage at, ObdCause cause, boolean simulated) {
            this.levels = levels;
            this.at = at;
            this.level = levels[at.ordinal()];
            this.cause = cause;
            this.simulated = simulated;
        }

        public Level of(Stage s) { return levels[s.ordinal()]; }
    }

    private final List<Event> events = new ArrayList<>();
    private View last;
    private long liveSince = -1, rfcommSince = -1, elmAt = -1;
    private long firstDataMs = -1, elmMs = -1;
    private int drops, callPauses;
    private long total;

    /** Classifica a entrada. {@code liveForMs}: há quanto tempo os PIDs estão ao vivo sem interrupção (-1 = não estão). */
    static View classify(Input in, long liveForMs) {
        Level[] v = new Level[Stage.values().length];
        for (int i = 0; i < v.length; i++) v[i] = Level.PENDING;
        ObdCause c = in.cause == null ? ObdCause.UNKNOWN : in.cause;
        if (!in.configured) {
            v[Stage.OWNER.ordinal()] = Level.UNKNOWN;
            v[Stage.ADAPTER.ordinal()] = Level.FAILED;
            return new View(v, Stage.ADAPTER, ObdCause.BT_UNAVAILABLE, in.simulated);
        }
        if (in.link == ObdLinkState.OTHER_INSTANCE || c == ObdCause.OTHER_INSTANCE || c == ObdCause.OWNER_LOCK_UNAVAILABLE || c == ObdCause.LEGACY_PROCESS) {
            v[Stage.OWNER.ordinal()] = Level.FAILED;
            return new View(v, Stage.OWNER, c, in.simulated);
        }
        v[Stage.OWNER.ordinal()] = Level.OK;
        v[Stage.ADAPTER.ordinal()] = Level.OK;
        v[Stage.GOC.ordinal()] = !in.bluetooth ? Level.NOT_APPLICABLE : in.gocReady == null ? Level.UNKNOWN : in.gocReady ? Level.OK : Level.WAITING;

        boolean open = in.layers.transportOpen;
        if (open) {
            if (in.bluetooth) v[Stage.GOC.ordinal()] = Level.OK;   // canal aberto prova a pilha de pé
            v[Stage.RFCOMM.ordinal()] = Level.OK;
            if (c == ObdCause.CALL_ACTIVE || in.link == ObdLinkState.CALL_ACTIVE) {
                v[Stage.ELM.ordinal()] = Level.WAITING;
                return new View(v, Stage.ELM, ObdCause.CALL_ACTIVE, in.simulated);
            }
            if (!in.layers.elmResponding) {
                boolean bad = c == ObdCause.ADAPTER_NOT_VERIFIED || c == ObdCause.ADAPTER_TIMEOUT;
                v[Stage.ELM.ordinal()] = bad ? Level.FAILED : Level.RUNNING;
                return new View(v, Stage.ELM, c, in.simulated);
            }
            v[Stage.ELM.ordinal()] = Level.OK;
            if (!in.layers.live) {
                // já houve dado nesta sessão: a ECU parou; nunca houve: ainda procurando, salvo causa explícita da ECU
                boolean bad = c == ObdCause.ECU_NO_DATA || c == ObdCause.ECU_UNABLE_TO_CONNECT || c == ObdCause.ADAPTER_TIMEOUT;
                v[Stage.ECU.ordinal()] = bad ? Level.FAILED : Level.RUNNING;
                return new View(v, Stage.ECU, c, in.simulated);
            }
            v[Stage.ECU.ordinal()] = Level.OK;
            if (in.layers.validPids <= 0) {
                v[Stage.PIDS.ordinal()] = Level.RUNNING;
                return new View(v, Stage.PIDS, c, in.simulated);
            }
            v[Stage.PIDS.ordinal()] = Level.OK;
            v[Stage.STABLE.ordinal()] = liveForMs >= STABLE_MS ? Level.OK : Level.RUNNING;
            return new View(v, Stage.STABLE, c, in.simulated);
        }

        switch (c) {
            case STANDBY:
            case WAITING_GOC:
                if (in.bluetooth) return stop(v, Stage.GOC, Level.WAITING, c, in);
                break;
            case SLOT_STUCK:
                return stop(v, Stage.GOC, Level.FAILED, c, in);
            case BT_UNAVAILABLE:
                return stop(v, Stage.ADAPTER, Level.FAILED, c, in);
            case ADAPTER_NOT_VERIFIED:
            case ADAPTER_TIMEOUT:          // socket já fechado pelo provedor depois da falha: a camada culpada continua sendo o ELM
                v[Stage.RFCOMM.ordinal()] = Level.OK;
                if (in.bluetooth) v[Stage.GOC.ordinal()] = Level.OK;
                return stop(v, Stage.ELM, Level.FAILED, c, in);
            case ECU_NO_DATA:
            case ECU_UNABLE_TO_CONNECT:
                v[Stage.RFCOMM.ordinal()] = Level.OK;
                v[Stage.ELM.ordinal()] = Level.OK;
                if (in.bluetooth) v[Stage.GOC.ordinal()] = Level.OK;
                return stop(v, Stage.ECU, Level.FAILED, c, in);
            case CALL_ACTIVE:
            case SETTLING:
            case QUARANTINE:
            case CANCELLED:
            case STALE_GENERATION:
                return stop(v, Stage.RFCOMM, Level.WAITING, c, in);
            case CONNECT_TIMEOUT:
            case WRITE_TIMEOUT:
            case PEER_CLOSED:
            case EOF:
            case PENDING_BLOCKED:
                return stop(v, Stage.RFCOMM, Level.FAILED, c, in);
            default:
                break;
        }
        if (in.bluetooth && in.gocReady != null && !in.gocReady) return stop(v, Stage.GOC, Level.WAITING, c, in);
        boolean failed = in.link == ObdLinkState.RECOVERING || in.link == ObdLinkState.BLOCKED;
        return stop(v, Stage.RFCOMM, failed ? Level.FAILED : in.link == ObdLinkState.CONNECTING ? Level.RUNNING : Level.WAITING, c, in);
    }

    private static View stop(Level[] v, Stage s, Level l, ObdCause c, Input in) {
        v[s.ordinal()] = l;
        for (int i = s.ordinal() + 1; i < v.length; i++) v[i] = Level.PENDING;
        return new View(v, s, c, in.simulated);
    }

    /** Amostra o estado (chamador: passo de 1 s da Vehicle API; a resolução dos tempos é essa). Registra só mudanças. */
    public synchronized View observe(Input in, long nowMono) {
        boolean live = in.configured && in.layers.live && in.layers.validPids > 0;
        if (live) {
            if (liveSince < 0) liveSince = nowMono;
        } else {
            if (liveSince >= 0) drops++;
            liveSince = -1;
        }
        View v = classify(in, liveSince < 0 ? -1 : nowMono - liveSince);
        boolean open = v.of(Stage.RFCOMM) == Level.OK && in.layers.transportOpen;
        if (open && rfcommSince < 0) {
            rfcommSince = nowMono;
            elmAt = -1;
            elmMs = -1;
            firstDataMs = -1;
        } else if (!open) {
            rfcommSince = -1;
        }
        if (open && in.layers.elmResponding && elmAt < 0) {
            elmAt = nowMono;
            elmMs = nowMono - rfcommSince;
        }
        if (open && live && firstDataMs < 0) firstDataMs = nowMono - rfcommSince;
        if (last == null || last.at != v.at || last.level != v.level || last.cause != v.cause) {
            if (v.cause == ObdCause.CALL_ACTIVE && (last == null || last.cause != ObdCause.CALL_ACTIVE)) callPauses++;
            total++;
            if (events.size() >= CAP) events.remove(0);
            events.add(new Event(nowMono, v.at, v.level, v.cause));
        }
        last = v;
        return v;
    }

    public synchronized View last() { return last; }

    public synchronized List<Event> events() { return new ArrayList<>(events); }

    /** Eventos que saíram do anel (o histórico é limitado). */
    public synchronized long dropped() { return total - events.size(); }

    /** ms entre o canal aberto e o ELM confirmado na conexão atual/última (-1 = não ocorreu). */
    public synchronized long elmMs() { return elmMs; }

    public synchronized long firstDataMs() { return firstDataMs; }

    public synchronized int liveDrops() { return drops; }

    public synchronized int callPauses() { return callPauses; }

    private static String mark(Level l) {
        switch (l) {
            case OK: return "OK";
            case RUNNING: return "em andamento";
            case WAITING: return "aguardando";
            case FAILED: return "FALHOU";
            case UNKNOWN: return "desconhecido";
            case NOT_APPLICABLE: return "não se aplica";
            default: return "—";
        }
    }

    public static String explain(ObdCause c) {
        switch (c == null ? ObdCause.UNKNOWN : c) {
            case STANDBY: return "central em espera (ACC)";
            case WAITING_GOC: return "o Bluetooth da central ainda está iniciando";
            case SLOT_STUCK: return "a vaga serial da central ficou presa; ela volta quando o Bluetooth reiniciar (ciclo de ACC)";
            case BT_UNAVAILABLE: return "sem adaptador escolhido/pareado: parear pelo Bluetooth da central e escolher em Ajustes";
            case CONNECT_TIMEOUT: return "o adaptador não aceitou o canal no prazo (desligado, longe, em uso por outro app ou pareamento recusado; a central não informa qual)";
            case WRITE_TIMEOUT: return "o canal abriu mas parou de aceitar dados";
            case PEER_CLOSED: return "a central fechou o canal";
            case EOF: return "o adaptador encerrou o canal";
            case PENDING_BLOCKED: return "há uma operação anterior ainda presa";
            case QUARANTINE: return "pausa de segurança depois de uma operação presa";
            case SETTLING: return "esperando a central liberar a vaga serial";
            case CALL_ACTIVE: return "pausado pela chamada (prioridade do telefone)";
            case ADAPTER_NOT_VERIFIED: return "o canal abriu, mas o aparelho não se identificou como ELM327";
            case ADAPTER_TIMEOUT: return "o adaptador parou de responder";
            case ECU_NO_DATA: return "o adaptador responde, o carro não (ignição desligada ou sem dado)";
            case ECU_UNABLE_TO_CONNECT: return "o adaptador não conseguiu falar com o carro (protocolo/ignição)";
            case OTHER_INSTANCE: return "outra instância do 308 OS usa o OBD";
            case OWNER_LOCK_UNAVAILABLE: return "a trava de dono falhou: OBD bloqueado por segurança";
            case LEGACY_PROCESS: return "processo antigo do 308 OS ativo: reinicie a central";
            case CANCELLED: return "operação interrompida";
            case STALE_GENERATION: return "resultado antigo descartado";
            default: return "sem causa informada";
        }
    }

    public synchronized String text(long nowMono) {
        if (last == null) return "Sem amostra ainda.";
        StringBuilder b = new StringBuilder();
        if (last.simulated) b.append("SIMULADO\n");
        for (Stage s : Stage.values()) b.append(s.label).append(": ").append(mark(last.of(s))).append('\n');
        if (last.cause != ObdCause.UNKNOWN && last.level != Level.OK) b.append("Motivo: ").append(explain(last.cause)).append('\n');
        b.append("Canal→ELM ").append(secs(elmMs)).append(" · canal→1º dado ").append(secs(firstDataMs))
                .append(" · quedas ").append(drops).append(" · pausas por chamada ").append(callPauses).append('\n');
        int from = Math.max(0, events.size() - 6);
        for (int i = events.size() - 1; i >= from; i--) {
            Event e = events.get(i);
            b.append("há ").append(Math.max(0, nowMono - e.atMono) / 1000).append(" s: ").append(e.stage.label).append(' ').append(mark(e.level));
            if (e.cause != ObdCause.UNKNOWN) b.append(" (").append(e.cause).append(')');
            b.append('\n');
        }
        return b.toString().trim();
    }

    private static String secs(long ms) { return ms < 0 ? "—" : (ms / 1000) + " s"; }
}
