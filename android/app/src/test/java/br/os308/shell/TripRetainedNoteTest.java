package br.os308.shell;

import static org.junit.Assert.*;

import br.os308.shell.vehicle.MyTrip;
import br.os308.shell.widget.TripPresenter;
import org.junit.Test;

/** Velocidade CAN retida aparece separada na cobertura (nunca somada como medida em silêncio). */
public class TripRetainedNoteTest {
    @Test public void semRetencaoNaoMostraNada() {
        assertEquals("", TripPresenter.retainedNote(new MyTrip()));
    }

    @Test public void retencaoAparecePorKmETempo() {
        MyTrip t = new MyTrip();
        t.retainedKm = 1.24;
        t.retainedMs = 180_000L;
        assertEquals(" · +1,2 km com velocidade retida (3 min)", TripPresenter.retainedNote(t));
    }
}
