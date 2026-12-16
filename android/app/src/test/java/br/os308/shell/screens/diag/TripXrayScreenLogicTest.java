package br.os308.shell.screens.diag;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import br.os308.shell.vehicle.TripSegment;
import br.os308.shell.vehicle.TripXrayModel;
import br.os308.shell.vehicle.TripXrayModel.Tipo;
import br.os308.shell.vehicle.TripXrayModel.Trecho;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public final class TripXrayScreenLogicTest {
    private final TripXrayModel model = new TripXrayModel(Arrays.asList(
            new TripSegment(0, 1000, 1, 0.10, 1),
            new TripSegment(1, 241000, 1, 0.08, 1),
            new TripSegment(2, 291000, 1, 0, 0)), null, null);

    @Test public void filtraPorTipoETrataRecortesVazios() {
        assertSame(model.trechos, TripXrayScreen.filtered(model, null));
        assertEquals(Collections.singletonList(model.trechos.get(1)), TripXrayScreen.filtered(model, Tipo.ESTRADA));
        assertTrue(TripXrayScreen.filtered(model, Tipo.MARCHA_LENTA).isEmpty());
        assertTrue(TripXrayScreen.filtered(null, null).isEmpty());
    }

    @Test public void mantemSelecaoVisivelOuSelecionaPrimeiroTrechoDoFiltro() {
        List<Trecho> all = TripXrayScreen.filtered(model, null);
        assertSame(all.get(2), TripXrayScreen.select(all, 2));
        List<Trecho> onlyStart = TripXrayScreen.filtered(model, Tipo.PARTIDA);
        assertSame(all.get(0), TripXrayScreen.select(onlyStart, 2));
        assertSame(all.get(0), TripXrayScreen.select(all, null));
        assertNull(TripXrayScreen.select(Collections.emptyList(), 0));
    }

    @Test public void nomeiaOsDoisFormatosPeloId() {
        String id = "53ec6977-6f47-4243-8178-95dd550cc892";
        assertEquals("xray-" + id + ".csv", TripXrayScreen.exportName(id, false));
        assertEquals("xray-" + id + ".json", TripXrayScreen.exportName(id, true));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejeitaSeparadoresDeCaminho() {
        TripXrayScreen.exportName("../outra-viagem", false);
    }
}
