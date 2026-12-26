package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

import br.os308.shell.vehicle.NwdCarInfo;
import br.os308.shell.vehicle.NwdCarInfoParser;
import br.os308.shell.vehicle.NwdParcelReader;
import br.os308.shell.vehicle.NwdParseException;

/**
 * CarInfo da NWD: ordem dos campos do Parcel (jadx CarInfo.java:345-486/543-684, com.nwd.can.setting v.26.01.27A_3.0[2600]),
 * decodificada na JVM sobre um leitor sintético que verifica o TIPO de cada leitura (como o Parcel exige).
 */
public class NwdCarInfoParserTest {

    /** Leitor sintético: fila de tokens tipados; ler com o tipo errado ou sem dados lança NwdParseException. */
    static final class Seq implements NwdParcelReader {
        final Deque<Object[]> q = new ArrayDeque<>();

        Seq add(char t, Object v) { q.add(new Object[]{t, v}); return this; }

        private Object next(char t) {
            Object[] e = q.poll();
            if (e == null) throw new NwdParseException("dados insuficientes");
            if ((Character) e[0] != t) throw new NwdParseException("tipo esperado " + t + " mas havia " + e[0]);
            return e[1];
        }

        @Override public int readInt() { return (Integer) next('I'); }
        @Override public byte readByte() { return (Byte) next('B'); }
        @Override public float readFloat() { return (Float) next('F'); }
        @Override public String readString() { return (String) next('S'); }
        /** Em BYTES, como Parcel.dataAvail(): 4 por número; texto = tamanho + UTF-16 com terminador, alinhado a 4. */
        @Override public int remaining() {
            int n = 0;
            for (Object[] e : q) {
                n += 4;
                if ((Character) e[0] == 'S' && e[1] != null) n += (((String) e[1]).length() * 2 + 2 + 3) & ~3;
            }
            return n;
        }
    }

    /** Monta o payload completo na ordem de NwdCarInfoParser, com valores nomeados e padrões do construtor do CarInfo. */
    static Seq payload(Map<String, Object> v) {
        Seq s = new Seq();
        for (int i = 0; i < NwdCarInfoParser.fieldCount(); i++) {
            String spec = NwdCarInfoParser.fieldSpec(i);
            char t = spec.charAt(0);
            String name = spec.substring(2);
            Object val = v.get(name);
            if (val == null) val = t == 'I' ? (Object) Integer.valueOf(-1) : t == 'F' ? (Object) Float.valueOf(-1f) : t == 'B' ? (Object) Byte.valueOf((byte) -1) : null;
            s.add(t, val);
        }
        return s;
    }

    @Test
    public void ordemDoParcelConfereComOJadx() {
        assertEquals(142, NwdCarInfoParser.fieldCount());
        // início da sequência (CarInfo.java:345-352): 7 int e 1 float
        String[] head = {"I:mDrivingMile", "I:mDrivingMile1", "I:mDrivingMile2", "I:mDrivingMile3", "I:mCanDriverMileage",
                "I:mCanDriverMileage2", "I:mCanDriverMileage3", "F:mElecPow1"};
        for (int i = 0; i < head.length; i++) assertEquals(head[i], NwdCarInfoParser.fieldSpec(i));
        // posições 0-based dos campos usados (script sobre CarInfo.java: write == read, 142 campos)
        assertEquals(15, NwdCarInfoParser.indexOf("mInstantanSpeed"));
        assertEquals(19, NwdCarInfoParser.indexOf("mSpeedUnit"));
        assertEquals(23, NwdCarInfoParser.indexOf("mEngineSpeed"));
        assertEquals(24, NwdCarInfoParser.indexOf("mCoolantTemp"));
        assertEquals(32, NwdCarInfoParser.indexOf("mBatteryVoltage"));
        assertEquals(38, NwdCarInfoParser.indexOf("mHandbrake"));
        assertEquals(49, NwdCarInfoParser.indexOf("mRightTurnSignal"));   // direita ANTES da esquerda
        assertEquals(50, NwdCarInfoParser.indexOf("mLeftTurnSignal"));
        assertEquals(79, NwdCarInfoParser.indexOf("mTempUnit"));
        assertEquals(80, NwdCarInfoParser.indexOf("mstrOuttemp"));
        assertEquals(85, NwdCarInfoParser.indexOf("mAccStatus"));
        assertEquals(95, NwdCarInfoParser.indexOf("mDoorOpen"));
        assertEquals(104, NwdCarInfoParser.indexOf("mGear"));
        assertEquals("S:mRecoveryLevelStr", NwdCarInfoParser.fieldSpec(140));
        assertEquals("B:mRecoveryLevel", NwdCarInfoParser.fieldSpec(141));
        // contagem por tipo: 38 int, 22 float, 78 byte, 4 string
        int[] n = new int[4];
        for (int i = 0; i < 142; i++) n["IFBS".indexOf(NwdCarInfoParser.fieldSpec(i).charAt(0))]++;
        assertEquals(38, n[0]);
        assertEquals(22, n[1]);
        assertEquals(78, n[2]);
        assertEquals(4, n[3]);
        assertEquals(-1, NwdCarInfoParser.indexOf("campoInexistente"));
    }

    @Test
    public void decodificaOsCamposUsados() {
        Map<String, Object> v = new HashMap<>();
        v.put("mInstantanSpeed", 64);
        v.put("mEngineSpeed", 1850);
        v.put("mCoolantTemp", 91.5f);
        v.put("mBatteryVoltage", 13.8f);
        v.put("mHandbrake", (byte) 0);
        v.put("mLeftTurnSignal", (byte) 1);
        v.put("mRightTurnSignal", (byte) 0);
        v.put("mAccStatus", (byte) 1);
        v.put("mDoorOpen", (byte) 0);
        v.put("mGear", (byte) 3);
        v.put("mTempUnit", (byte) 0);
        v.put("mSpeedUnit", (byte) 0);
        v.put("mstrOuttemp", "23℃");
        v.put("mstrWaterTemp", "90℃");
        NwdCarInfo c = NwdCarInfoParser.parse(payload(v), 1234L);
        assertEquals(1234L, c.receivedAtMs);
        assertEquals(64, c.instantanSpeed);
        assertEquals(1850, c.engineSpeed);
        assertEquals(91.5f, c.coolantTemp, 0f);
        assertEquals(13.8f, c.batteryVoltage, 0f);
        assertEquals(0, c.handbrake);
        assertEquals(1, c.leftTurnSignal);
        assertEquals(0, c.rightTurnSignal);
        assertEquals(1, c.accStatus);
        assertEquals(3, c.gear);
        assertEquals("23℃", c.outTempText);
    }

    @Test
    public void stringNulaEPadroesDoConstrutorSaoPreservados() {
        NwdCarInfo c = NwdCarInfoParser.parse(payload(new HashMap<String, Object>()), 1L);
        assertEquals(-1, c.instantanSpeed);
        assertEquals(-1, c.engineSpeed);
        assertEquals(-1, c.handbrake);
        assertNull(c.outTempText);
    }

    @Test
    public void camposAdjacentesNaoSaoTrocados() {
        // valores distintos em campos vizinhos de tipo igual detectam deslocamento de 1 posição
        Map<String, Object> v = new HashMap<>();
        v.put("mEngineSpeed", 2000);
        v.put("mEquallySpeed3", 77);        // vizinho anterior (int)
        v.put("mAverageOil", 5.5f);
        NwdCarInfo c = NwdCarInfoParser.parse(payload(v), 1L);
        assertEquals(2000, c.engineSpeed);
        assertEquals(-1, c.instantanSpeed);
    }

    @Test
    public void payloadCurtoELayoutIncompativel() {
        Seq s = payload(new HashMap<String, Object>());
        s.q.pollLast();                                   // falta o último campo
        try {
            NwdCarInfoParser.parse(s, 1L);
            fail("deveria rejeitar payload curto");
        } catch (NwdParseException e) { /* esperado */ }
    }

    @Test
    public void sobraDeDadosRejeitaOPayloadInteiro() {
        Seq s = payload(new HashMap<String, Object>());
        s.add('I', 7);                                    // campo a mais (versão diferente do APK da NWD)
        try {
            NwdCarInfoParser.parse(s, 1L);
            fail("deveria rejeitar layout com sobra");
        } catch (NwdParseException e) {
            assertEquals(true, e.getMessage().contains("layout incompatível"));
        }
    }

    @Test
    public void tipoErradoNaPosicaoRejeita() {
        Seq s = payload(new HashMap<String, Object>());
        Seq bad = new Seq();
        int i = 0;
        for (Object[] e : s.q) {                          // troca o tipo da posição 3 (int -> float)
            bad.add(i == 3 ? 'F' : (Character) e[0], i == 3 ? (Object) Float.valueOf(1f) : e[1]);
            i++;
        }
        try {
            NwdCarInfoParser.parse(bad, 1L);
            fail("deveria rejeitar");
        } catch (NwdParseException e) { /* esperado */ }
    }
}
