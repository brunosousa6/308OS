package br.os308.shell.vehicle;

/**
 * Decodificador do CarInfo (Parcelable) do serviço CAN da NWD, SOMENTE LEITURA, sobre {@link NwdParcelReader}.
 * Ordem EXATA dos campos = CarInfo.writeToParcel / CarInfo(Parcel) do jadx de com.nwd.can.setting
 * (v.26.01.27A_3.0[2600]; sdk/data/CarInfo.java:345-486 e 543-684; as duas ordens são idênticas, 142 campos;
 * o campo de índice i está na linha 345+i do writeToParcel).
 * Tipos: I=int, B=byte (um int de 4 bytes no Parcel), F=float, S=String. CONFIRMADO no código; não validado em hardware.
 * O payload deve ser consumido por completo: sobra ou falta de dados = layout incompatível (rejeita, nunca adivinha).
 * Todos os 142 campos são retidos em {@link NwdCarInfo#raw} (dump de campo); os usados pelo 308 OS também vão para campos
 * tipados. Não há campo de versão no Parcel: versão diferente só aparece como falta/sobra de dados ou troca de tipo (rejeita).
 */
public final class NwdCarInfoParser {
    private NwdCarInfoParser() {}

    /** "TIPO:campo" na ordem do Parcel. */
    static final String[] FIELDS = {
        "I:mDrivingMile",
        "I:mDrivingMile1",
        "I:mDrivingMile2",
        "I:mDrivingMile3",
        "I:mCanDriverMileage",
        "I:mCanDriverMileage2",
        "I:mCanDriverMileage3",
        "F:mElecPow1",
        "F:mElecPow2",
        "F:mElecPow3",
        "I:mElecCanDriver1",
        "I:mElecCanDriver2",
        "I:mElecCanDriver3",
        "F:mTRIPAMile",
        "F:mTRIPBMile",
        "I:mInstantanSpeed",
        "I:mEquallySpeed",
        "I:mEquallySpeed2",
        "I:mEquallySpeed3",
        "B:mSpeedUnit",
        "I:mDriverTime1",
        "I:mDriverTime2",
        "I:mDriverTime3",
        "I:mEngineSpeed",
        "F:mCoolantTemp",
        "F:mInstantanOil",
        "F:mAverageOil",
        "F:mAverageOil2",
        "F:mAverageOil3",
        "B:mOilConsumptionUnit",
        "F:mOilSurplus",
        "B:mOilLowWarning",
        "F:mBatteryVoltage",
        "F:mElectric",
        "B:mBatteryVoltageStatus",
        "I:mBatteryCapacity",
        "B:mSafetyBelt",
        "B:mFrontRightSafetyBelt",
        "B:mHandbrake",
        "B:mCleaningLiquid",
        "I:mFrontLeftDoorLock",
        "I:mFrontRightDoorLock",
        "I:mBackLeftDoorLock",
        "I:mBackRightDoorLock",
        "I:mBackDoorLock",
        "B:mHighbeam",
        "B:mDippedheadlight",
        "B:mBeforeFogLamps",
        "B:mAfterFogLamps",
        "B:mRightTurnSignal",
        "B:mLeftTurnSignal",
        "B:mHazardWarningSignal",
        "B:mBigLamps",
        "B:mSmallLamps",
        "B:mLampWidthLight",
        "B:mBackLight",
        "B:mBrakeLight",
        "B:mCautionLight",
        "B:mComfurtableUnit",
        "I:mComfurtableValue",
        "B:mComfurtableMax",
        "B:mCurrentMachineOil",
        "B:mMileageUnit",
        "B:mMachineOilCheckSign",
        "I:mMachineOilCheckDay",
        "B:mMachineOilCheckDaySign",
        "I:mMachineOilCheckMile",
        "B:mMachineOilCheckMileSign",
        "B:mTireCheckSign",
        "I:mTireCheckDay",
        "B:mTireCheckDaySign",
        "I:mTireCheckMile",
        "B:mTireCheckMileSign",
        "B:mCarCheckSign",
        "B:mCarCheckMonth",
        "I:mCarCheckDay",
        "B:mCarCheckDaySign",
        "I:mCarCheckMile",
        "B:mCarCheckMileSign",
        "B:mTempUnit",
        "S:mstrOuttemp",
        "S:mstrWaterTemp",
        "I:mCarInPm",
        "I:mCarOutPm",
        "B:mRainWipwerLevel",
        "B:mAccStatus",
        "F:mWaterTemp",
        "F:mTyrePulseData",
        "F:mTyrePulseData_LeftFront",
        "F:mTyrePulseData_RightFront",
        "F:mTyrePulseData_LeftBack",
        "F:mTyrePulseData_RightBack",
        "B:mCarKeyStatus",
        "B:mRoadStatus",
        "B:mTireStatus",
        "B:mDoorOpen",
        "B:mCheckEngine",
        "B:mTransmission",
        "B:mAirBag",
        "B:mAirBag2",
        "B:mCoolantTempStatus",
        "B:mEpsStatus",
        "B:mEspStatus",
        "B:mParkingIndicator",
        "B:mGear",
        "B:mPowerLimitIndicator",
        "B:mReadyIndicator",
        "B:mChargingCableIndicator",
        "B:mChargingIndicator",
        "B:mABSIndicator",
        "B:mDriveMode",
        "B:mDrivingMode",
        "B:mInstrumentTheme",
        "F:mChargingVoltage",
        "F:mChargingCurrent",
        "I:mChargingPower",
        "I:mSingleMileage",
        "I:mEnergyRecoveryPower",
        "I:mRemainingChargingTimeH",
        "I:mRemainingChargingTimeM",
        "B:mBatteryFailure",
        "B:mBatteryCoolantTemp",
        "B:mABSFailure",
        "B:mBUV",
        "B:mGeneralFault",
        "B:mVCUFailure",
        "B:mDriveSystemCoolantTemp",
        "B:mOPCAlarm",
        "B:mPowerChargingIndicator",
        "B:mHandbrakeFailure",
        "B:mSystemFailure",
        "B:mCruiseControl1",
        "B:mCruiseControl2",
        "B:mMaintenanceLight",
        "B:mLED_BLight",
        "B:mWaveLight",
        "B:mSystemWarning",
        "B:mBrakeWarning",
        "F:mBatteryTemp",
        "S:mBatteryTempStr",
        "S:mRecoveryLevelStr",
        "B:mRecoveryLevel"
    };

    /**
     * Campos que o construtor de CarInfo inicializa com -1 (jadx sdk/data/CarInfo.java:180-232; 53 campos). Os demais
     * começam em 0/0f/null: um 0 neles não distingue "valor zero" de "nunca preenchido".
     */
    static final String[] CTOR_MINUS_ONE = {
        "mDrivingMile", "mDrivingMile1", "mDrivingMile2", "mDrivingMile3", "mCanDriverMileage", "mCanDriverMileage2",
        "mCanDriverMileage3", "mElecPow1", "mElecPow2", "mElecPow3", "mElecCanDriver1", "mElecCanDriver2", "mElecCanDriver3",
        "mTRIPAMile", "mTRIPBMile", "mInstantanSpeed", "mEquallySpeed", "mEquallySpeed2", "mEquallySpeed3", "mDriverTime1",
        "mDriverTime2", "mDriverTime3", "mEngineSpeed", "mInstantanOil", "mAverageOil", "mAverageOil2", "mAverageOil3",
        "mOilSurplus", "mBatteryVoltage", "mElectric", "mBatteryVoltageStatus", "mBatteryCapacity", "mSafetyBelt",
        "mFrontRightSafetyBelt", "mHandbrake", "mCleaningLiquid", "mFrontLeftDoorLock", "mFrontRightDoorLock",
        "mBackLeftDoorLock", "mBackRightDoorLock", "mHighbeam", "mDippedheadlight", "mBeforeFogLamps", "mAfterFogLamps",
        "mRightTurnSignal", "mLeftTurnSignal", "mHazardWarningSignal", "mBigLamps", "mSmallLamps", "mLampWidthLight",
        "mBackLight", "mBrakeLight", "mCautionLight"
    };

    private static final java.util.HashMap<String, Integer> INDEX = new java.util.HashMap<>();
    private static final boolean[] CTOR_INIT = new boolean[FIELDS.length];

    static {
        for (int i = 0; i < FIELDS.length; i++) INDEX.put(FIELDS[i].substring(2), i);
        for (String n : CTOR_MINUS_ONE) CTOR_INIT[INDEX.get(n)] = true;
    }

    public static int fieldCount() { return FIELDS.length; }

    /** "TIPO:campo" da posição i (0-based) da sequência do Parcel. */
    public static String fieldSpec(int i) { return FIELDS[i]; }

    /** Nome do campo da posição i (0-based). */
    public static String fieldName(int i) { return FIELDS[i].substring(2); }

    /** Posição (0-based) de um campo na sequência do Parcel; -1 se não existir. Usado em testes. */
    public static int indexOf(String field) {
        Integer i = INDEX.get(field);
        return i == null ? -1 : i;
    }

    /**
     * O valor é o padrão do construtor do CarInfo para o campo i (-1 para os 53 inicializados; 0/0f/null para os demais)?
     * Padrão = "nunca preenchido" para os -1, mas AMBÍGUO com valor real zero para os não inicializados.
     */
    public static boolean isCtorDefault(int i, Object v) {
        if (v == null) return true;                                       // String nula = padrão
        if (v instanceof String) return false;
        double d = ((Number) v).doubleValue();
        return CTOR_INIT[i] ? d == -1d : d == 0d;
    }

    /** O campo i é inicializado com -1 pelo construtor (sentinela inequívoca)? */
    public static boolean hasMinusOneSentinel(int i) { return CTOR_INIT[i]; }

    /**
     * CanAllInOne v.26.10.30A_3.0[2400] (instalado pelo usuário na central em 2026-12-15, jadx sdk/data/CarInfo.writeToParcel):
     * MESMA sequência com UM campo a mais, {@code B:mEngineOil}, entre {@code mCurrentMachineOil} e {@code mMileageUnit}
     * (143 campos). O valor é lido e descartado; {@code raw} segue indexado por {@link #FIELDS}.
     */
    static final String ENGINE_OIL_BEFORE = "mMileageUnit";

    /**
     * CanAllInOne v.26.12.26A_3.0[1701] (instalado na central em 2026-12-26): a sequência da v26.10 seguida de
     * {@code F:mEngineOilTemp} e {@code B:mWiperMaintenancePosition} (145 campos). Os dois são lidos e descartados.
     */
    static final int V2612_TAIL_BYTES = 8;

    /** Lê um CarInfo no layout v26.01 (142 campos). */
    public static NwdCarInfo parse(NwdParcelReader r, long receivedAtMs) { return parse(r, receivedAtMs, false); }

    /**
     * Lê um CarInfo completo (já após a marca "não-nulo" do tipo composto).
     * @param withEngineOil layout v26.10 (143 campos, com {@code mEngineOil}) ou v26.12 (145); a sobra exata de bytes decide qual layout vale.
     */
    public static NwdCarInfo parse(NwdParcelReader r, long receivedAtMs, boolean withEngineOil) {
        NwdCarInfo c = new NwdCarInfo();
        c.receivedAtMs = receivedAtMs;
        Object[] raw = new Object[FIELDS.length];
        for (int i = 0; i < FIELDS.length; i++) {
            String name = FIELDS[i].substring(2);
            if (withEngineOil && name.equals(ENGINE_OIL_BEFORE)) r.readByte();   // mEngineOil (v26.10): descartado
            switch (FIELDS[i].charAt(0)) {
                case 'I': {
                    int v = r.readInt();
                    raw[i] = v;
                    switch (name) {
                        case "mInstantanSpeed": c.instantanSpeed = v; break;
                        case "mEngineSpeed": c.engineSpeed = v; break;
                        case "mDrivingMile": c.drivingMile = v; break;
                        case "mCanDriverMileage": c.canDriverMileage = v; break;
                        case "mEquallySpeed": c.equallySpeed = v; break;
                        default: break;
                    }
                    break;
                }
                case 'F': {
                    float v = r.readFloat();
                    raw[i] = v;
                    switch (name) {
                        case "mCoolantTemp": c.coolantTemp = v; break;
                        case "mBatteryVoltage": c.batteryVoltage = v; break;
                        case "mTRIPAMile": c.tripAMile = v; break;
                        case "mTRIPBMile": c.tripBMile = v; break;
                        case "mInstantanOil": c.instantanOil = v; break;
                        case "mAverageOil": c.averageOil = v; break;
                        case "mOilSurplus": c.oilSurplus = v; break;
                        case "mWaterTemp": c.waterTemp = v; break;
                        default: break;
                    }
                    break;
                }
                case 'B': {
                    byte v = r.readByte();
                    raw[i] = v;
                    switch (name) {
                        case "mHandbrake": c.handbrake = v; break;
                        case "mLeftTurnSignal": c.leftTurnSignal = v; break;
                        case "mRightTurnSignal": c.rightTurnSignal = v; break;
                        case "mAccStatus": c.accStatus = v; break;
                        case "mDoorOpen": c.doorOpen = v; break;
                        case "mGear": c.gear = v; break;
                        case "mTempUnit": c.tempUnit = v; break;
                        case "mSpeedUnit": c.speedUnit = v; break;
                        case "mSafetyBelt": c.safetyBelt = v; break;
                        case "mFrontRightSafetyBelt": c.frontRightSafetyBelt = v; break;
                        case "mBigLamps": c.bigLamps = v; break;
                        case "mOilConsumptionUnit": c.oilConsumptionUnit = v; break;
                        default: break;
                    }
                    break;
                }
                case 'S': {
                    String v = r.readString();
                    raw[i] = v;
                    if (name.equals("mstrOuttemp")) c.outTempText = v;
                    break;
                }
                default: throw new NwdParseException("tipo de campo desconhecido: " + FIELDS[i]);
            }
        }
        if (withEngineOil && r.remaining() == V2612_TAIL_BYTES) {
            r.readFloat();   // mEngineOilTemp
            r.readByte();    // mWiperMaintenancePosition
        }
        if (r.remaining() != 0) throw new NwdParseException("layout incompatível: sobraram " + r.remaining() + " bytes após " + (FIELDS.length + (withEngineOil ? 1 : 0)) + " campos");
        c.raw = raw;
        return c;
    }
}
