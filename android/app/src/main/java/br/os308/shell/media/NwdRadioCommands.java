package br.os308.shell.media;

import android.content.Context;
import android.content.Intent;

/**
 * ÚNICO ponto de envio de broadcast do 308 OS (ADR-008, rádio). Só transmite um {@link NwdMediaGuard.Verdict} APROVADO
 * do tipo BROADCAST: o pedido de frequência (sem extras) e a sintonia (um extra int FM). O Intent é montado a partir do
 * comando aprovado, dirigido ao pacote do rádio da NWD (receptor dinâmico, serviço de rádio (com.nwd.radio.service):175-179). A varredura
 * NwdReadOnlySweepTest exige que este seja o único arquivo com envio de broadcast.
 */
final class NwdRadioCommands {
    private NwdRadioCommands() {}

    static void send(Context app, NwdMediaGuard.Verdict v) {
        if (v == null || !v.allowed || v.command.kind != NwdMediaGuard.Kind.BROADCAST) {
            throw new IllegalArgumentException("broadcast: só comando aprovado pelo NwdMediaGuard");
        }
        NwdMediaGuard.Command c = v.command;
        Intent i = new Intent(c.target);
        if (NwdMediaGuard.ACTION_SOURCE.equals(c.target)) {
            // ADR-009: troca de fonte pedida ao kernel (mesmo Intent de KernelUtils.requestChangeSourceDirect), extra byte
            i.setPackage(NwdMediaGuard.KERNEL_PACKAGE);
            i.putExtra(NwdMediaGuard.EXTRA_SOURCE_ID, (byte) c.arg(0));
        } else if (NwdMediaGuard.ACTION_A2DP_CONTROL.equals(c.target)) {
            // Música BT pelo BTManager da NWD (com.bt.bc03): fonte 0 + tirar mudo do A2DP + tocar; extra int
            i.setPackage(NwdMediaGuard.BT_PACKAGE);
            i.putExtra(NwdMediaGuard.EXTRA_A2DP_COMMAND, c.arg(0));
        } else {
            i.setPackage(NwdMediaGuard.RADIO_PACKAGE);
            if (c.argCount() == 1) i.putExtra(NwdMediaGuard.EXTRA_RADIO_FREQ, c.arg(0));
        }
        app.sendBroadcast(i);
    }
}
