package br.os308.shell.vehicle;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import br.os308.shell.vehicle.TripCalibrationMath.Rejection;
import br.os308.shell.vehicle.TripCalibrationMath.Result;
import br.os308.shell.vehicle.TripCalibrationMath.Sample;
import br.os308.shell.vehicle.TripCalibrationMath.Source;
import br.os308.shell.vehicle.TripCalibrationMath.Status;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TripCalibrationMathTest {
    // SINTETICO: todas as distâncias, os consumos e os litros abaixo são inventados.
    private static final double EPS = 1e-12;

    @Test
    public void calculaLitrosOemEUsaBaseSemCalibracao() {
        Sample sample = TripCalibrationMath.evaluate(5, 87, 0.4, 5, 0.8, Source.REAL);

        assertTrue(sample.accepted());
        assertEquals(5, sample.km);
        assertEquals(0.435, sample.oemLiters, EPS);
        assertEquals(1.0875, sample.factor, EPS);
    }

    @Test
    public void rejeitaDistanciaCurtaConsumoBaseOuCoberturaInvalidos() {
        assertRejection(Rejection.KM_INSUFICIENTE, 4, 87, 1, 4, 1, Source.REAL);
        assertRejection(Rejection.L100_INVALIDO, 10, 0, 1, 10, 1, Source.REAL);
        assertRejection(Rejection.L100_INVALIDO, 10, -1, 1, 10, 1, Source.REAL);
        assertRejection(Rejection.L100_INVALIDO, 10, 0xFFFF, 1, 10, 1, Source.REAL);
        assertRejection(Rejection.L_BASE_INVALIDO, 10, 87, 0, 10, 1, Source.REAL);
        assertRejection(Rejection.L_BASE_INVALIDO, 10, 87, -1, 10, 1, Source.REAL);
        assertRejection(Rejection.L_BASE_INVALIDO, 10, 87, Double.NaN, 10, 1, Source.REAL);
        assertRejection(Rejection.COBERTURA_INSUFICIENTE, 10, 87, 1, 10, 0.799, Source.REAL);
        assertRejection(Rejection.COBERTURA_INSUFICIENTE, 10, 87, 1, 10, Double.NaN, Source.REAL);
        assertRejection(Rejection.FATOR_INVALIDO, 10, 87, Double.MIN_VALUE, 10, 1, Source.REAL);
    }

    @Test
    public void rejeitaFontesInvalidasEDistanciaAcimaDaTolerancia() {
        for (Source source : Arrays.asList(Source.SIMULADA, Source.STALE, Source.RESTORED)) {
            assertRejection(Rejection.FONTE_INVALIDA, 10, 87, 1, 10, 1, source);
        }
        assertTrue(TripCalibrationMath.evaluate(12, 87, 1, 10, 1, Source.REAL).accepted());
        assertRejection(Rejection.KM_INCOMPATIVEL, 13, 87, 1, 10, 1, Source.REAL);
        assertRejection(Rejection.KM_INCOMPATIVEL, 12, 87, 1, Double.POSITIVE_INFINITY, 1, Source.REAL);
    }

    @Test
    public void ponderaMedianaEDesvioPorKmEContaSomenteAceitas() {
        Sample rejected = TripCalibrationMath.evaluate(100, 0, 1, 100, 1, Source.REAL);
        Result result = TripCalibrationMath.aggregate(Arrays.asList(
                sample(10, 1.2), rejected, sample(30, 0.8), sample(10, 1.0)));

        assertEquals(Status.CANDIDATO, result.status);
        assertEquals(3, result.n);
        assertEquals(0.8, result.factor, EPS);
        assertEquals(0.16, result.standardDeviation, EPS);
    }

    @Test
    public void usaMenorMedianaQuandoMetadeDoPesoFicaDeCadaLado() {
        Result result = TripCalibrationMath.aggregate(Arrays.asList(
                sample(5, 1.2), sample(10, 0.8), sample(5, 1.0)));

        assertEquals(0.8, result.factor, EPS);
    }

    @Test
    public void exigeTresAmostrasAceitas() {
        Sample rejected = TripCalibrationMath.evaluate(10, 0, 1, 10, 1, Source.REAL);
        Result result = TripCalibrationMath.aggregate(Arrays.asList(sample(20, 1), sample(20, 1), rejected));

        assertEquals(Status.AMOSTRA_INSUFICIENTE, result.status);
        assertEquals(2, result.n);
        assertTrue(Double.isNaN(result.factor));
        assertTrue(Double.isNaN(result.standardDeviation));
        assertEquals(0, TripCalibrationMath.aggregate(Collections.emptyList()).n);
    }

    @Test
    public void mantemLimitesInclusivosESinalizaRevisaoForaDaFaixa() {
        assertStatus(Status.PRECISA_REVISAO, 0.74);
        assertStatus(Status.CANDIDATO, 0.75);
        assertStatus(Status.CANDIDATO, 1.25);
        assertStatus(Status.PRECISA_REVISAO, 1.26);
    }

    private static void assertStatus(Status status, double factor) {
        Result result = TripCalibrationMath.aggregate(Collections.nCopies(3, sample(30, factor)));
        assertEquals(status, result.status);
        assertEquals(factor, result.factor, EPS);
        assertEquals(0.0, result.standardDeviation, EPS);
    }

    private static Sample sample(int km, double factor) {
        return TripCalibrationMath.evaluate(km, 100, (km / 10.0) / factor, km, 1, Source.REAL);
    }

    private static void assertRejection(Rejection expected, int km, int rawL100, double baseLiters,
                                        double myTripKm, double coverage, Source source) {
        assertEquals(expected, TripCalibrationMath.evaluate(km, rawL100, baseLiters, myTripKm, coverage, source).rejection);
    }
}
