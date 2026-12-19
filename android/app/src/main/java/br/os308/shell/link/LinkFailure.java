package br.os308.shell.link;

import java.io.IOException;
import java.net.BindException;
import java.net.SocketTimeoutException;
import java.security.GeneralSecurityException;

import javax.net.ssl.SSLException;

/**
 * Motivo pelo qual a ponte com o celular parou, com a frase para a tela (o que houve) e o que fazer. Só enumerações e textos
 * fixos: nunca nome, número, título nem texto de mensagem (nem a mensagem de exceção do sistema, que pode trazer endereço).
 * A classificação lê as mensagens de {@link PhoneLink}; cada mensagem de lá tem uma entrada própria (teste em PhoneScreenModelTest).
 */
public enum LinkFailure {
    NENHUMA("", ""),
    NAO_PAREADO("Celular ainda não pareado.", "Toque em Parear, com o carro parado, e confirme o código no celular."),
    CERTIFICADO_MUDOU("O celular apresentou outra identidade e a conexão foi recusada por segurança.",
            "Se você reinstalou o KDE Connect, toque em Esquecer celular e pareie de novo."),
    IDENTIDADE_MUDOU("A identidade do celular mudou no meio da conexão. Conexão recusada.",
            "Tente de novo. Se repetir, toque em Esquecer celular e pareie de novo."),
    IDENTIDADE_INVALIDA("O aparelho que respondeu não se identificou como um celular com KDE Connect.",
            "Confira se o celular está no mesmo Wi-Fi e com o KDE Connect aberto."),
    PROTOCOLO_ANTIGO("O KDE Connect do celular é antigo demais para uma conexão segura.",
            "Atualize o KDE Connect no celular e tente de novo."),
    PAREAMENTO_RECUSADO("O pareamento foi recusado ou desfeito no celular.",
            "Toque em Parear e aceite o pedido na notificação do KDE Connect."),
    SEM_RESPOSTA("O celular não respondeu.",
            "Ligue o hotspot do celular, conecte a central nele e abra o KDE Connect uma vez."),
    SEM_PORTA("Nenhuma porta livre para a conexão (1716 a 1764).",
            "Feche outros apps de conexão com o celular e tente de novo."),
    ENLACE_CAIU("A conexão com o celular caiu.",
            "A central tenta voltar sozinha. Se não voltar, confira o Wi-Fi e a economia de bateria do KDE Connect."),
    ENLACE_FECHADO("Conexão encerrada.", "Nada a fazer."),
    PACOTE_GRANDE("O celular mandou um pacote grande demais e a conexão foi encerrada.",
            "Tente de novo. Se repetir, atualize o KDE Connect."),
    TEMPO_ESGOTADO("O celular não confirmou a tempo.",
            "Toque em Parear de novo e aceite o pedido no celular em até 30 segundos."),
    SEGURANCA("A conexão segura (TLS) com o celular falhou.",
            "Tente de novo. Se repetir, toque em Esquecer celular e pareie de novo."),
    RELOGIO("A central está sem data e hora válidas, então não consegue criar a chave de segurança.",
            "Ajuste a data e a hora da central e tente de novo."),
    REDE("Falha de rede ao falar com o celular.", "Confira o Wi-Fi da central e do celular."),
    SEM_WIFI("A central não está em uma rede Wi-Fi.", "Conecte a central ao hotspot do celular."),
    CHAVE_DESLIGADA("A função Celular está desligada.", "Ligue a chave Celular (ponte).");

    /** O que houve. */
    public final String frase;
    /** O que fazer. */
    public final String acao;

    LinkFailure(String frase, String acao) { this.frase = frase; this.acao = acao; }

    /** Classifica o que {@link PhoneLink#run} lançou. Qualquer coisa desconhecida vira {@link #REDE}, nunca texto da exceção. */
    public static LinkFailure of(Throwable t) {
        if (t == null) return NENHUMA;
        if (t instanceof IllegalStateException) return RELOGIO;   // LinkIdentity.create: relógio sem hora válida
        if (t instanceof SocketTimeoutException) return TEMPO_ESGOTADO;
        if (t instanceof BindException) return SEM_PORTA;
        if (t instanceof GeneralSecurityException || t instanceof SSLException) return SEGURANCA;
        String m = t instanceof IOException ? t.getMessage() : null;
        if (m == null) return REDE;
        if (m.equals("celular não pareado")) return NAO_PAREADO;
        if (m.startsWith("certificado do celular mudou")) return CERTIFICADO_MUDOU;
        if (m.equals("identidade mudou no TLS")) return IDENTIDADE_MUDOU;
        if (m.equals("identidade inválida")) return IDENTIDADE_INVALIDA;
        if (m.startsWith("KDE Connect antigo")) return PROTOCOLO_ANTIGO;
        if (m.startsWith("pareamento recusado")) return PAREAMENTO_RECUSADO;
        if (m.equals("celular não respondeu")) return SEM_RESPOSTA;
        if (m.equals("sem porta")) return SEM_PORTA;
        if (m.equals("enlace caiu") || m.equals("sem enlace")) return ENLACE_CAIU;
        if (m.equals("enlace fechado")) return ENLACE_FECHADO;
        if (m.equals("pacote grande demais")) return PACOTE_GRANDE;
        return REDE;
    }

    /** Falha que exige ação do usuário: a ponte não deve ficar tentando sozinha (pareamento perdido/recusado, hora inválida). */
    public boolean needsUser() {
        return this == CERTIFICADO_MUDOU || this == PAREAMENTO_RECUSADO || this == PROTOCOLO_ANTIGO || this == RELOGIO
                || this == NAO_PAREADO || this == IDENTIDADE_MUDOU;
    }
}
