package br.os308.shell.vehicle.command;

import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Contrato por comando (spec 15). Imutável, criado só pelo catálogo. {@link #sha256()} é gravado na auditoria. */
public final class CommandContract {
    public enum Target { RAISE, NWD, BSI, ECU }

    public final CommandId id;
    public final String descricao, operacao;
    public final Target alvo;
    public final String versaoHardwareSoftware, origemEvidencia, protocolo;
    /** Payload que o canal recebe, em hexadecimal; null = ainda não existe payload (IDEA/SOURCE_FOUND): não executável. */
    public final String payloadExatoHex;
    public final String checksum;
    public final Set<Precondition> precondicoes;
    public final String modoExecucao;
    public final int timeoutMs;
    public final String respostaEsperada, idempotencia;
    /** -1 = sem limite por sessão além do orçamento de taxa. */
    public final int limitePorSessao;
    public final String audit, efeitoObservavel, reversao, riscos;
    public final CommandMaturity statusHomologacao;

    CommandContract(CommandId id, String descricao, String operacao, Target alvo, String versaoHardwareSoftware, String origemEvidencia,
                    String protocolo, String payloadExatoHex, String checksum, Set<Precondition> precondicoes, String modoExecucao,
                    int timeoutMs, String respostaEsperada, String idempotencia, int limitePorSessao, String audit,
                    String efeitoObservavel, String reversao, String riscos, CommandMaturity statusHomologacao) {
        this.id = id;
        this.descricao = descricao;
        this.operacao = operacao;
        this.alvo = alvo;
        this.versaoHardwareSoftware = versaoHardwareSoftware;
        this.origemEvidencia = origemEvidencia;
        this.protocolo = protocolo;
        this.payloadExatoHex = payloadExatoHex;
        this.checksum = checksum;
        this.precondicoes = Collections.unmodifiableSet(precondicoes.isEmpty() ? EnumSet.noneOf(Precondition.class) : EnumSet.copyOf(precondicoes));
        this.modoExecucao = modoExecucao;
        this.timeoutMs = timeoutMs;
        this.respostaEsperada = respostaEsperada;
        this.idempotencia = idempotencia;
        this.limitePorSessao = limitePorSessao;
        this.audit = audit;
        this.efeitoObservavel = efeitoObservavel;
        this.reversao = reversao;
        this.riscos = riscos;
        this.statusHomologacao = statusHomologacao;
    }

    CommandContract withMaturity(CommandMaturity m) {
        return new CommandContract(id, descricao, operacao, alvo, versaoHardwareSoftware, origemEvidencia, protocolo, payloadExatoHex,
                checksum, precondicoes, modoExecucao, timeoutMs, respostaEsperada, idempotencia, limitePorSessao, audit,
                efeitoObservavel, reversao, riscos, m);
    }

    /** Forma canônica estável (campo=valor por linha, na ordem da spec). */
    public String canonical() {
        StringBuilder s = new StringBuilder();
        s.append("id=").append(id).append('\n').append("descricao=").append(descricao).append('\n')
                .append("operacao=").append(operacao).append('\n').append("alvo=").append(alvo).append('\n')
                .append("versao=").append(versaoHardwareSoftware).append('\n').append("evidencia=").append(origemEvidencia).append('\n')
                .append("protocolo=").append(protocolo).append('\n').append("payload=").append(payloadExatoHex).append('\n')
                .append("checksum=").append(checksum).append('\n').append("precondicoes=").append(precondicoes).append('\n')
                .append("modo=").append(modoExecucao).append('\n').append("timeoutMs=").append(timeoutMs).append('\n')
                .append("resposta=").append(respostaEsperada).append('\n').append("idempotencia=").append(idempotencia).append('\n')
                .append("limiteSessao=").append(limitePorSessao).append('\n').append("audit=").append(audit).append('\n')
                .append("efeito=").append(efeitoObservavel).append('\n').append("reversao=").append(reversao).append('\n')
                .append("riscos=").append(riscos).append('\n').append("homologacao=").append(statusHomologacao);
        return s.toString();
    }

    /** SHA-256 (hex minúsculo) da forma canônica. */
    public String sha256() {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(canonical().getBytes(Charset.forName("UTF-8")));
            StringBuilder h = new StringBuilder();
            for (byte x : d) h.append(String.format(java.util.Locale.ROOT, "%02x", x & 0xFF));
            return h.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
