package br.os308.shell.vehicle;

/**
 * Estado do enlace OBD (dono único do socket = a thread de coleta do provedor). Não substitui as strings de
 * {@code ObdInfo.status} (usadas pelas telas e testes); é um campo à parte, mais fino.
 */
public enum ObdLinkState {
    /** Central em espera (mcu_state != 1) ou ainda sem tentativa: nada de socket. */
    STANDBY,
    /** Pilha Bluetooth da central subindo (graça pós-ACC) ou GOC reiniciando (graça pós-Broken pipe): sem connect. */
    WAITING_GOC,
    /** open() do transporte em curso. */
    CONNECTING,
    /** Socket aberto; o adaptador ainda não confirmou (init AT/prompt). */
    VERIFYING_ELM,
    /** Adaptador confirmado (prompt + identificação/OK). Não diz que a ECU responde (ver ecuAlive). */
    CONNECTED,
    /** Chamada HFP ativa e a mitigação (flag desligada por padrão) está ligada: sem E/S, socket mantido. */
    CALL_ACTIVE,
    /** Falha de enlace/adaptador: socket fechado ou reinit em curso, com espera/orçamento. */
    RECOVERING,
    /** Operação de socket abandonada: nada novo até ela voltar e passar a quarentena (30 s dobrando até 10 min; nova geração a encurta). */
    BLOCKED,
    /**
     * Bloqueado pela trava de dono ({@link ObdOwnership}): outra instância a tem, o app foi liberado para atualização, o mecanismo
     * falhou (fail-closed) ou há processo legado: nenhum socket aqui (a causa distingue: {@link ObdCause}).
     */
    OTHER_INSTANCE
}
