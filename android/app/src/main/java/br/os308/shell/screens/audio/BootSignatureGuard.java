package br.os308.shell.screens.audio;

import br.os308.shell.media.NativeAudioBootPolicy;
import br.os308.shell.media.NwdEqBaseline;

/**
 * Proteção do gatilho de boot (puro). O {@link NativeAudioBootPolicy} só libera a restauração quando vê no Settings a
 * assinatura do reset da NWD: preset 1 e loudness 0 ({@code NativeAudioBootPolicy#resetSeen}). Um perfil ou preset SALVO com
 * essa mesma assinatura seria indistinguível do reset e reabriria a corrida da vc48 (docs/rom09/AUDIO_SOURCE_CAPABILITIES.md
 * seção 4.3, "Lacuna do gatilho resetSeen"). Por isso a gravação é recusada aqui. A regra delega ao próprio gatilho, para as duas
 * não divergirem; a única extensão é conservadora: preset 1 com loudness desconhecido também é recusado.
 */
public final class BootSignatureGuard {
    public static final String MESSAGE = "Não salvo: preset 1 da central com loudness desligado é igual ao reset que a NWD faz ao ligar "
            + "e confundiria a restauração. Use Graves/Agudos (ajuste personalizado) ou ligue o loudness (com confirmação) e salve de novo.";

    private BootSignatureGuard() { }

    /** true = este estado tem a assinatura do reset (ou pode ter, se o loudness é desconhecido com preset 1). */
    public static boolean matchesResetSignature(NwdEqBaseline b) {
        if (b == null) return false;
        if (NativeAudioBootPolicy.resetSeen(b)) return true;
        return b.eq != null && b.eq.intValue() == 1 && b.loudness == null;
    }

    /** null = pode gravar; senão a mensagem para a UI. */
    public static String rejectReason(NwdEqBaseline b) { return matchesResetSignature(b) ? MESSAGE : null; }

    /** Variante para valores soltos (preset e loudness lidos do Settings). */
    public static String rejectReason(Integer eq, Integer loudness) {
        NwdEqBaseline b = new NwdEqBaseline();
        b.eq = eq;
        b.loudness = loudness;
        return rejectReason(b);
    }
}
