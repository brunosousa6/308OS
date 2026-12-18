package br.os308.aaengine

/**
 * Ponte entre o motor do Open Headunit (derivado, AGPL-3.0) e o serviço :aa do 308 OS (ADR-016).
 *
 * Substitui o que no OHU original eram chamadas diretas a AapService / AapProjectionActivity / broadcasts
 * (UI do OHU, fora do escopo do módulo). O serviço :aa registra uma implementação em [AaHost.listener].
 * Todas as chamadas podem vir de qualquer thread do motor; as implementações devem ser rápidas e não bloquear.
 * Todos os métodos têm implementação vazia por padrão: o motor funciona sem listener (útil em testes JVM).
 */
interface AaSessionListener {
    /** O usuário tocou em "Sair" dentro do Android Auto com a ação "minimizar para o launcher da central". */
    fun onMinimizeToHome() {}

    /** O usuário tocou em "Sair" dentro do Android Auto com a ação "voltar à Home do app". */
    fun onReturnToAppHome() {}

    /** O telefone pediu o sensor NIGHT (ou o botão de modo noturno foi pressionado): reenviar o estado dia/noite agora. */
    fun onRequestNightModeUpdate() {}

    /**
     * A sessão terminou e a configuração killOnDisconnect do motor está ligada. O OHU original encerrava serviço, tarefas e
     * processo; aqui a decisão é do serviço :aa. [userExit] = o usuário pediu o fim.
     */
    fun onKillOnDisconnectRequested(userExit: Boolean) {}

    /** Navegação do telefone (curva a curva) mudou: ação (texto), distância em metros (-1 = desconhecida) e via. */
    fun onNavigationUpdate(actionText: String, distanceMeters: Int, road: String) {}

    /** Navegação tipada ([EngineState].NAV_* e NAV_STATUS_*); não depende da preferência de notificações do motor. */
    fun onNavigationRich(actionText: String, distanceMeters: Int, road: String, maneuverCode: Int, navStatus: Int, roundaboutExit: Int) {}

    /** O telefone pediu foco de vídeo (ex.: navegação): o Shell deve trazer a tela do Android Auto à frente. */
    fun onProjectionRequested() {}

    /** A navegação terminou. */
    fun onNavigationEnded() {}

    /**
     * C18 (ADR-024): o telefone informou o estado das chamadas pelo canal PhoneStatus (mensagem 0x8001). [call] = a chamada
     * corrente ([AaPhoneStatus.current]: recebida tem prioridade; depois a primeira viva) ou null quando nenhuma. Pode vir
     * da thread do leitor do motor: não bloquear nem gravar aqui (nome, número e foto nunca vão para log).
     */
    fun onPhoneStatus(call: AaPhoneStatus.Call?) {}

    /**
     * C20: viagem e faixas da manobra corrente, do MESMO snapshot do [onNavigationRich] (chega logo depois, na mesma
     * ordem). [etaText] = hora de chegada formatada ("" = o telefone não informou); [totalDistanceMeters] = -1 quando
     * desconhecida; [lanes] = códigos compactos (<= 8, ordem física da via; 4 bits baixos = direção 0..9; bit 16 =
     * recomendada; vazio = sem faixas). Pode vir da thread do leitor do motor: não bloquear nem gravar aqui.
     */
    fun onNavigationTrip(etaText: String, totalDistanceMeters: Int, lanes: IntArray) {}
}

/** Ponto único de registro do [AaSessionListener] no processo :aa. */
object AaHost {
    @Volatile
    var listener: AaSessionListener? = null

    internal inline fun dispatch(block: AaSessionListener.() -> Unit) {
        listener?.block()
    }
}
