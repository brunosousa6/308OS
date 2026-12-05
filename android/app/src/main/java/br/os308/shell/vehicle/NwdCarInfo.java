package br.os308.shell.vehicle;

/**
 * Campos BRUTOS do CarInfo da NWD usados pelo 308 OS, exatamente como recebidos (sem validação nem conversão).
 * Os padrões abaixo repetem os do construtor de CarInfo (jadx sdk/data/CarInfo.java:179-233): int/float de tráfego = -1 e
 * byte de estado = -1 quando "não preenchido"; mCoolantTemp/mWaterTemp/mDoorOpen/mGear/mAccStatus/mOilConsumptionUnit
 * NÃO são inicializados (0). Um 0 nesses campos NÃO distingue "valor zero" de "nunca preenchido" (ver {@link NwdCanDecode}).
 * Os valores já vêm escalados pela NWD (divisões inteiras em RaiseCommonCanProtocalUtil.java:267-338), sem unidade declarada.
 */
public final class NwdCarInfo {
    /** Instante de recebimento no relógio MONOTÔNICO ({@link MonoClock}): único usado para frescor, idade e ordenação. */
    public long receivedAtMs;
    /** Relógio de parede no recebimento (System.currentTimeMillis): só exibição/log; pode recuar, nunca decide validade. */
    public long receivedWallMs;

    public int instantanSpeed = -1;
    public int engineSpeed = -1;
    public float coolantTemp;              // padrão 0.0f no CarInfo (não inicializado); -40 = byte 0 do quadro (sem dado)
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

    // ---- computador de bordo (todos retidos do Parcel; antes descartados)
    public int drivingMile = -1;           // mDrivingMile: odômetro, LE24 cru, unidade não declarada
    public int canDriverMileage = -1;      // mCanDriverMileage: "autonomia" pelo nome; LE16 /10, unidade não declarada
    public int equallySpeed = -1;          // mEquallySpeed: velocidade média, LE16 /100
    public float tripAMile = -1f;          // mTRIPAMile: LE24 /10 (divisão inteira)
    public float tripBMile = -1f;          // mTRIPBMile
    public float instantanOil = -1f;       // mInstantanOil: LE16 /10 (divisão inteira)
    public float averageOil = -1f;         // mAverageOil: LE16 /10
    public float oilSurplus = -1f;         // mOilSurplus: nível de combustível; nenhum analisador Peugeot o grava
    public float waterTemp;                // mWaterTemp: byte-40, padrão 0 (não inicializado)
    public byte safetyBelt = -1;           // mSafetyBelt: bit 5 de d1 do sub-tipo 6 (sentido do bit não verificado)
    public byte frontRightSafetyBelt = -1; // mFrontRightSafetyBelt: bit 4
    public byte bigLamps = -1;             // mBigLamps: bit 2; 0 com o farol baixo aceso (campo 2026-12-01): provável farol alto, não verificado
    public byte oilConsumptionUnit;        // mOilConsumptionUnit: código bruto (d5 do sub-tipo 7), sem mapeamento conhecido

    /**
     * Valores brutos de TODOS os campos do Parcel na ordem de {@link NwdCarInfoParser#fieldSpec} (Integer, Float, Byte ou
     * String). {@code null} quando o objeto não veio do parser (testes que montam só os campos tipados).
     */
    public Object[] raw;

    /** Resumo curto para o log de validação física (tag 308os.nwdcan). */
    public String summary() {
        return "spd=" + instantanSpeed + " rpm=" + engineSpeed + " clt=" + coolantTemp + " v=" + batteryVoltage
                + " out=" + outTempText + " acc=" + accStatus + " hb=" + handbrake + " L=" + leftTurnSignal
                + " R=" + rightTurnSignal + " gear=" + gear + " door=" + doorOpen + " tU=" + tempUnit + " sU=" + speedUnit;
    }
}
