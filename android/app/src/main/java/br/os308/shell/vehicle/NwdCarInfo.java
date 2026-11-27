package br.os308.shell.vehicle;

/**
 * Campos BRUTOS do CarInfo da NWD usados pelo 308 OS, exatamente como recebidos (sem validação nem conversão).
 * Os padrões abaixo repetem os do construtor de CarInfo: int/float de tráfego = -1 e byte de estado = -1 quando
 * "não preenchido"; mCoolantTemp/mDoorOpen/mGear/mAccStatus NÃO são inicializados (0). Um 0 nesses campos NÃO
 * distingue "valor zero" de "nunca preenchido" (ver {@link NwdCanDecode}).
 */
public final class NwdCarInfo {
    public long receivedAtMs;

    public int instantanSpeed = -1;
    public int engineSpeed = -1;
    public float coolantTemp;              // padrão 0.0f no CarInfo (não inicializado)
    public float batteryVoltage = -1f;
    public byte handbrake = -1;
    public byte leftTurnSignal = -1;
    public byte rightTurnSignal = -1;
    public byte accStatus;                 // padrão 0
    public byte doorOpen;                  // padrão 0; flag único, sem posição da porta
    public byte gear;                      // padrão 0; codificação específica do fornecedor (não verificada)
    public byte tempUnit;
    public byte speedUnit;
    public String outTempText;             // mstrOuttemp, ex.: "25℃" (formato por fornecedor)

    /** Resumo curto para o log de validação física (tag 308os.nwdcan). */
    public String summary() {
        return "spd=" + instantanSpeed + " rpm=" + engineSpeed + " clt=" + coolantTemp + " v=" + batteryVoltage
                + " out=" + outTempText + " acc=" + accStatus + " hb=" + handbrake + " L=" + leftTurnSignal
                + " R=" + rightTurnSignal + " gear=" + gear + " door=" + doorOpen + " tU=" + tempUnit + " sU=" + speedUnit;
    }
}
