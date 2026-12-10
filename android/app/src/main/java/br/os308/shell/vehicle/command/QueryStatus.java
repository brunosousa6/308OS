package br.os308.shell.vehicle.command;

/** Estado de uma solicitação do trio. NENHUM estado é "sucesso" por causa do retorno do Binder. */
public enum QueryStatus {
    /** Recusada antes de qualquer TX (motivos em {@link QueryReport#reasons()}). */
    REFUSED,
    /** Enviada; aguardando RX na janela de 1 s. */
    AWAITING_RX,
    /** Pelo menos um quadro 0x33/0x35 associado no tempo (ainda sem prova causal). */
    ANSWERED,
    /** Só o 0x34 apareceu: ambíguo (pode ser espontâneo); não confirma o pedido. */
    ANSWERED_AMBIGUOUS_ONLY,
    /** Janela esgotada sem quadro válido, com o RX observável: "sem resposta" (não prova que a caixa não respondeu). */
    NO_RESPONSE,
    /** O RX deixou de ser observável durante a janela: não há como saber. */
    SEM_RX_OBSERVAVEL,
    /** O Binder recusou/lançou antes de completar o trio. */
    TX_FAILED,
    /** Interrompida por morte do serviço ou parada de emergência. */
    ABORTED,
    /** Execução SIMULADA (nada foi transmitido; nenhum dado produzido). */
    SIMULATED
}
