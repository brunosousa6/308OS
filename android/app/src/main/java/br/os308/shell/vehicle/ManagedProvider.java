package br.os308.shell.vehicle;

/**
 * Ciclo de vida opcional de um provedor: ligado quando o usuário o seleciona e desligado ao trocar de fonte
 * (para soltar inscrições/ligações em serviços externos). Os demais provedores não precisam implementar.
 */
public interface ManagedProvider {
    void activate();

    void deactivate();
}
