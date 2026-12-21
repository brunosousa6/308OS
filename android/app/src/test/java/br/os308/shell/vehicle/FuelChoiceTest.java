package br.os308.shell.vehicle;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class FuelChoiceTest {
    private static FuelLog.Entry e(long at, int pct) {
        return new FuelLog.Entry(at, 40, 1000, true, null, pct, null, null);
    }

    @Test
    public void marcaOUltimoPorData() {
        int et = BoardFeed.fuelEthanol(), gas = BoardFeed.fuelGasoline();
        assertEquals(et, FuelChoice.forEntry(Arrays.asList(e(2000, et), e(1000, gas)), gas));
    }

    @Test
    public void semHistoricoUsaOAjuste() {
        int mix = BoardFeed.fuelMix();
        assertEquals(mix, FuelChoice.forEntry(Collections.<FuelLog.Entry>emptyList(), mix));
        assertEquals(mix, FuelChoice.forEntry(null, mix));
    }

    @Test
    public void tanqueCheioPrefereOAjusteAtual() {
        int et = BoardFeed.fuelEthanol(), gas = BoardFeed.fuelGasoline();
        assertEquals(et, FuelChoice.forTank(et, Arrays.asList(e(1000, gas))));
        assertEquals(et, FuelChoice.forTank(-1, Arrays.asList(e(1000, et))));
        assertEquals(gas, FuelChoice.forTank(-1, null));
    }

    @Test
    public void escolhaChegaAoRegistroESobreviveAoReload() {
        MapStore store = new MapStore();
        assertEquals(FuelLog.AddResult.OK, new FuelLog(store).add(e(1000, FuelChoice.pcts()[1]), false));
        assertEquals(BoardFeed.fuelEthanol(), new FuelLog(store).entries().get(0).ethanolPct);
    }

    @Test
    public void escolhaDoDialogoValeUmaVez() {
        FuelChoice.handOff(BoardFeed.fuelEthanol());
        assertEquals(BoardFeed.fuelEthanol(), FuelChoice.takePending());
        assertEquals(-1, FuelChoice.takePending());
    }

    @Test
    public void percentualForaDosPresetsVaiAoMaisProximo() {
        assertEquals("Etanol", FuelChoice.name(95));
        assertEquals("Gasolina", FuelChoice.name(27));
        assertEquals("Meio a meio", FuelChoice.name(60));
    }
}
