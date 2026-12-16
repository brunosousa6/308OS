package br.os308.shell.keys;

import android.view.KeyEvent;

import org.junit.Test;

import br.os308.shell.keys.WheelEvent.LogicalKey;
import br.os308.shell.keys.WheelEvent.Phase;
import br.os308.shell.keys.WheelEvent.Provenance;
import br.os308.shell.keys.WheelEvent.Role;
import br.os308.shell.keys.WheelEvent.Source;
import br.os308.shell.keys.WheelEventNormalizer.DropReason;
import br.os308.shell.keys.WheelEventNormalizer.Result;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Exercita o normalizador com dados sintéticos. */
public class WheelEventNormalizerTest {
    private final WheelEventNormalizer normalizer = new WheelEventNormalizer(SteeringKeyMap.production());

    @Test public void nwdUsaOParValidadoPeloMapa() {
        WheelEvent event = nwdNext(0).event;
        assertEquals(Source.NWD_BROADCAST, event.source);
        assertEquals(5, event.rawCode);
        assertEquals(LogicalKey.NEXT, event.logicalKey);
        assertEquals(WheelGesturePolicy.Kind.TRACK, event.kind);
        assertEquals(Phase.UNKNOWN, event.phase);
        assertEquals(DropReason.UNMAPPED_KEY,
                normalizer.fromNwd(5, 1, 1, Provenance.SYNTHETIC, Role.UNKNOWN).dropReason);
    }

    @Test public void androidUsaKeyCodeEFaseInformada() {
        WheelEvent event = android(KeyEvent.KEYCODE_VOLUME_UP, 10).event;
        assertEquals(Source.ANDROID_KEYEVENT, event.source);
        assertEquals(LogicalKey.VOLUME_UP, event.logicalKey);
        assertEquals(WheelGesturePolicy.Kind.VOLUME, event.kind);
        assertEquals(Phase.DOWN, event.phase);
    }

    @Test public void motorAaUsaCodigoAndroidEPreservaOrigemDeCaptura() {
        WheelEvent event = aaNext(20).event;
        assertEquals(Source.AA_ENGINE, event.source);
        assertEquals("AA_ENGINE", event.routeId);
        assertEquals(WheelGesturePolicy.Source.NWD_BROADCAST, event.schemaSource);
        assertEquals(LogicalKey.NEXT, event.logicalKey);
        assertEquals(Phase.UNKNOWN, event.phase);
        assertEquals(Role.AA, event.role);
    }

    @Test public void dedupeCruzadoNoLimiteMesmoComOutraTeclaIntercalada() {
        nwdNext(100);
        android(KeyEvent.KEYCODE_MEDIA_PREVIOUS, 101);
        Result echo = android(KeyEvent.KEYCODE_MEDIA_NEXT, 100 + WheelGesturePolicy.DUP_MS);
        assertNull(echo.event);
        assertEquals(DropReason.DUP_CROSS_ROUTE, echo.dropReason);
        assertEquals(DropReason.DUP_CROSS_ROUTE, aaNext(100 + WheelGesturePolicy.DUP_MS).dropReason);
        assertEquals(2L, normalizer.droppedCount(DropReason.DUP_CROSS_ROUTE));
        assertEquals(0L, normalizer.droppedCount(DropReason.UNMAPPED_KEY));
    }

    @Test public void mesmaOrigemPassaMesmoDentroDaJanela() {
        WheelEvent first = nwdNext(100).event;
        assertEquals(DropReason.DUP_CROSS_ROUTE, aaNext(101).dropReason);
        WheelEvent second = nwdNext(102).event;
        assertEquals(first.seq + 1, second.seq);
        assertNotEquals(first.eventId, second.eventId);
    }

    @Test public void foraDaJanelaPassaMesmoDepoisDeUmEcoDescartado() {
        nwdNext(100);
        assertEquals(DropReason.DUP_CROSS_ROUTE, aaNext(100 + WheelGesturePolicy.DUP_MS).dropReason);
        assertNull(aaNext(101 + WheelGesturePolicy.DUP_MS).dropReason);
    }

    @Test public void jsonUsaCamposTiposEValoresDoSchema() {
        WheelEvent event = android(KeyEvent.KEYCODE_MEDIA_NEXT, 10).event;
        assertTrue(event.eventId.matches("[0-9a-f-]+-1"));
        assertEquals("{\"schema\":1,\"eventId\":\"" + event.eventId
                + "\",\"monoMs\":10,\"source\":\"ANDROID_KEYEVENT\",\"keyCode\":87,\"keyType\":null"
                + ",\"provenance\":\"SYNTHETIC\",\"role\":\"UNKNOWN\",\"phase\":\"DOWN\"}", event.toJson());
        WheelEvent aa = aaNext(11 + WheelGesturePolicy.DUP_MS).event;
        assertEquals("{\"schema\":1,\"eventId\":\"" + aa.eventId
                + "\",\"monoMs\":" + aa.tMs + ",\"source\":\"NWD_BROADCAST\",\"keyCode\":87,\"keyType\":2"
                + ",\"provenance\":\"REPLAY\",\"role\":\"AA\",\"phase\":\"UNKNOWN\"}", aa.toJson());
    }

    @Test(expected = IllegalArgumentException.class)
    public void origemSimuladaNaoPodeSerCampo() {
        normalizer.fromAa(KeyEvent.KEYCODE_MEDIA_NEXT, null, 0, WheelGesturePolicy.Source.SIMULATED,
                Provenance.FIELD, Phase.UNKNOWN);
    }

    private Result nwdNext(long tMs) {
        return normalizer.fromNwd(5, SteeringKeyMap.TYPE_STEERING, tMs, Provenance.SYNTHETIC, Role.UNKNOWN);
    }

    private Result android(int code, long tMs) {
        return normalizer.fromAndroid(code, tMs, Provenance.SYNTHETIC, Role.UNKNOWN, Phase.DOWN);
    }

    private Result aaNext(long tMs) {
        return normalizer.fromAa(KeyEvent.KEYCODE_MEDIA_NEXT, SteeringKeyMap.TYPE_STEERING, tMs,
                WheelGesturePolicy.Source.NWD_BROADCAST, Provenance.REPLAY, Phase.DOWN);
    }
}
