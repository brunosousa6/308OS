package br.os308.shell.widget;

import static org.junit.Assert.*;

import org.junit.Test;

public class ImmersiveMenuTest {
    private static final class Fake extends ImmersiveMenu {
        boolean showing = true; int dismissed;
        @Override public boolean isShowing() { return showing; }
        @Override public void dismiss() { showing = false; dismissed++; }
        void register() throws Exception {
            java.lang.reflect.Field f = ImmersiveMenu.class.getDeclaredField("open");
            f.setAccessible(true);
            f.set(null, new java.lang.ref.WeakReference<ImmersiveMenu>(this));
        }
    }

    @Test public void backClosesOpenMenuOnceThenFallsThrough() throws Exception {
        Fake m = new Fake();
        m.register();
        assertTrue("1º Voltar fecha o menu e é consumido", ImmersiveMenu.dismissOpen());
        assertEquals(1, m.dismissed);
        assertFalse("2º Voltar segue a navegação normal", ImmersiveMenu.dismissOpen());
    }

    @Test public void noMenuMeansBackIsNotConsumed() {
        assertFalse(ImmersiveMenu.dismissOpen());
    }

    @Test public void onlyTheLastRegisteredMenuIsTrackedAndOtherInstancesAreUntouched() throws Exception {
        Fake a = new Fake(), b = new Fake();
        a.register();
        b.register();   // o registro guarda só o último (show() fecha o anterior via dismissOpen antes de registrar)
        assertTrue(ImmersiveMenu.dismissOpen());
        assertEquals(1, b.dismissed);
        assertEquals(0, a.dismissed);
        assertFalse(ImmersiveMenu.dismissOpen());
    }
}
