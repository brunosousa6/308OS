package br.os308.nwdsim;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import br.os308.nwdsim.sim.CarInfoWire;
import br.os308.nwdsim.sim.SimState;
import br.os308.shell.vehicle.NwdCanDecode;
import br.os308.shell.vehicle.NwdCarInfo;
import br.os308.shell.vehicle.NwdCarInfoParser;
import br.os308.shell.vehicle.NwdParseException;

/** Conformidade: o que o simulador serializa é aceito pelo parser REAL do Shell (compilado sem alteração). */
public class CarInfoConformanceTest {
    private static NwdCarInfo roundTrip(Object[] vals) {
        FakeParcel p = new FakeParcel();
        CarInfoWire.write(p, vals);
        return NwdCarInfoParser.parse(p.rewind(), 1000L);
    }

    @Test public void fieldTableEqualsShellParser() {
        assertEquals(NwdCarInfoParser.fieldCount(), CarInfoWire.FIELDS.length);
        for (int i = 0; i < CarInfoWire.FIELDS.length; i++) {
            assertEquals("campo " + i, NwdCarInfoParser.fieldSpec(i), CarInfoWire.FIELDS[i]);
        }
    }

    @Test public void minusOneSetEqualsShellConstructorDefaults() {
        int n = 0;
        for (int i = 0; i < NwdCarInfoParser.fieldCount(); i++) {
            boolean sim = false;
            for (String m : CarInfoWire.CTOR_MINUS_ONE) if (m.equals(NwdCarInfoParser.fieldName(i))) sim = true;
            assertEquals("campo " + NwdCarInfoParser.fieldName(i), NwdCarInfoParser.hasMinusOneSentinel(i), sim);
            if (sim) n++;
        }
        assertEquals(53, n);
    }

    @Test public void objectsAreConsumedByCompletePayload() {
        SimState s = new SimState();
        assertNotNull(roundTrip(CarInfoWire.objectA(s)));
        assertNotNull(roundTrip(CarInfoWire.objectB(s)));   // remaining()==0 é exigido pelo parser
    }

    @Test public void objectBCarriesTypedValues() {
        SimState s = new SimState();
        s.set("speed", 62);
        s.set("rpm", 2300);
        s.set("coolant", 88);
        s.set("battery", 13.5);
        s.set("handbrake", 1);
        s.set("turn_l", 1);
        NwdCarInfo c = roundTrip(CarInfoWire.objectB(s));
        assertEquals(62, c.instantanSpeed);
        assertEquals(2300, c.engineSpeed);
        assertEquals(88f, c.coolantTemp, 0f);
        assertEquals(13.5f, c.batteryVoltage, 0f);
        assertEquals(1, c.handbrake);
        assertEquals(1, c.leftTurnSignal);
        assertEquals(0, c.rightTurnSignal);
        assertEquals(1, c.accStatus);
        assertEquals(Float.valueOf(62), NwdCanDecode.speedKmh(c.instantanSpeed));
        assertEquals(Float.valueOf(88), NwdCanDecode.coolantC(c.coolantTemp));   // != 0 e != -40: o Shell não trata como indisponível
        assertEquals(Float.valueOf(13.5f), NwdCanDecode.batteryV(c.batteryVoltage));
    }

    /** O objeto A só traz a temperatura externa; o resto fica no valor do construtor (exercita a mescla por campo). */
    @Test public void objectAOnlyFillsOutsideTemperature() {
        SimState s = new SimState();
        s.set("outside", 31);
        NwdCarInfo c = roundTrip(CarInfoWire.objectA(s));
        assertEquals("31℃", c.outTempText);
        assertEquals(Float.valueOf(31), NwdCanDecode.outsideC(c.outTempText));
        for (int i = 0; i < NwdCarInfoParser.fieldCount(); i++) {
            if (NwdCarInfoParser.fieldName(i).equals("mstrOuttemp")) continue;
            assertTrue("campo " + NwdCarInfoParser.fieldName(i) + " deveria estar no padrão", NwdCarInfoParser.isCtorDefault(i, c.raw[i]));
        }
        assertEquals(-1, c.instantanSpeed);
    }

    @Test public void objectBLeavesOutsideTextNull() {
        NwdCarInfo c = roundTrip(CarInfoWire.objectB(new SimState()));
        assertEquals(null, c.outTempText);
    }

    @Test public void truncatedPayloadIsRejectedByShell() {
        FakeParcel p = new FakeParcel();
        CarInfoWire.writeTruncated(p, CarInfoWire.objectB(new SimState()), 20);
        try {
            NwdCarInfoParser.parse(p.rewind(), 0L);
            fail("deveria rejeitar");
        } catch (NwdParseException expected) {
            assertFalse(expected.getMessage().isEmpty());
        }
    }

    @Test public void extraBytesAreRejectedByShell() {
        FakeParcel p = new FakeParcel();
        CarInfoWire.write(p, CarInfoWire.objectB(new SimState()));
        p.writeInt(7);
        try {
            NwdCarInfoParser.parse(p.rewind(), 0L);
            fail("deveria rejeitar sobra");
        } catch (NwdParseException expected) {
            assertTrue(expected.getMessage().contains("sobraram"));
        }
    }
}
