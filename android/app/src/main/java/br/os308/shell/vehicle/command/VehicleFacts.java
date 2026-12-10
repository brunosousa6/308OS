package br.os308.shell.vehicle.command;

/**
 * Estado do carro/sistema que as pré-condições consultam. Cada leitura devolve {@link Tri}: o implementador devolve UNKNOWN
 * quando não houver leitura válida e recente (nunca presume seguro). Ainda NÃO há implementação ligada ao app (adaptador pendente).
 */
public interface VehicleFacts {
    Tri nwdApkIdentityVerified();

    Tri binderConnected();

    /** TRUE somente se ACC ligado e dado fresco; FALSE = desligado (dado fresco); UNKNOWN = sem dado/velho. */
    Tri accOnFresh();

    Tri stationary();

    /** TRUE = em ré. */
    Tri reverseGear();

    /** TRUE = chamada em andamento. */
    Tri phoneCallActive();

    /** TRUE = a sessão/dados são simulados. */
    Tri simulatedMode();
}
