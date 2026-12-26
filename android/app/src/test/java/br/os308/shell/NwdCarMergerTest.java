package br.os308.shell;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import br.os308.shell.NwdCarInfoParserTest.Seq;
import br.os308.shell.vehicle.NwdCanDecode;
import br.os308.shell.vehicle.NwdCanLink;
import br.os308.shell.vehicle.NwdCanProvider;
import br.os308.shell.vehicle.NwdCarInfo;
import br.os308.shell.vehicle.NwdCarInfoParser;
import br.os308.shell.vehicle.NwdCarMerger;
import br.os308.shell.vehicle.NwdParseException;
import br.os308.shell.vehicle.VehicleSnapshot;

/**
 * Computador de bordo do CarInfo da NWD: retenção de todos os campos do Parcel (jadx CarInfo.java:345-486/543-684),
 * falha segura (truncado, versão errada, tipo trocado), sentinelas por campo, mescla dos DOIS objetos CarInfo alternados
 * (AbsSender.java:501/:582), "desatualizado" por campo e log de mudanças (no máximo 1 linha/s). Parcels sintéticos montados
 * na ordem exata do Parcel; nenhum dado real da central.
 */
public class NwdCarMergerTest {

    // ---- montagem de Parcels sintéticos

    /** Payload completo na ordem do Parcel: padrão do construtor (-1 nos 53 inicializados, 0/null nos demais) + valores. */
    static Seq parcel(Map<String, Object> v) {
        Seq s = new Seq();
        for (int i = 0; i < NwdCarInfoParser.fieldCount(); i++) {
            String spec = NwdCarInfoParser.fieldSpec(i);
            char t = spec.charAt(0);
            String name = spec.substring(2);
            Object val = v.get(name);
            if (val == null) {
                boolean m1 = NwdCarInfoParser.hasMinusOneSentinel(i);
                val = t == 'I' ? (Object) Integer.valueOf(m1 ? -1 : 0)
                        : t == 'F' ? (Object) Float.valueOf(m1 ? -1f : 0f)
                        : t == 'B' ? (Object) Byte.valueOf((byte) (m1 ? -1 : 0)) : null;
            }
            s.add(t, val);
        }
        return s;
    }

    /** Layout CanAllInOne v26.10.30A: mesmo Parcel com B:mEngineOil antes de mMileageUnit (143 campos). */
    static Seq parcelV2610(Map<String, Object> v, byte engineOil) {
        Seq s = new Seq();
        for (int i = 0; i < NwdCarInfoParser.fieldCount(); i++) {
            String spec = NwdCarInfoParser.fieldSpec(i);
            char t = spec.charAt(0);
            String name = spec.substring(2);
            if (name.equals("mMileageUnit")) s.add('B', Byte.valueOf(engineOil));
            Object val = v.get(name);
            if (val == null) {
                boolean m1 = NwdCarInfoParser.hasMinusOneSentinel(i);
                val = t == 'I' ? (Object) Integer.valueOf(m1 ? -1 : 0)
                        : t == 'F' ? (Object) Float.valueOf(m1 ? -1f : 0f)
                        : t == 'B' ? (Object) Byte.valueOf((byte) (m1 ? -1 : 0)) : null;
            }
            s.add(t, val);
        }
        return s;
    }

    @Test public void layoutV2610ComEngineOilSoFechaNoParserNovo() {
        Map<String, Object> v = map("mTRIPAMile", 14.0f, "mDrivingMile", 127650, "mstrOuttemp", "24", "mMileageUnit", (byte) 1);
        NwdCarInfo c = NwdCarInfoParser.parse(parcelV2610(v, (byte) 7), 1L, true);
        assertEquals(14.0f, c.tripAMile, 0f);
        assertEquals(127650, c.drivingMile);
        assertEquals((byte) 1, c.raw[NwdCarInfoParser.indexOf("mMileageUnit")]);
        try { NwdCarInfoParser.parse(parcelV2610(v, (byte) 7), 1L, false); fail("v26.10 no layout antigo deveria falhar"); }
        catch (NwdParseException e) { /* esperado */ }
        try { NwdCarInfoParser.parse(parcel(v), 1L, true); fail("v26.01 no layout novo deveria falhar"); }
        catch (NwdParseException e) { /* esperado */ }
        assertEquals(14.0f, NwdCarInfoParser.parse(parcel(v), 1L, false).tripAMile, 0f);
    }

    /** CanAllInOne v26.12.26A: o Parcel da v26.10 seguido de F:mEngineOilTemp e B:mWiperMaintenancePosition (145 campos). */
    static Seq parcelV2612(Map<String, Object> v, byte engineOil) {
        Seq s = parcelV2610(v, engineOil);
        s.add('F', Float.valueOf(-1f));
        s.add('B', Byte.valueOf((byte) -1));
        return s;
    }

    @Test public void layoutV2612ComDoisCamposNoFimMantemOsMesmosValores() {
        Map<String, Object> v = map("mTRIPAMile", 14.0f, "mDrivingMile", 127650, "mstrOuttemp", "24", "mMileageUnit", (byte) 1);
        NwdCarInfo c = NwdCarInfoParser.parse(parcelV2612(v, (byte) 7), 1L, true);
        NwdCarInfo antes = NwdCarInfoParser.parse(parcelV2610(v, (byte) 7), 1L, true);
        assertEquals(14.0f, c.tripAMile, 0f);
        assertEquals(127650, c.drivingMile);
        assertEquals("24", c.outTempText);
        assertArrayEquals(antes.raw, c.raw);
    }

    @Test public void layoutV2612ComSobraDiferenteContinuaRecusado() {
        Seq umCampo = parcelV2610(map(), (byte) 7);
        umCampo.add('F', Float.valueOf(-1f));
        try { NwdCarInfoParser.parse(umCampo, 1L, true); fail("um campo a mais deveria falhar"); }
        catch (NwdParseException e) { /* esperado */ }
        Seq tresCampos = parcelV2612(map(), (byte) 7);
        tresCampos.add('B', Byte.valueOf((byte) 0));
        try { NwdCarInfoParser.parse(tresCampos, 1L, true); fail("três campos a mais deveriam falhar"); }
        catch (NwdParseException e) { /* esperado */ }
    }

    static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    /** Objeto do CARCASE (só mstrOuttemp preenchido; todo o resto no padrão do construtor, inclusive clt=0 acc=0). */
    static NwdCarInfo carcase(long at, String out) {
        return NwdCarInfoParser.parse(parcel(map("mstrOuttemp", out)), at);
    }

    /** Objeto do carcase COMO PUBLICADO: AbsSender já copiou velocidade (GPS = 0), rotação e odômetro dos mCom* (:518-529). */
    static NwdCarInfo carcasePublicado(long at, String out) {
        return NwdCarInfoParser.parse(parcel(map("mstrOuttemp", out, "mInstantanSpeed", 0, "mEngineSpeed", 800,
                "mDrivingMile", 123456)), at);
    }

    /** Objeto do protocolo COMUM Raise: sub-tipos 3,4,6,7,9,10,11 já recebidos. */
    static NwdCarInfo comum(long at, Map<String, Object> extra) {
        Map<String, Object> v = map(
                "mInstantanSpeed", 0, "mEquallySpeed", 0, "mSpeedUnit", (byte) 0,
                "mDrivingMile", 123456, "mCanDriverMileage", 512, "mTRIPAMile", 45.5f, "mTRIPBMile", 700f,
                "mSafetyBelt", (byte) 1, "mFrontRightSafetyBelt", (byte) 0, "mAccStatus", (byte) 1, "mBigLamps", (byte) 0,
                "mHandbrake", (byte) 0,
                "mInstantanOil", 6.0f, "mAverageOil", 7.0f, "mOilConsumptionUnit", (byte) 1,
                "mWaterTemp", -40f, "mstrOuttemp", "-40℃", "mCoolantTemp", -40f,
                "mEngineSpeed", 800, "mBatteryVoltage", 13f);
        v.putAll(extra);
        return NwdCarInfoParser.parse(parcel(v), at);
    }

    // ---- 1) retenção de todos os campos e falha segura

    @Test
    public void retemTodosOsCamposDoParcelNaOrdemEExpoeOsTipados() {
        NwdCarInfo c = comum(5000, map("mCoolantTemp", 91f, "mWaterTemp", 90f, "mstrOuttemp", "18℃"));
        assertNotNull(c.raw);
        assertEquals(142, c.raw.length);
        assertEquals(Integer.valueOf(123456), c.raw[NwdCarInfoParser.indexOf("mDrivingMile")]);
        assertEquals(Float.valueOf(45.5f), c.raw[NwdCarInfoParser.indexOf("mTRIPAMile")]);
        assertEquals(Byte.valueOf((byte) 1), c.raw[NwdCarInfoParser.indexOf("mOilConsumptionUnit")]);
        assertEquals("18℃", c.raw[NwdCarInfoParser.indexOf("mstrOuttemp")]);
        assertNull(c.raw[NwdCarInfoParser.indexOf("mstrWaterTemp")]);
        assertEquals(123456, c.drivingMile);
        assertEquals(512, c.canDriverMileage);
        assertEquals(0, c.equallySpeed);
        assertEquals(45.5f, c.tripAMile, 0f);
        assertEquals(700f, c.tripBMile, 0f);
        assertEquals(6f, c.instantanOil, 0f);
        assertEquals(7f, c.averageOil, 0f);
        assertEquals(90f, c.waterTemp, 0f);
        assertEquals(1, c.safetyBelt);
        assertEquals(0, c.frontRightSafetyBelt);
        assertEquals(1, c.oilConsumptionUnit);
        assertEquals(800, c.engineSpeed);
    }

    @Test
    public void ordemDosCamposDeComputadorDeBordoConfereComOJadx() {
        // posições 0-based = (linha do writeToParcel) - 345; conferidas por script sobre CarInfo.java (write == read, 142 campos)
        assertEquals(0, NwdCarInfoParser.indexOf("mDrivingMile"));
        assertEquals(4, NwdCarInfoParser.indexOf("mCanDriverMileage"));
        assertEquals("F:mTRIPAMile", NwdCarInfoParser.fieldSpec(13));        // float no Parcel (CarInfo.java:358)
        assertEquals("F:mTRIPBMile", NwdCarInfoParser.fieldSpec(14));
        assertEquals(16, NwdCarInfoParser.indexOf("mEquallySpeed"));
        assertEquals(25, NwdCarInfoParser.indexOf("mInstantanOil"));
        assertEquals(26, NwdCarInfoParser.indexOf("mAverageOil"));
        assertEquals(29, NwdCarInfoParser.indexOf("mOilConsumptionUnit"));
        assertEquals(30, NwdCarInfoParser.indexOf("mOilSurplus"));
        assertEquals(36, NwdCarInfoParser.indexOf("mSafetyBelt"));
        assertEquals(37, NwdCarInfoParser.indexOf("mFrontRightSafetyBelt"));
        assertEquals(52, NwdCarInfoParser.indexOf("mBigLamps"));
        assertEquals(86, NwdCarInfoParser.indexOf("mWaterTemp"));
        // 53 campos inicializados com -1 pelo construtor (CarInfo.java:180-232), todos existentes no Parcel
        int n = 0;
        for (int i = 0; i < NwdCarInfoParser.fieldCount(); i++) if (NwdCarInfoParser.hasMinusOneSentinel(i)) n++;
        assertEquals(53, n);
        assertFalse(NwdCarInfoParser.hasMinusOneSentinel(NwdCarInfoParser.indexOf("mCoolantTemp")));
        assertFalse(NwdCarInfoParser.hasMinusOneSentinel(NwdCarInfoParser.indexOf("mAccStatus")));
        assertFalse(NwdCarInfoParser.hasMinusOneSentinel(NwdCarInfoParser.indexOf("mBackDoorLock")));   // fora da lista do construtor
    }

    @Test
    public void parcelTruncadoVersaoErradaOuTipoTrocadoFalhamComSeguranca() {
        // truncado: faltam os últimos campos (versão mais curta)
        Seq s = parcel(map());
        s.q.removeLast();
        try { NwdCarInfoParser.parse(s, 1); fail("truncado deveria falhar"); } catch (NwdParseException e) { /* ok */ }
        Seq s2 = parcel(map());
        for (int i = 0; i < 40; i++) s2.q.removeLast();
        try { NwdCarInfoParser.parse(s2, 1); fail("muito truncado deveria falhar"); } catch (NwdParseException e) { /* ok */ }
        // versão mais nova: um campo a mais sobrando
        Seq s3 = parcel(map());
        s3.add('B', (byte) 0);
        try { NwdCarInfoParser.parse(s3, 1); fail("sobra deveria falhar"); } catch (NwdParseException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("layout incompatível"));
        }
        // versão com tipo trocado no meio (um int onde se espera float: mTRIPAMile, índice 13)
        Seq s4 = new Seq();
        for (int i = 0; i < NwdCarInfoParser.fieldCount(); i++) {
            char t = NwdCarInfoParser.fieldSpec(i).charAt(0);
            if (i == 13) t = 'I';
            s4.add(t, t == 'I' ? (Object) Integer.valueOf(0) : t == 'F' ? (Object) Float.valueOf(0f) : t == 'B' ? (Object) Byte.valueOf((byte) 0) : null);
        }
        try { NwdCarInfoParser.parse(s4, 1); fail("tipo trocado deveria falhar"); } catch (NwdParseException e) { /* ok */ }
        // vazio
        try { NwdCarInfoParser.parse(new Seq(), 1); fail("vazio deveria falhar"); } catch (NwdParseException e) { /* ok */ }
    }

    @Test
    public void parcelRejeitadoViraErroDeLayoutNoProviderESemValor() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        Seq bad = parcel(map());
        bad.q.removeLast();
        try {
            l.sink.onCarInfo(NwdCarInfoParser.parse(bad, 1000));
            fail();
        } catch (NwdParseException e) {
            l.sink.onLayoutError(e.getMessage(), 1000);     // como faz o NwdCanBinderLink
        }
        assertEquals(1, p.layoutErrors());
        assertNull(p.read(1500, 1500));                            // nenhum quadro aceito: "sem dados", nunca valor
        assertEquals(0, p.merger().frameCount(NwdCarMerger.ORG_COMMON));
    }

    // ---- 2) sentinelas

    @Test
    public void tudoNoPadraoDoConstrutorEAusente() {
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(NwdCarInfoParser.parse(parcel(map()), 1000));
        for (int i = 0; i < NwdCarMerger.COUNT; i++) {
            assertEquals(NwdCarMerger.def(i).id, NwdCarMerger.ST_ABSENT, m.observeAt(i, 1000).state);
        }
    }

    @Test
    public void sentinelasPorCampo() {
        NwdCarMerger m = new NwdCarMerger();
        // -40 no líquido/água = byte 0 do quadro (byte-40): sem dado; 0.0 = não inicializado; -40℃ externo idem
        m.onCarInfo(comum(1000, map()));
        assertEquals(NwdCarMerger.ST_ABSENT, m.observeAt(NwdCarMerger.COOLANT, 1000).state);
        assertEquals(NwdCarMerger.ST_ABSENT, m.observeAt(NwdCarMerger.WATER, 1000).state);
        assertEquals(NwdCarMerger.ST_ABSENT, m.observeAt(NwdCarMerger.OUTSIDE, 1000).state);
        assertNull(NwdCanDecode.coolantC(-40f));
        assertNull(NwdCanDecode.coolantC(0f));
        assertEquals(-39f, NwdCanDecode.coolantC(-39f), 0f);
        // odômetro 0 = inválido (AbsSender.java:526: <= 0 é substituído); trip 0 é válido (acabou de zerar)
        m.onCarInfo(comum(2000, map("mDrivingMile", 0, "mTRIPAMile", 0f)));
        assertEquals(123456f, (Float) m.freshAt(NwdCarMerger.ODO, 2000), 0f);          // 0 não derruba o valor anterior
        assertEquals(0f, (Float) m.freshAt(NwdCarMerger.TRIP_A, 2000), 0f);
        // consumo -1 = nunca recebido; 0 é valor (parado, consumo 0)
        NwdCarMerger m2 = new NwdCarMerger();
        m2.onCarInfo(comum(1000, map("mInstantanOil", -1f, "mAverageOil", 0f)));
        assertEquals(NwdCarMerger.ST_ABSENT, m2.observeAt(NwdCarMerger.INST_OIL, 1000).state);
        assertEquals(NwdCarMerger.ST_ABSENT, m2.observeAt(NwdCarMerger.OIL_UNIT, 1000).state);   // código só vale com o consumo
        assertEquals(0f, (Float) m2.freshAt(NwdCarMerger.AVG_OIL, 1000), 0f);
        // velocidade/rotação fora de faixa e -1; cintos só 0/1 (merger novo: a mescla manteria o valor válido anterior)
        NwdCarMerger m3 = new NwdCarMerger();
        m3.onCarInfo(comum(1100, map("mInstantanSpeed", 999, "mEngineSpeed", -1, "mSafetyBelt", (byte) 7)));
        assertEquals(NwdCarMerger.ST_ABSENT, m3.observeAt(NwdCarMerger.SPEED, 1100).state);
        assertEquals(NwdCarMerger.ST_ABSENT, m3.observeAt(NwdCarMerger.RPM, 1100).state);
        assertEquals(NwdCarMerger.ST_ABSENT, m3.observeAt(NwdCarMerger.BELT_D, 1100).state);
        assertEquals(Integer.valueOf(0), m3.freshIntAt(NwdCarMerger.BELT_P, 1100));
        // nível de combustível: nenhum analisador Peugeot o grava => -1 => ausente
        assertEquals(NwdCarMerger.ST_ABSENT, m3.observeAt(NwdCarMerger.FUEL, 1100).state);
        // um valor válido depois de ausente passa a valer; um inválido depois de válido NÃO o apaga (último valor válido)
        m3.onCarInfo(comum(1200, map("mEngineSpeed", 2500)));
        m3.onCarInfo(comum(1300, map("mEngineSpeed", -1)));
        assertEquals(2500f, m3.freshFloatAt(NwdCarMerger.RPM, 1300), 0f);
    }

    @Test
    public void accZeroSoValeComSubTipo6NoMesmoQuadro() {
        // sub 6 grava ACC e freio de mão juntos (RaiseCommonCanProtocalUtil.java:295-304): freio != -1 prova o quadro
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(carcase(1000, "18℃"));                                           // acc=0 padrão, freio=-1
        assertEquals(NwdCarMerger.ST_ABSENT, m.observeAt(NwdCarMerger.ACC, 1000).state);
        m.onCarInfo(comum(2000, map("mAccStatus", (byte) 0)));                       // sub 6 chegou: ACC=0 é real
        assertEquals(Boolean.FALSE, m.freshBoolAt(NwdCarMerger.ACC, 2000));
        m.onCarInfo(comum(3000, map("mAccStatus", (byte) 1)));
        assertEquals(Boolean.TRUE, m.freshBoolAt(NwdCarMerger.ACC, 3000));
    }

    // ---- 3) alternância dos dois objetos CarInfo

    @Test
    public void origemDosDoisObjetosEhRotuladaMasNaoDecideAMescla() {
        assertEquals(NwdCarMerger.ORG_CARCASE, NwdCarMerger.originOf(carcase(1, "18℃")));
        assertEquals(NwdCarMerger.ORG_COMMON, NwdCarMerger.originOf(comum(1, map())));
        // sem bruto (montado só com campos tipados): mesma classificação
        NwdCarInfo typedBlank = new NwdCarInfo();
        assertEquals(NwdCarMerger.ORG_CARCASE, NwdCarMerger.originOf(typedBlank));
        NwdCarInfo typed = new NwdCarInfo();
        typed.handbrake = 0;
        assertEquals(NwdCarMerger.ORG_COMMON, NwdCarMerger.originOf(typed));
        // o AbsSender copia mCom* e a velocidade do GPS no objeto do carcase (:518-529, :546-552): ele NÃO fica "tudo no padrão"
        NwdCarInfo pub = carcasePublicado(1, "18℃");
        assertEquals(NwdCarMerger.ORG_CARCASE, NwdCarMerger.originOf(pub));
        assertEquals(0, pub.instantanSpeed);
        assertEquals(800, pub.engineSpeed);
        assertEquals(123456, pub.drivingMile);
        NwdCarInfo typedPub = new NwdCarInfo();
        typedPub.instantanSpeed = 0;
        typedPub.engineSpeed = 800;
        typedPub.drivingMile = 123456;
        assertEquals(NwdCarMerger.ORG_CARCASE, NwdCarMerger.originOf(typedPub));
    }

    @Test
    public void alternanciaDosDoisObjetosMantemUltimoValorValidoPorCampo() {
        NwdCarMerger m = new NwdCarMerger();
        // STATUS.md:181: um objeto com clt=-40 acc=1, outro com clt=0 acc=0, alternando a cada quadro
        long t = 1000;
        for (int k = 0; k < 6; k++) {
            m.onCarInfo(comum(t, map("mEngineSpeed", 800 + 10 * k)));
            t += 100;
            m.onCarInfo(carcase(t, "18℃"));
            t += 100;
        }
        long now = t;
        assertEquals(Boolean.TRUE, m.freshBoolAt(NwdCarMerger.ACC, now));              // o objeto do carcase (acc=0 padrão) não derruba
        assertEquals(850f, m.freshFloatAt(NwdCarMerger.RPM, now), 0f);                 // rpm do objeto comum persiste entre os quadros A
        assertEquals(18f, m.freshFloatAt(NwdCarMerger.OUTSIDE, now), 0.001f);          // externa só vem do objeto A; o -40 do B não a derruba
        assertNull(m.freshFloatAt(NwdCarMerger.COOLANT, now));                         // -40/0 nunca viram valor
        assertEquals(Boolean.FALSE, m.freshBoolAt(NwdCarMerger.HANDBRAKE, now));       // freio -1 do objeto A não apaga o 0 do B
        assertEquals(6, m.frameCount(NwdCarMerger.ORG_CARCASE));
        assertEquals(6, m.frameCount(NwdCarMerger.ORG_COMMON));
        NwdCarMerger.Obs o = m.observeAt(NwdCarMerger.RPM, now);
        assertEquals(NwdCarMerger.ORG_COMMON, o.origin);
        assertEquals(NwdCarMerger.ORG_CARCASE, m.observeAt(NwdCarMerger.OUTSIDE, now).origin);
        // o valor real do líquido chega no objeto B e vence o -40 anterior; depois o objeto A não o apaga
        m.onCarInfo(comum(t, map("mCoolantTemp", 91f)));
        m.onCarInfo(carcase(t + 100, "18℃"));
        assertEquals(91f, m.freshFloatAt(NwdCarMerger.COOLANT, t + 100), 0f);
    }

    @Test
    public void providerUsaAMescla_motorNaoAlternaEntreValorEIndisponivel() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        long t = 1000;
        l.sink.onCarInfo(comum(t, map("mCoolantTemp", 90f, "mEngineSpeed", 2000, "mInstantanSpeed", 49)));
        l.sink.onCarInfo(comum(t, map("mCoolantTemp", 90f, "mEngineSpeed", 2000, "mInstantanSpeed", 50, "mEquallySpeed", 1)));   // grupo mudou: confirma (P2-01)
        for (int k = 0; k < 4; k++) {
            t += 200;
            l.sink.onCarInfo(carcase(t, "18℃"));
            VehicleSnapshot s = p.read(t, t);
            assertEquals(90f, s.coolantTempC, 0f);       // o último quadro (carcase) está no padrão, mas o líquido segue válido
            assertEquals(2000f, s.rpm, 0f);
            assertEquals(50f, s.speedKmh, 0f);
            assertEquals(18f, s.outsideTempC, 0.001f);
            t += 200;
            l.sink.onCarInfo(comum(t, map("mCoolantTemp", 90f, "mEngineSpeed", 2000, "mInstantanSpeed", 50)));
            assertEquals(90f, p.read(t, t).coolantTempC, 0f);
        }
    }

    // ---- 4) computador de bordo no snapshot e desatualizado por campo

    @Test
    public void snapshotExpoeCamposDeBordoBrutosSemConverterParaUnidades() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onCarInfo(comum(1000, map("mCoolantTemp", 91f, "mWaterTemp", 89f, "mEquallySpeed", 46, "mSpeedUnit", (byte) 2)));
        VehicleSnapshot s = p.read(1500, 1500);
        assertFalse(s.simulated);
        assertEquals("nwd_can", s.source);
        assertEquals(6f, s.board.instantOilRaw, 0f);
        assertEquals(7f, s.board.avgOilRaw, 0f);
        assertEquals(Integer.valueOf(1), s.board.oilUnitCode);
        assertEquals(123456f, s.board.odometerRaw, 0f);
        assertEquals(512f, s.board.rangeRaw, 0f);
        assertEquals(45.5f, s.board.tripARaw, 0f);
        assertEquals(700f, s.board.tripBRaw, 0f);
        assertEquals(46f, s.board.avgSpeedRaw, 0f);
        assertEquals(Integer.valueOf(2), s.board.speedUnitCode);
        assertEquals(89f, s.board.waterTempC, 0f);
        assertEquals(Integer.valueOf(1), s.board.beltDriverRaw);
        assertEquals(Integer.valueOf(0), s.board.beltPassengerRaw);
        assertNull(s.board.fuelRaw);
        assertTrue(s.board.stale.isEmpty());
        // nada com unidade física é preenchido sem evidência de unidade (não vira km/L nem km)
        assertNull(s.instantConsumptionL100);
        assertNull(s.avgConsumptionL100);
        assertNull(s.rangeKm);
        assertNull(s.tripKm);
        // exceção com evidência: mDrivingMile = km CONFIRMADO em campo (2026-11-30: 127192 no CarInfo = 127192 km no painel)
        assertEquals(123456f, s.odometerKm, 0f);
        assertFalse(s.unavailable.contains("odometer_km"));
        assertNull(s.fuelLevelPct);
        assertTrue(s.unavailable.contains("fuel_level_pct"));
        // os ids de bordo NÃO poluem os conjuntos globais de honestidade
        for (String id : s.unavailable) assertFalse(id, id.startsWith("board."));
    }

    @Test
    public void odometroZeroOuAusenteNaoViraKm() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onCarInfo(carcase(1000, "18℃"));                     // objeto A sem odômetro válido
        VehicleSnapshot s = p.read(1500, 1500);
        assertNull(s.odometerKm);
        assertTrue(s.unavailable.contains("odometer_km") || s.stale.contains("odometer_km"));
    }

    @Test
    public void campoDesatualizadoVaiParaStaleENuncaRepublicaOValor() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onCarInfo(comum(1000, map("mCoolantTemp", 91f)));          // o objeto comum traz tudo em t=1000
        // depois só chegam quadros do objeto A (externa) por mais de STALE_MS
        long t = 1000;
        while (t < 1000 + NwdCanProvider.STALE_MS + 5000) {
            t += 1000;
            l.sink.onCarInfo(carcase(t, "18℃"));
        }
        VehicleSnapshot s = p.read(t, t);
        assertNull(s.rpm);                                                  // rpm só no objeto comum: já antigo
        assertNull(s.coolantTempC);
        assertTrue(s.stale.contains("rpm"));
        assertTrue(s.stale.contains("coolant_temp_c"));
        assertEquals(18f, s.outsideTempC, 0.001f);                          // externa ainda atual (objeto A)
        assertFalse(s.stale.contains("outside_temp_c"));
        assertNull(s.board.instantOilRaw);
        assertTrue(s.board.stale.contains("instant_oil"));
        assertTrue(s.board.stale.contains("odometer"));
        // a observação guarda valor e idade para a tela ("dado de X s atrás")
        NwdCarMerger.Obs o = p.merger().observeAt(NwdCarMerger.RPM, t);
        assertEquals(NwdCarMerger.ST_STALE, o.state);
        assertEquals(800f, (Float) o.value, 0f);
        assertEquals(t - 1000, o.ageMs);
        assertEquals("33 s", NwdCarMerger.ageText(33_000));
        assertEquals("2 min 5 s", NwdCarMerger.ageText(125_000));
        // valor repetido renova o instante (não envelhece enquanto o carro o confirma)
        l.sink.onCarInfo(comum(t + 10, map()));
        assertEquals(NwdCarMerger.ST_FRESH, p.merger().observeAt(NwdCarMerger.RPM, t + 10).state);
    }

    @Test
    public void ciclosDeVidaLimpamAMescla() {
        FakeLink l = new FakeLink();
        NwdCanProvider p = new NwdCanProvider(l);
        p.activate();
        l.sink.onCarInfo(comum(1000, map()));
        assertTrue(p.merger().has(NwdCarMerger.RPM));
        l.sink.onLinkLost();
        assertFalse(p.merger().has(NwdCarMerger.RPM));
        l.sink.onCarInfo(comum(2000, map()));
        p.deactivate();
        assertFalse(p.merger().has(NwdCarMerger.RPM));
        p.activate();
        l.sink.onCarInfo(comum(3000, map()));
        l.st = NwdCanLink.State.DISCONNECTED;
        p.read(3100, 3100);
        assertFalse(p.merger().has(NwdCarMerger.RPM));
    }

    // ---- 5) dump bruto

    @Test
    public void dumpTemTodosOsCamposComOrigemEIdade() {
        NwdCarMerger m = new NwdCarMerger();
        m.onCarInfo(comum(1000, map("mCoolantTemp", 91f)));
        m.onCarInfo(carcase(4000, "18℃"));
        String d = m.dumpAt(9000, true);
        assertTrue(d, d.contains("Origem A (objeto do carcase, provável): 1 quadro(s), último há 5 s"));
        assertTrue(d, d.contains("Origem B (protocolo comum, provável): 1 quadro(s), último há 8 s"));
        for (int i = 0; i < NwdCarInfoParser.fieldCount(); i++) {
            assertTrue(NwdCarInfoParser.fieldName(i), d.contains("[" + i + "] " + NwdCarInfoParser.fieldName(i) + "="));
        }
        assertTrue(d, d.contains("mstrOuttemp=\"18℃\""));
        assertTrue(d, d.contains("mCoolantTemp=91.0"));
        assertTrue(d, d.contains("mCoolantTemp=0.0 (padrão)"));       // objeto A: padrão exibido quando pedido
        // sem os padrões: só o que difere do construtor + a contagem dos omitidos (-40 e 0 ficam visíveis, sem filtro)
        String s = m.dumpAt(9000, false);
        assertTrue(s, s.contains("mEngineSpeed=800"));
        assertTrue(s, s.contains("mWaterTemp=-40.0"));
        assertTrue(s, s.contains("campos no padrão omitidos"));
        assertFalse(s, s.contains("(padrão)\n"));
        assertEquals("Origem A (objeto do carcase, provável): nenhum quadro\nOrigem B (protocolo comum, provável): nenhum quadro",
                new NwdCarMerger().dumpAt(1, false));
    }

    // ---- 6) log de mudanças: no máximo 1 linha por segundo

    @Test
    public void logDeMudancasEmiteNoMaximoUmaLinhaPorSegundoENaoPerdeAUltima() {
        NwdCarMerger m = new NwdCarMerger();
        final List<String> out = new ArrayList<>();
        m.onCarInfo(comum(0, map()));                                      // sem sink: nada é acumulado
        m.setLogSink(new NwdCarMerger.LogSink() { @Override public void line(String text) { out.add(text); } });
        m.onCarInfo(comum(10_000, map("mEngineSpeed", 900)));              // 800>900: 1ª mudança, emite já
        assertEquals(1, out.size());
        assertTrue(out.get(0), out.get(0).contains("[B] mEngineSpeed=800>900"));
        long t = 10_000;
        for (int k = 1; k <= 8; k++) {                                     // 8 mudanças em 800 ms
            t += 100;
            m.onCarInfo(comum(t, map("mEngineSpeed", 900 + k * 100)));
        }
        assertEquals(1, out.size());                                       // nenhuma linha extra dentro de 1 s
        m.flushLog(10_900);
        assertEquals(1, out.size());
        m.flushLog(11_000);                                                // leitura de 1 Hz libera as mudanças pendentes
        assertEquals(2, out.size());
        String last = out.get(1);
        assertTrue(last, last.contains("mEngineSpeed=1600>1700"));
        assertTrue(last, last.length() <= 500);
        m.flushLog(11_500);
        assertEquals(2, out.size());                                       // nada pendente: nenhuma linha
        m.onCarInfo(comum(13_000, map("mEngineSpeed", 1700)));            // igual ao anterior: sem mudança
        m.flushLog(20_000);
        assertEquals(2, out.size());
        // desligar o sink descarta o pendente
        m.setLogSink(null);
        m.onCarInfo(comum(30_000, map("mEngineSpeed", 2000)));
        m.flushLog(40_000);
        assertEquals(2, out.size());
    }

    @Test
    public void alternanciaCarcasePublicadoXComumNaoGeraFlipFlopNoLogNemNoDump() {
        NwdCarMerger m = new NwdCarMerger();
        final List<String> out = new ArrayList<>();
        m.setLogSink(new NwdCarMerger.LogSink() { @Override public void line(String text) { out.add(text); } });
        long t = 5000;
        for (int k = 0; k < 10; k++) {
            m.onCarInfo(comum(t, map()));
            t += 50;
            m.onCarInfo(carcasePublicado(t, "18℃"));
            t += 50;
        }
        m.flushLog(t + 2000);
        assertEquals(out.toString(), 2, out.size());                       // só as duas linhas "ini" (uma por origem)
        for (String ln : out) assertFalse(ln, ln.contains(">"));           // nenhuma mudança A<->B
        assertEquals(10, m.frameCount(NwdCarMerger.ORG_CARCASE));
        assertEquals(10, m.frameCount(NwdCarMerger.ORG_COMMON));
        String d = m.dumpAt(t, false);
        assertTrue(d, d.contains("Origem A (objeto do carcase, provável): 10 quadro(s)"));
        assertTrue(d, d.contains("mstrOuttemp=\"18℃\""));
    }

    @Test
    public void logDoPrimeiroQuadroListaSoOQueDifereDoPadrao() {
        NwdCarMerger m = new NwdCarMerger();
        final List<String> out = new ArrayList<>();
        m.setLogSink(new NwdCarMerger.LogSink() { @Override public void line(String text) { out.add(text); } });
        m.onCarInfo(comum(5000, map()));
        assertEquals(1, out.size());
        assertTrue(out.get(0), out.get(0).contains("[B] ini"));
        assertTrue(out.get(0), out.get(0).contains("mDrivingMile=123456"));
        assertFalse(out.get(0), out.get(0).contains("mElecPow1"));         // padrão não aparece
    }

    // ---- util

    static final class FakeLink implements NwdCanLink {
        State st = State.IDLE;
        Sink sink;

        @Override public boolean servicePresent() { return true; }
        @Override public State state() { return st; }
        @Override public String stateDetail() { return "detalhe"; }
        @Override public void start(Sink s) { sink = s; st = State.CONNECTED; }
        @Override public void stop() { st = State.IDLE; sink = null; }
    }

    @Test
    public void ordenacaoUsaOMonotonicoENaoOCarimboDeParede() {
        NwdCarMerger m = new NwdCarMerger();
        NwdCarInfo a = new NwdCarInfo();
        a.receivedAtMs = 1000;
        a.receivedWallMs = 2_000_000_000_000L;
        a.instantanSpeed = 50;
        NwdCarInfo b = new NwdCarInfo();
        b.receivedAtMs = 2000;                                 // depois no monotônico...
        b.receivedWallMs = 1_000_000_000_000L;                 // ...mas a parede recuou
        b.instantanSpeed = 60;
        m.onCarInfo(a);
        m.onCarInfo(b);
        assertEquals(60f, m.freshFloatAt(NwdCarMerger.SPEED, 2100), 0.01f);
        assertEquals(NwdCarMerger.ST_FRESH, m.observeAt(NwdCarMerger.SPEED, 2100).state);
        assertEquals(NwdCarMerger.ST_STALE, m.observeAt(NwdCarMerger.SPEED, 2000 + NwdCarMerger.STALE_MS + 1).state);
    }
}
