package br.os308.shell.kit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import br.os308.shell.screens.ParkingScreen.DistanceText;

import org.junit.Test;

public class ParkingTextTest {
    private static void check(String value, String detail, Double a, Double b, Double c, Double d) {
        DistanceText t = DistanceText.of(new Double[] {a, b, c, d});
        assertEquals(value, t.value);
        assertEquals(detail, t.detail);
    }

    @Test public void menorEmCadaLado() {
        check("30 cm", "Esquerda", 30.0, 60.0, 90.0, 255.0);
        check("30 cm", "Centro-esquerda", 60.0, 30.0, 90.0, 255.0);
        check("30 cm", "Centro-direita", 60.0, 90.0, 30.0, 255.0);
        check("30 cm", "Direita", 255.0, 90.0, 60.0, 30.0);
        check("0 cm", "Direita", 255.0, 255.0, 255.0, 0.0);
    }

    @Test public void empateFicaComOPrimeiroDaEsquerda() {
        check("50 cm", "Centro-esquerda", 80.0, 50.0, 50.0, 90.0);
    }

    @Test public void nadaPertoNaoEhSemLeitura() {
        check("Nada por perto", "Atrás do carro", 255.0, 255.0, 255.0, 255.0);
        check("Sem leitura", "Sem ré confirmada ou sem resposta dos sensores", null, null, null, null);
    }

    @Test public void sensorFaltandoTemRessalva() {
        check("Leitura parcial", "Nada nos que respondem; sem leitura: direita", 255.0, 255.0, 255.0, null);
        check("70 cm", "Centro-esquerda  ·  sem leitura: esquerda, direita", null, 70.0, 255.0, null);
    }

    @Test public void truncaEmVezDeArredondar() {
        check("39 cm", "Esquerda", 39.6, 255.0, 255.0, 255.0);
        check("254 cm", "Esquerda", 254.6, 255.0, 255.0, 255.0);
    }

    @Test public void semReConfirmadaNaoHaLeitura() {
        assertNull(DistanceText.usable(30.0, null));
        assertNull(DistanceText.usable(30.0, false));
        assertNull(DistanceText.usable(null, true));
        assertEquals(Double.valueOf(30), DistanceText.usable(30.0, true));
    }
}
