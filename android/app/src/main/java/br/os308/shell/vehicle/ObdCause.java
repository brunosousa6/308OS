package br.os308.shell.vehicle;

import java.util.Locale;

/**
 * Causa tipada de uma falha/estado do enlace OBD (substitui o "contains" em mensagens espalhado pelo provedor).
 * As mensagens de texto continuam existindo (tela de Diagnóstico e logcat), mas a lógica decide pelo enum.
 * {@link #classify(String)} mapeia mensagens vindas de transportes que ainda só têm texto (ex.: IOException do socket).
 * Nenhum valor aqui carrega MAC: o texto já vem mascarado pelo transporte.
 */
public enum ObdCause {
    UNKNOWN,
    /** Central em espera (mcu_state != 1). */
    STANDBY,
    /** Pilha Bluetooth da central ainda subindo (graça pós-ACC). */
    WAITING_GOC,
    /** connect() do RFCOMM não voltou no prazo. */
    CONNECT_TIMEOUT,
    /** write() no socket não voltou no prazo (GOC com o SPP mudo). */
    WRITE_TIMEOUT,
    /** A central fechou o nosso socket (Broken pipe / reinício da GOC). */
    PEER_CLOSED,
    /** Fim de fluxo (EOF) lido do adaptador. */
    EOF,
    /** "all clients are connected": a vaga SPP da GOC ficou presa. */
    SLOT_STUCK,
    /** Há uma operação de socket abandonada ainda pendente: nada novo é iniciado por cima dela. */
    PENDING_BLOCKED,
    /** Resultado de uma geração antiga (callback tardio): descartado. */
    STALE_GENERATION,
    /** Chamada HFP ativa e a mitigação (flag, desligada por padrão) está ligada. */
    CALL_ACTIVE,
    /** Adaptador não confirmou (sem prompt/identificação/OK nos AT). */
    ADAPTER_NOT_VERIFIED,
    /** ELM respondeu mas a ECU não (NO DATA em tudo). */
    ECU_NO_DATA,
    /** ELM respondeu UNABLE TO CONNECT. */
    ECU_UNABLE_TO_CONNECT,
    /** O adaptador não respondeu a tempo (sem prompt). */
    ADAPTER_TIMEOUT,
    /** Sem Bluetooth/pareamento/permissão (nada a tentar). */
    BT_UNAVAILABLE,
    /** Operação interrompida (reloadObd/close): não é prazo esgotado e não penaliza o enlace nem vira abandono. */
    CANCELLED,
    /** Quarentena depois de uma operação abandonada que voltou: nenhum connect até passar o tempo desde o retorno. */
    QUARANTINE,
    /** Espera depois de fechar/trocar um socket em uso (a vaga SPP da GOC precisa de tempo para ser devolvida). */
    SETTLING,
    /** Outro processo (ou outro flavor) tem a trava de dono do OBD ({@link ObdOwnership}): nada de socket nem de viagem aqui. */
    OTHER_INSTANCE,
    /** FAIL-CLOSED: a trava de dono não pôde ser adquirida/verificada (erro do mecanismo, ex. SELinux): OBD e viagem bloqueados; retenta com recuo. */
    OWNER_LOCK_UNAVAILABLE,
    /** FAIL-CLOSED: processo legado do mesmo pacote (sem a trava) visto: OBD e viagem bloqueados; nunca é encerrado pelo app. */
    LEGACY_PROCESS;

    public static ObdCause classify(String msg) {
        if (msg == null) return UNKNOWN;
        String m = msg.toLowerCase(Locale.ROOT);
        if (m.contains("all clients are connected")) return SLOT_STUCK;
        if (m.contains("broken pipe")) return PEER_CLOSED;
        if (m.contains("tempo esgotado ao escrever")) return WRITE_TIMEOUT;
        if (m.contains("tempo esgotado ao conectar")) return CONNECT_TIMEOUT;
        if (m.contains("operacao anterior ainda pendente")) return PENDING_BLOCKED;
        if (m.contains("geracao antiga")) return STALE_GENERATION;
        if (m.contains("conexao encerrada")) return EOF;
        if (m.contains("sem permissao")) return BT_UNAVAILABLE;
        return UNKNOWN;
    }
}
