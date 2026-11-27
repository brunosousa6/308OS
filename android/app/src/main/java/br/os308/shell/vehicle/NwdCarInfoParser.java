package br.os308.shell.vehicle;

/**
 * Decodificador do CarInfo (Parcelable) do serviço CAN da NWD, SOMENTE LEITURA, sobre {@link NwdParcelReader}.
 * Ordem EXATA dos campos = CarInfo.writeToParcel / CarInfo(Parcel) do jadx de com.nwd.can.setting
 * (v.26.01.27A_3.0[2600]; sdk/data/CarInfo.java:345-486 e 543-684; as duas ordens são idênticas, 142 campos).
 * Tipos: I=int, B=byte (um int de 4 bytes no Parcel), F=float, S=String. CONFIRMADO no código; não validado em hardware.
 * O payload deve ser consumido por completo: sobra ou falta de dados = layout incompatível (rejeita, nunca adivinha).
 * Só os campos usados pelo 308 OS são guardados; os demais são lidos e descartados para manter o alinhamento.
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

    public static int fieldCount() { return FIELDS.length; }

    /** "TIPO:campo" da posição i (0-based) da sequência do Parcel. */
    public static String fieldSpec(int i) { return FIELDS[i]; }

    /** Posição (0-based) de um campo na sequência do Parcel; -1 se não existir. Usado em testes. */
    public static int indexOf(String field) {
        for (int i = 0; i < FIELDS.length; i++) if (FIELDS[i].substring(2).equals(field)) return i;
        return -1;
    }

    /** Lê um CarInfo completo (já após a marca "não-nulo" do tipo composto). */
    public static NwdCarInfo parse(NwdParcelReader r, long receivedAtMs) {
        NwdCarInfo c = new NwdCarInfo();
        c.receivedAtMs = receivedAtMs;
        for (String f : FIELDS) {
            String name = f.substring(2);
            switch (f.charAt(0)) {
                case 'I': {
                    int v = r.readInt();
                    if (name.equals("mInstantanSpeed")) c.instantanSpeed = v;
                    else if (name.equals("mEngineSpeed")) c.engineSpeed = v;
                    break;
                }
                case 'F': {
                    float v = r.readFloat();
                    if (name.equals("mCoolantTemp")) c.coolantTemp = v;
                    else if (name.equals("mBatteryVoltage")) c.batteryVoltage = v;
                    break;
                }
                case 'B': {
                    byte v = r.readByte();
                    switch (name) {
                        case "mHandbrake": c.handbrake = v; break;
                        case "mLeftTurnSignal": c.leftTurnSignal = v; break;
                        case "mRightTurnSignal": c.rightTurnSignal = v; break;
                        case "mAccStatus": c.accStatus = v; break;
                        case "mDoorOpen": c.doorOpen = v; break;
                        case "mGear": c.gear = v; break;
                        case "mTempUnit": c.tempUnit = v; break;
                        case "mSpeedUnit": c.speedUnit = v; break;
                        default: break;
                    }
                    break;
                }
                case 'S': {
                    String v = r.readString();
                    if (name.equals("mstrOuttemp")) c.outTempText = v;
                    break;
                }
                default: throw new NwdParseException("tipo de campo desconhecido: " + f);
            }
        }
        if (r.remaining() != 0) throw new NwdParseException("layout incompatível: sobraram " + r.remaining() + " bytes após " + FIELDS.length + " campos");
        return c;
    }
}
