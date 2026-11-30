package br.os308.nwdsim.sim;

/**
 * Serialização do CarInfo (Parcelable do CanService da NWD) para os dois objetos que a NWD alterna (ver NwdCarMerger do
 * Shell): A = objeto do "carcase" (só mstrOuttemp preenchido) e B = objeto do protocolo comum (demais campos).
 * Campo NÃO preenchido fica no valor do construtor (-1 nos 53 campos de {@link #CTOR_MINUS_ONE}; 0/0f/null nos demais) para
 * exercitar a mescla por campo do Shell. Valores SINTÉTICOS vindos de {@link SimState}.
 *
 * A tabela de campos é uma CÓPIA da ordem do Shell (NwdCarInfoParser.FIELDS, CONFIRMADA no jadx; 142 campos): os testes JVM
 * a comparam campo a campo com o parser real do Shell. Tipos: I=int, B=byte (um int de 4 bytes no Parcel), F=float, S=String.
 */
public final class CarInfoWire {
    private CarInfoWire() {}

    /** Destino de escrita equivalente a android.os.Parcel (writeByte grava UM int de 4 bytes). */
    public interface Out {
        void writeInt(int v);

        void writeByte(byte v);

        void writeFloat(float v);

        void writeString(String v);
    }

    public static final String[] FIELDS = {
        "I:mDrivingMile", "I:mDrivingMile1", "I:mDrivingMile2", "I:mDrivingMile3",
        "I:mCanDriverMileage", "I:mCanDriverMileage2", "I:mCanDriverMileage3", "F:mElecPow1",
        "F:mElecPow2", "F:mElecPow3", "I:mElecCanDriver1", "I:mElecCanDriver2",
        "I:mElecCanDriver3", "F:mTRIPAMile", "F:mTRIPBMile", "I:mInstantanSpeed",
        "I:mEquallySpeed", "I:mEquallySpeed2", "I:mEquallySpeed3", "B:mSpeedUnit",
        "I:mDriverTime1", "I:mDriverTime2", "I:mDriverTime3", "I:mEngineSpeed",
        "F:mCoolantTemp", "F:mInstantanOil", "F:mAverageOil", "F:mAverageOil2",
        "F:mAverageOil3", "B:mOilConsumptionUnit", "F:mOilSurplus", "B:mOilLowWarning",
        "F:mBatteryVoltage", "F:mElectric", "B:mBatteryVoltageStatus", "I:mBatteryCapacity",
        "B:mSafetyBelt", "B:mFrontRightSafetyBelt", "B:mHandbrake", "B:mCleaningLiquid",
        "I:mFrontLeftDoorLock", "I:mFrontRightDoorLock", "I:mBackLeftDoorLock", "I:mBackRightDoorLock",
        "I:mBackDoorLock", "B:mHighbeam", "B:mDippedheadlight", "B:mBeforeFogLamps",
        "B:mAfterFogLamps", "B:mRightTurnSignal", "B:mLeftTurnSignal", "B:mHazardWarningSignal",
        "B:mBigLamps", "B:mSmallLamps", "B:mLampWidthLight", "B:mBackLight",
        "B:mBrakeLight", "B:mCautionLight", "B:mComfurtableUnit", "I:mComfurtableValue",
        "B:mComfurtableMax", "B:mCurrentMachineOil", "B:mMileageUnit", "B:mMachineOilCheckSign",
        "I:mMachineOilCheckDay", "B:mMachineOilCheckDaySign", "I:mMachineOilCheckMile", "B:mMachineOilCheckMileSign",
        "B:mTireCheckSign", "I:mTireCheckDay", "B:mTireCheckDaySign", "I:mTireCheckMile",
        "B:mTireCheckMileSign", "B:mCarCheckSign", "B:mCarCheckMonth", "I:mCarCheckDay",
        "B:mCarCheckDaySign", "I:mCarCheckMile", "B:mCarCheckMileSign", "B:mTempUnit",
        "S:mstrOuttemp", "S:mstrWaterTemp", "I:mCarInPm", "I:mCarOutPm",
        "B:mRainWipwerLevel", "B:mAccStatus", "F:mWaterTemp", "F:mTyrePulseData",
        "F:mTyrePulseData_LeftFront", "F:mTyrePulseData_RightFront", "F:mTyrePulseData_LeftBack", "F:mTyrePulseData_RightBack",
        "B:mCarKeyStatus", "B:mRoadStatus", "B:mTireStatus", "B:mDoorOpen",
        "B:mCheckEngine", "B:mTransmission", "B:mAirBag", "B:mAirBag2",
        "B:mCoolantTempStatus", "B:mEpsStatus", "B:mEspStatus", "B:mParkingIndicator",
        "B:mGear", "B:mPowerLimitIndicator", "B:mReadyIndicator", "B:mChargingCableIndicator",
        "B:mChargingIndicator", "B:mABSIndicator", "B:mDriveMode", "B:mDrivingMode",
        "B:mInstrumentTheme", "F:mChargingVoltage", "F:mChargingCurrent", "I:mChargingPower",
        "I:mSingleMileage", "I:mEnergyRecoveryPower", "I:mRemainingChargingTimeH", "I:mRemainingChargingTimeM",
        "B:mBatteryFailure", "B:mBatteryCoolantTemp", "B:mABSFailure", "B:mBUV",
        "B:mGeneralFault", "B:mVCUFailure", "B:mDriveSystemCoolantTemp", "B:mOPCAlarm",
        "B:mPowerChargingIndicator", "B:mHandbrakeFailure", "B:mSystemFailure", "B:mCruiseControl1",
        "B:mCruiseControl2", "B:mMaintenanceLight", "B:mLED_BLight", "B:mWaveLight",
        "B:mSystemWarning", "B:mBrakeWarning", "F:mBatteryTemp", "S:mBatteryTempStr",
        "S:mRecoveryLevelStr", "B:mRecoveryLevel"
    };

    public static final String[] CTOR_MINUS_ONE = {
        "mDrivingMile", "mDrivingMile1", "mDrivingMile2", "mDrivingMile3",
        "mCanDriverMileage", "mCanDriverMileage2", "mCanDriverMileage3", "mElecPow1",
        "mElecPow2", "mElecPow3", "mElecCanDriver1", "mElecCanDriver2",
        "mElecCanDriver3", "mTRIPAMile", "mTRIPBMile", "mInstantanSpeed",
        "mEquallySpeed", "mEquallySpeed2", "mEquallySpeed3", "mDriverTime1",
        "mDriverTime2", "mDriverTime3", "mEngineSpeed", "mInstantanOil",
        "mAverageOil", "mAverageOil2", "mAverageOil3", "mOilSurplus",
        "mBatteryVoltage", "mElectric", "mBatteryVoltageStatus", "mBatteryCapacity",
        "mSafetyBelt", "mFrontRightSafetyBelt", "mHandbrake", "mCleaningLiquid",
        "mFrontLeftDoorLock", "mFrontRightDoorLock", "mBackLeftDoorLock", "mBackRightDoorLock",
        "mHighbeam", "mDippedheadlight", "mBeforeFogLamps", "mAfterFogLamps",
        "mRightTurnSignal", "mLeftTurnSignal", "mHazardWarningSignal", "mBigLamps",
        "mSmallLamps", "mLampWidthLight", "mBackLight", "mBrakeLight",
        "mCautionLight"
    };

    private static final java.util.HashMap<String, Integer> INDEX = new java.util.HashMap<>();
    private static final boolean[] MINUS = new boolean[FIELDS.length];

    static {
        for (int i = 0; i < FIELDS.length; i++) INDEX.put(FIELDS[i].substring(2), i);
        for (String n : CTOR_MINUS_ONE) MINUS[INDEX.get(n)] = true;
    }

    public static int indexOf(String name) {
        Integer i = INDEX.get(name);
        if (i == null) throw new IllegalArgumentException("campo desconhecido: " + name);
        return i;
    }

    /** Valores do construtor do CarInfo (nenhum campo preenchido). */
    public static Object[] defaults() {
        Object[] v = new Object[FIELDS.length];
        for (int i = 0; i < FIELDS.length; i++) {
            switch (FIELDS[i].charAt(0)) {
                case 'I': v[i] = Integer.valueOf(MINUS[i] ? -1 : 0); break;
                case 'B': v[i] = Byte.valueOf((byte) (MINUS[i] ? -1 : 0)); break;
                case 'F': v[i] = Float.valueOf(MINUS[i] ? -1f : 0f); break;
                default: v[i] = null;
            }
        }
        return v;
    }

    private static void put(Object[] v, String name, Object value) { v[indexOf(name)] = value; }

    private static Byte by(boolean b) { return Byte.valueOf((byte) (b ? 1 : 0)); }

    /** Objeto A (carcase): só a temperatura externa em texto "NN" + grau Celsius (U+2103). */
    public static Object[] objectA(SimState s) {
        Object[] v = defaults();
        put(v, "mstrOuttemp", Math.round(s.get("outside")) + "℃");
        return v;
    }

    /** Objeto B (protocolo comum): campos numéricos/flags que o Shell decodifica; os demais ficam no padrão. */
    public static Object[] objectB(SimState s) {
        Object[] v = defaults();
        put(v, "mInstantanSpeed", Integer.valueOf((int) Math.round(s.get("speed"))));
        put(v, "mEngineSpeed", Integer.valueOf((int) Math.round(s.get("rpm"))));
        put(v, "mCoolantTemp", Float.valueOf((float) s.get("coolant")));
        put(v, "mWaterTemp", Float.valueOf((float) s.get("water")));
        put(v, "mBatteryVoltage", Float.valueOf((float) s.get("battery")));
        put(v, "mHandbrake", by(s.bool("handbrake")));
        put(v, "mAccStatus", by(s.bool("acc")));
        put(v, "mLeftTurnSignal", by(s.bool("turn_l")));
        put(v, "mRightTurnSignal", by(s.bool("turn_r")));
        put(v, "mSafetyBelt", by(s.bool("belt_d")));
        put(v, "mFrontRightSafetyBelt", by(s.bool("belt_p")));
        put(v, "mInstantanOil", Float.valueOf((float) s.get("inst_oil")));
        put(v, "mAverageOil", Float.valueOf((float) s.get("avg_oil")));
        put(v, "mOilConsumptionUnit", Byte.valueOf((byte) 0));
        put(v, "mDrivingMile", Integer.valueOf((int) Math.round(s.get("odo"))));
        put(v, "mCanDriverMileage", Integer.valueOf((int) Math.round(s.get("range"))));
        put(v, "mTRIPAMile", Float.valueOf((float) s.get("trip_a")));
        put(v, "mTRIPBMile", Float.valueOf((float) s.get("trip_b")));
        put(v, "mEquallySpeed", Integer.valueOf((int) Math.round(s.get("avg_speed"))));
        put(v, "mSpeedUnit", Byte.valueOf((byte) 0));
        return v;
    }

    /** Escreve os 142 campos, na ordem do Parcel (sem a marca "não-nulo", que o chamador escreve antes). */
    public static void write(Out o, Object[] v) {
        if (v.length != FIELDS.length) throw new IllegalArgumentException("vetor de " + v.length + " campos");
        for (int i = 0; i < FIELDS.length; i++) {
            switch (FIELDS[i].charAt(0)) {
                case 'I': o.writeInt(((Number) v[i]).intValue()); break;
                case 'B': o.writeByte(((Number) v[i]).byteValue()); break;
                case 'F': o.writeFloat(((Number) v[i]).floatValue()); break;
                default: o.writeString((String) v[i]);
            }
        }
    }

    /** Escreve só os {@code count} primeiros campos: payload TRUNCADO, que o Shell deve REJEITAR (teste de layout). */
    public static void writeTruncated(Out o, Object[] v, int count) {
        for (int i = 0; i < count && i < FIELDS.length; i++) {
            switch (FIELDS[i].charAt(0)) {
                case 'I': o.writeInt(((Number) v[i]).intValue()); break;
                case 'B': o.writeByte(((Number) v[i]).byteValue()); break;
                case 'F': o.writeFloat(((Number) v[i]).floatValue()); break;
                default: o.writeString((String) v[i]);
            }
        }
    }
}
