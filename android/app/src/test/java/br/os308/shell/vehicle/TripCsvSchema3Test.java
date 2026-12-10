package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

import org.junit.Test;

public class TripCsvSchema3Test {
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    private static final String[] NEW_COLS = {"motor_ligado_s", "inicio_base", "litros_precificados", "custo_precificado", "custo_parcial",
        "alteracoes_preco", "confianca_consumo", "cobertura_distancia_pct", "calibracao_versao", "calibracao_validada",
        "fonte_combustivel_detalhada", "eco_estado", "eco_referencia_l100", "custo_conhecido_parcial_brl", "origem_preco"};

    private static MyTrip base(int calc) {
        MyTrip t = new MyTrip();
        t.id = "t";
        t.startMs = 1796641200000L;
        t.endMs = t.startMs + 3_600_000L;
        t.closed = true;
        t.calcVersion = calc;
        t.quality = calc >= 2 ? MyTrip.QUALITY_V2 : MyTrip.QUALITY_LEGACY;
        t.distKm = 10;
        t.obdFuelKm = 10;
        t.obdFuelL = 1;
        t.pricePerL = 6.0;
        t.priceSrc = "usuario";
        t.movingMs = 3_600_000L;
        t.fuelKnownMs = 3_600_000L;
        t.fuelGapMs = 0;
        t.fuelGapKm = 0;
        return t;
    }

    private static MyTrip v4() {
        MyTrip t = base(MyTrip.CALC_VERSION);
        t.engineMs = 3_000_000L;
        t.startBasis = MyTrip.START_ENGINE;
        t.pricedL = 1;
        t.pricedBrl = 6;
        t.fuelParams = "ve=0.80;calib=2";
        return t;
    }

    private static List<String> row(MyTrip t, List<CalibrationLedger.Entry> ledger) {
        return TripReliabilityV2Test.parse(TripCsv.build(Arrays.asList(t), UTC, ledger).split("\r\n")[1]);
    }

    private static List<CalibrationLedger.Entry> ledger2() {
        List<CalibrationLedger.Entry> l = new ArrayList<>();
        l.add(new CalibrationLedger.Entry(2, 1L, 1.1, 3));
        return l;
    }

    @Test public void schema3AcrescentaSoNoFimEMantemSchema2Intacto() {
        assertEquals(3, TripCsv.SCHEMA);
        assertTrue(TripCsv.HEADER.startsWith(TripCsv.HEADER_V2 + ";"));
        List<String> h2 = TripReliabilityV2Test.parse(TripCsv.HEADER_V2), h = TripReliabilityV2Test.parse(TripCsv.HEADER);
        assertEquals(39, h2.size());
        assertEquals(39 + NEW_COLS.length, h.size());
        for (int i = 0; i < NEW_COLS.length; i++) assertEquals(NEW_COLS[i], h.get(39 + i));
        assertEquals("esquema_csv", h.get(38));
    }

    @Test public void overloadAntigoEquivaleAoNovoSemLivro() {
        List<MyTrip> l = Collections.singletonList(v4());
        assertEquals(TripCsv.build(l, UTC, null), TripCsv.build(l, UTC));
    }

    @Test public void csvVazioSoTemCabecalho() {
        assertEquals(TripCsv.HEADER + "\r\n", TripCsv.build(new ArrayList<MyTrip>(), UTC));
    }

    @Test public void viagensCalc0a3ExportamNovasColunasVazias() {
        List<String> h = TripReliabilityV2Test.parse(TripCsv.HEADER);
        for (int calc = 0; calc <= 3; calc++) {
            List<String> r = row(base(calc), ledger2());
            assertEquals(h.size(), r.size());
            for (String c : NEW_COLS) assertEquals("calc " + calc + " " + c, "", r.get(h.indexOf(c)));
            assertEquals("3", r.get(h.indexOf("esquema_csv")));
        }
    }

    @Test public void calc4CompletoComPrecoPreencheMetadados() {
        List<String> h = TripReliabilityV2Test.parse(TripCsv.HEADER), r = row(v4(), ledger2());
        assertEquals(h.size(), r.size());
        assertEquals("3000", r.get(h.indexOf("motor_ligado_s")));
        assertEquals("motor", r.get(h.indexOf("inicio_base")));
        assertEquals("1,000", r.get(h.indexOf("litros_precificados")));
        assertEquals("6,00", r.get(h.indexOf("custo_precificado")));
        assertEquals("nao", r.get(h.indexOf("custo_parcial")));
        assertEquals("0", r.get(h.indexOf("alteracoes_preco")));
        assertEquals("MEDIUM", r.get(h.indexOf("confianca_consumo")));
        assertEquals("100", r.get(h.indexOf("cobertura_distancia_pct")));
        assertEquals("2", r.get(h.indexOf("calibracao_versao")));
        assertEquals("sim", r.get(h.indexOf("calibracao_validada")));
        assertEquals("estimado_obd", r.get(h.indexOf("fonte_combustivel_detalhada")));
        assertEquals("", r.get(h.indexOf("eco_estado")));
        assertEquals("", r.get(h.indexOf("eco_referencia_l100")));
        assertEquals("6,00", r.get(h.indexOf("custo_conhecido_parcial_brl")));
        assertEquals("usuario", r.get(h.indexOf("origem_preco")));
    }

    @Test public void semLivroConfiancaEstimadaFicaVaziaENuncaAlta() {
        List<String> h = TripReliabilityV2Test.parse(TripCsv.HEADER), r = row(v4(), null);
        assertEquals("", r.get(h.indexOf("confianca_consumo")));
        assertEquals("", r.get(h.indexOf("calibracao_validada")));
        assertEquals("2", r.get(h.indexOf("calibracao_versao")));
        MyTrip nocal = v4();
        nocal.fuelParams = "ve=0.80";
        r = row(nocal, ledger2());
        assertEquals("LOW", r.get(h.indexOf("confianca_consumo")));
        assertEquals("nao", r.get(h.indexOf("calibracao_validada")));
        assertEquals("", r.get(h.indexOf("calibracao_versao")));
    }

    @Test public void custoParcialHonestoSemPrecoEComLitrosParcialmentePrecificados() {
        List<String> h = TripReliabilityV2Test.parse(TripCsv.HEADER);
        MyTrip semPreco = v4();
        semPreco.pricePerL = null;
        semPreco.priceSrc = "";
        semPreco.pricedL = 0;
        semPreco.pricedBrl = 0;
        List<String> r = row(semPreco, ledger2());
        assertEquals("", r.get(h.indexOf("custo")));
        assertEquals("", r.get(h.indexOf("custo_parcial")));
        assertEquals("", r.get(h.indexOf("custo_conhecido_parcial_brl")));
        assertEquals("", r.get(h.indexOf("origem_preco")));
        MyTrip meio = v4();
        meio.obdFuelL = 2;
        meio.obdFuelKm = 20;
        meio.distKm = 20;
        meio.pricedL = 1;   // metade dos litros sem preço
        meio.priceChanges = 1;
        r = row(meio, ledger2());
        assertEquals("", r.get(h.indexOf("custo")));
        assertEquals("sim", r.get(h.indexOf("custo_parcial")));
        assertEquals("1", r.get(h.indexOf("alteracoes_preco")));
        assertEquals("", r.get(h.indexOf("custo_conhecido_parcial_brl")));
    }

    @Test public void escapeEPtBrNasNovasColunas() {
        MyTrip t = v4();
        t.startBasis = "a;b\"c";
        t.fuelParams = "calib=2;calib=3;calib=2";
        List<String> h = TripReliabilityV2Test.parse(TripCsv.HEADER), r = row(t, ledger2());
        assertEquals(h.size(), r.size());
        assertEquals("a;b\"c", r.get(h.indexOf("inicio_base")));
        assertEquals("2+3", r.get(h.indexOf("calibracao_versao")));
        assertEquals("nao", r.get(h.indexOf("calibracao_validada")));   // versão 3 ausente do livro
    }
}
