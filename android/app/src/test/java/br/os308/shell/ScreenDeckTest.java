package br.os308.shell;

import android.view.View;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import br.os308.shell.core.Motion;
import br.os308.shell.core.Screen;
import br.os308.shell.core.ScreenDeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

/**
 * F18: telas das abas ficam montadas no container. Usa o Switcher e o ScreenDeck reais com container falso. O método
 * show() abaixo repete a ordem de MainActivity.show()/SwitchHost; a Activity em si não roda em teste JVM.
 */
public class ScreenDeckTest {

    private static final class Fake extends Screen {
        final String key;
        int builds, shows, hides;
        Fake(String key) { super(null, null); this.key = key; }
        @Override public String title() { return key; }
        @Override protected View build() { builds++; return new View(null); }
        @Override public void onShow() { shows++; }
        @Override public void onHide() { hides++; }
    }

    private static final class Box implements ScreenDeck.Port<View> {
        final List<View> kids = new ArrayList<>(), hidden = new ArrayList<>();
        int adds, removes;
        @Override public int count() { return kids.size(); }
        @Override public View childAt(int i) { return kids.get(i); }
        @Override public void add(View v) { adds++; kids.add(v); }
        @Override public void remove(View v) { removes++; kids.remove(v); hidden.remove(v); }
        @Override public void setVisible(View v, boolean on) { hidden.remove(v); if (!on) hidden.add(v); }
        @Override public void toFront(View v) { kids.remove(v); kids.add(v); }
        @Override public void clean(View v) {}
        View top() { return kids.get(kids.size() - 1); }
        List<View> visible() { List<View> l = new ArrayList<>(kids); l.removeAll(hidden); return l; }
    }

    private final Box box = new Box();
    private final ScreenDeck<View> deck = new ScreenDeck<>(box);
    private final Motion.Switcher switcher = new Motion.Switcher();
    private final Fake home = new Fake("home"), apps = new Fake("apps"), settings = new Fake("settings");
    private Fake current;
    private View leaving;

    private void show(final Fake next, final boolean animate) {
        final View old = current != null && current != next ? current.view() : null;
        if (current != null) current.onHide();
        switcher.switchTo(new Motion.Switcher.Host() {
            @Override public void prepare() {
                deck.bring(next.view(), next.key);
                if (animate && old != null) {
                    leaving = old;
                } else {
                    leaving = null;
                    deck.retireOthers(next.view());
                }
                current = next;
                next.onShow();
            }
            @Override public void layerOn() {}
            @Override public void animate() {}
            @Override public void layerOff() {}
            @Override public void finish() {
                if (old == null || leaving != old) return;
                leaving = null;
                deck.retire(old);
            }
        }, animate && old != null);
    }

    private void assertOnly(Fake s) {
        assertEquals(1, box.visible().size());
        assertSame(s.view(), box.visible().get(0));
        assertSame(s.view(), box.top());
    }

    @Test public void retainedKeys() {
        for (String k : new String[]{"home", "bordo", "music", "apps"}) assertEquals(k, true, ScreenDeck.retains(k));
        for (String k : new String[]{"settings", "diag", "auto", "history", "trip", "nav", "player", null})
            assertEquals(k, false, ScreenDeck.retains(k));
    }

    @Test public void visitedTabStaysAndComesBackAsSameView() {
        show(home, true);
        View first = home.view();
        show(apps, true);
        assertEquals("a antiga segue visível durante o cruzamento", 2, box.visible().size());
        assertSame(apps.view(), box.top());
        switcher.animationEnded();
        assertEquals(2, box.kids.size());
        assertOnly(apps);
        show(home, true);
        switcher.animationEnded();
        assertSame(first, box.top());
        assertEquals(1, home.builds);
        assertEquals(2, box.adds);
        assertEquals(0, box.removes);
        assertOnly(home);
    }

    @Test public void directSwitchKeepsTabHidden() {
        show(home, false);
        show(apps, false);
        assertEquals(2, box.kids.size());
        assertEquals(0, box.removes);
        assertOnly(apps);
    }

    @Test public void quickReturnDuringAnimation() {
        show(home, true);
        show(apps, true);
        show(home, true);   // antes do fim
        switcher.animationEnded();
        assertOnly(home);
        assertEquals(2, box.adds);
        assertEquals(0, box.removes);
    }

    @Test public void nonTabScreenIsStillRemoved() {
        show(home, true);
        show(settings, true);
        switcher.animationEnded();
        assertEquals(2, box.kids.size());
        assertOnly(settings);
        show(apps, true);
        switcher.animationEnded();
        assertEquals(1, box.removes);
        assertEquals(false, box.kids.contains(settings.view()));
        assertOnly(apps);
        show(settings, false);
        show(home, false);
        assertEquals(false, box.kids.contains(settings.view()));
        assertEquals(1, settings.builds);
        assertOnly(home);
    }

    @Test public void sameScreenIsNotReattached() {
        show(settings, true);
        show(settings, true);
        assertEquals(1, box.adds);
        assertEquals(0, box.removes);
        assertOnly(settings);
    }

    @Test public void oneShowAndOneHidePerSwitch() {
        show(home, true);
        show(apps, true);
        show(home, false);
        assertEquals(2, home.shows);
        assertEquals(1, home.hides);
        assertEquals(1, apps.shows);
        assertEquals(1, apps.hides);
    }
}
