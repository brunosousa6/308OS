package br.os308.shell.keys;

import static org.junit.Assert.*;

import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

/** P2-14 §5 / A6b: exportação JSONL da captura do volante. Dados sintéticos; mapa de produção vazio. */
public class KeyEventExportTest {
    private static final String ACT = "com.nwd.action.ACTION_KEY_VALUE";
    private final List<MediaCommand> sent = new ArrayList<>();
    private final KeyEventAdapter.Forward fwd = c -> { sent.add(c); return MediaCommandRouter.Result.DELIVERED; };

    private static String[] lines(String s) { return s.split("\n"); }

    @Test public void malformedInputsNeverThrowAndExportAsAusenteOrQuestion() {
        KeyEventLog log = new KeyEventLog();
        KeyEventAdapter a = new KeyEventAdapter(log, SteeringKeyMap.disabled(), fwd);
        a.onEvent(0, null, null, null, null, null);
        a.onEvent(500, ACT, "texto", new Object(), "lixo-sem-igual;k=semtipo;x=Byte:7;...", "A\"B\n");
        String out = KeyEventExport.export(log, "t", 1L, 2L);
        String[] l = lines(out);
        assertEquals(3, l.length);
        assertTrue(l[1], l[1].contains("\"action\":\"?\"") && l[1].contains("\"code\":\"ausente\"") && l[1].contains("\"extras\":[]"));
        assertTrue(l[2], l[2].contains("\"code\":\"String:texto\"") || l[2].contains("\"code\":\"ausente\""));
        assertTrue(l[2], l[2].contains("{\"key\":\"x\",\"type\":\"Byte\",\"value\":\"7\"}"));
        assertTrue(l[2], l[2].contains("\"type\":\"?\""));
        assertTrue(l[2], l[2].contains("{\"truncated\":true}"));
        assertTrue(l[2], l[2].contains("A\\\"B\\n"));
        assertTrue(sent.isEmpty());
    }

    @Test public void duplicateWithin20msIsMarkedAndNotForwarded() {
        KeyEventLog log = new KeyEventLog();
        SteeringKeyMap m = new SteeringKeyMap().validated(5, 1, MediaCommand.Action.NEXT, null, false);
        KeyEventAdapter a = new KeyEventAdapter(log, m, fwd);
        a.onEvent(1000, ACT, (byte) 5, (byte) 1, "", "BT");
        a.onEvent(1010, ACT, (byte) 5, (byte) 1, "", "BT");
        assertEquals(1, sent.size());
        String out = KeyEventExport.export(log, "t", 1L, 2L);
        assertTrue(out, out.contains("\"phase\":\"DUPLICATE\""));
    }

    @Test public void twoLegitimateTapsBothExportedAndForwarded() {
        KeyEventLog log = new KeyEventLog();
        SteeringKeyMap m = new SteeringKeyMap().validated(5, 1, MediaCommand.Action.NEXT, null, false);
        KeyEventAdapter a = new KeyEventAdapter(log, m, fwd);
        a.onEvent(1000, ACT, (byte) 5, (byte) 1, "", "BT");
        a.onEvent(1100, ACT, (byte) 5, (byte) 1, "", "BT");
        assertEquals(2, sent.size());
        String[] l = lines(KeyEventExport.export(log, "t", 1L, 2L));
        assertEquals(3, l.length);
        assertTrue(l[1].contains("\"phase\":\"FIRST\""));
        assertTrue(l[2].contains("\"phase\":\"REPEAT\""));
    }

    /** UD-08s (substitui T03a): 2 toques intencionais = 2 ações; a partir do 3º evento seguido (< 260 ms) é tecla segurada. */
    @Test public void secondTapFiresThirdHeldIsDropped() {
        KeyEventLog log = new KeyEventLog();
        SteeringKeyMap m = new SteeringKeyMap().validated(5, 1, MediaCommand.Action.NEXT, null, true);
        KeyEventAdapter a = new KeyEventAdapter(log, m, fwd);
        a.onEvent(1000, ACT, (byte) 5, (byte) 1, "", "BT");
        a.onEvent(1100, ACT, (byte) 5, (byte) 1, "", "BT");
        assertEquals(2, sent.size());
        a.onEvent(1200, ACT, (byte) 5, (byte) 1, "", "BT");
        assertEquals(2, sent.size());
    }

    @Test public void productionMapForwardsNothing() {
        assertFalse(SteeringKeyMap.disabled().enabled());
        KeyEventLog log = new KeyEventLog();
        KeyEventAdapter a = new KeyEventAdapter(log, SteeringKeyMap.disabled(), fwd);
        for (int i = 0; i < 5; i++) a.onEvent(i * 100L, ACT, (byte) (i + 1), (byte) 1, "", "BT");
        assertTrue(sent.isEmpty());
        for (String l : lines(KeyEventExport.export(log, "t", 1L, 2L)))
            if (l.contains("\"kind\":\"key\"")) assertTrue(l, l.contains("\"forwarded\":\"-\""));
    }

    @Test public void rateDropsLeaveSeqGapAndHeaderCountsThem() {
        KeyEventLog log = new KeyEventLog();
        KeyEventAdapter a = new KeyEventAdapter(log, SteeringKeyMap.disabled(), fwd);
        for (int i = 0; i < 25; i++) a.onEvent(i * 30L, ACT, (byte) (i + 1), (byte) 1, "", "");
        a.onEvent(1500, ACT, (byte) 99, (byte) 1, "", "");
        assertEquals(5, log.rateDropped());
        String[] l = lines(KeyEventExport.export(log, KeyEventExport.Provenance.SYNTHETIC, "t", 1L, 2L, null));
        assertTrue(l[0], l[0].contains("\"rateDropped\":5") && l[0].contains("\"seqGaps\":5"));
        assertTrue(l[0], l[0].contains("\"total\":26") && l[0].contains("\"retained\":21") && l[0].contains("\"overwritten\":0"));
        long prev = 0;
        for (int i = 1; i < l.length; i++) {
            long seq = Long.parseLong(l[i].replaceAll(".*\"seq\":(\\d+),.*", "$1"));
            assertTrue(seq > prev);
            prev = seq;
        }
    }

    @Test public void ringOverwriteIsReportedAndOrderPreserved() {
        KeyEventLog log = new KeyEventLog();
        KeyEventAdapter a = new KeyEventAdapter(log, SteeringKeyMap.disabled(), fwd);
        for (int i = 0; i < 100; i++) a.onEvent(i * 100L, ACT, (byte) (i % 7 + 1), (byte) 1, "", "");
        String[] l = lines(KeyEventExport.export(log, KeyEventExport.Provenance.FIELD, "t", 1L, 2L, null));
        assertTrue(l[0], l[0].contains("\"total\":100") && l[0].contains("\"retained\":64") && l[0].contains("\"overwritten\":36"));
        assertEquals(65, l.length);
        assertTrue(l[1].contains("\"seq\":37,"));
    }

    @Test public void provenanceDefaultsToSimulatedAndOnlyFieldClearsIt() {
        KeyEventLog log = new KeyEventLog();
        assertTrue(lines(KeyEventExport.export(log, "t", 1L, 2L))[0].contains("\"provenance\":\"UNKNOWN\",\"simulated\":true"));
        for (KeyEventExport.Provenance p : KeyEventExport.Provenance.values()) {
            String h = lines(KeyEventExport.export(log, p, "t", 1L, 2L, null))[0];
            assertEquals(h, p == KeyEventExport.Provenance.FIELD, h.contains("\"simulated\":false"));
        }
        assertTrue(lines(KeyEventExport.export(log, null, "t", 1L, 2L, null))[0].contains("\"simulated\":true"));
    }

    @Test public void nativeEffectIsSeparateManualRecordOnlyForFieldAndKnownSeq() {
        KeyEventLog log = new KeyEventLog();
        new KeyEventAdapter(log, SteeringKeyMap.disabled(), fwd).onEvent(0, ACT, (byte) 7, (byte) 1, "", "");
        List<KeyEventExport.NativeEffect> eff = Arrays.asList(new KeyEventExport.NativeEffect(1, "volume+1", 9L),
                new KeyEventExport.NativeEffect(77, "fantasma", 9L));
        String field = KeyEventExport.export(log, KeyEventExport.Provenance.FIELD, "t", 1L, 2L, eff);
        String[] l = lines(field);
        assertEquals(3, l.length);
        assertFalse("efeito nunca embutido no evento", l[1].contains("volume"));
        assertTrue(l[2], l[2].equals("{\"kind\":\"nativeEffect\",\"seqRef\":1,\"observedBy\":\"MANUAL\",\"effect\":\"volume+1\",\"atWallMs\":9}"));
        assertTrue(l[0], l[0].contains("\"nativeEffectsDropped\":1"));
        for (KeyEventExport.Provenance p : new KeyEventExport.Provenance[]{KeyEventExport.Provenance.REPLAY,
                KeyEventExport.Provenance.SYNTHETIC, KeyEventExport.Provenance.UNKNOWN})
            assertFalse(p.name(), KeyEventExport.export(log, p, "t", 1L, 2L, eff).contains("nativeEffect\""));
        assertEquals(2, lines(KeyEventExport.export(log, KeyEventExport.Provenance.FIELD, "t", 1L, 2L, Collections.<KeyEventExport.NativeEffect>emptyList())).length);
    }
}
