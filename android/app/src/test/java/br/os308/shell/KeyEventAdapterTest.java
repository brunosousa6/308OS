package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import br.os308.shell.keys.KeyEventAdapter;
import br.os308.shell.keys.KeyEventLog;
import br.os308.shell.keys.KeyEventLog.Record.Phase;
import br.os308.shell.keys.SteeringKeyMap;
import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.Test;

/**
 * MEDIA-01: replay OFFLINE do adaptador de teclas. Os códigos usados aqui são sintéticos (o mapa de produção é vazio): provam a
 * mecânica (fase, duplicata, pressão longa, encaminhamento ao roteador) e que, sem mapeamento validado, nada é encaminhado.
 */
public class KeyEventAdapterTest {
    private static final String ACT = "com.nwd.action.ACTION_KEY_VALUE";

    private final List<MediaCommand> sent = new ArrayList<>();
    private final KeyEventAdapter.Forward fwd = c -> { sent.add(c); return MediaCommandRouter.Result.DELIVERED; };

    private KeyEventAdapter adapter(SteeringKeyMap m, KeyEventLog log) { return new KeyEventAdapter(log, m, fwd); }

    @Test public void productionMapIsDisabled_noEventIsForwarded_butAllAreLogged() {
        KeyEventLog log = new KeyEventLog();
        KeyEventAdapter a = adapter(SteeringKeyMap.disabled(), log);
        assertFalse(SteeringKeyMap.disabled().enabled());
        for (int code : new int[] {5, 6, 7, -108, -107, 14, 15, 17}) {           // hipóteses: nenhuma é validada
            a.onEvent(1000L * code, ACT, Byte.valueOf((byte) code), Byte.valueOf((byte) 1), "extra_key_value=Byte:" + code, "SESSION");
        }
        assertTrue(sent.isEmpty());
        assertEquals(8, log.snapshot().size());
        assertEquals("Byte:5", log.snapshot().get(0).codeText);
        assertEquals("Byte:1", log.snapshot().get(0).typeText);
    }

    @Test public void missingOrWrongTypedExtras_areLoggedAsReceived() {
        KeyEventLog log = new KeyEventLog();
        adapter(SteeringKeyMap.disabled(), log).onEvent(10, ACT, null, "x", "", "NONE");
        KeyEventLog.Record r = log.snapshot().get(0);
        assertEquals("ausente", r.codeText);
        assertEquals("String:x", r.typeText);
    }

    @Test public void validatedClick_forwardsOneIntentAsSteeringToActiveSource() {
        SteeringKeyMap m = new SteeringKeyMap().validated(5, 1, MediaCommand.Action.NEXT, null, false);
        KeyEventAdapter a = adapter(m, new KeyEventLog());
        a.onEvent(1000, ACT, Byte.valueOf((byte) 5), Byte.valueOf((byte) 1), "", "SESSION");
        assertEquals(1, sent.size());
        assertEquals(MediaCommand.Action.NEXT, sent.get(0).action);
        assertEquals(MediaCommand.Origin.STEERING, sent.get(0).origin);
        assertEquals(MediaCommand.Target.ACTIVE, sent.get(0).target);
        // outro tipo do mesmo código: par não validado, não encaminha
        a.onEvent(5000, ACT, Byte.valueOf((byte) 5), Byte.valueOf((byte) 2), "", "SESSION");
        assertEquals(1, sent.size());
    }

    @Test public void doubleDelivery_isDuplicate_butTwoRealTapsBothPass() {
        SteeringKeyMap m = new SteeringKeyMap().validated(5, 1, MediaCommand.Action.NEXT, null, false);
        KeyEventLog log = new KeyEventLog();
        KeyEventAdapter a = adapter(m, log);
        a.onEvent(1000, ACT, Byte.valueOf((byte) 5), Byte.valueOf((byte) 1), "", "");
        KeyEventLog.Record dup = a.onEvent(1005, ACT, Byte.valueOf((byte) 5), Byte.valueOf((byte) 1), "", "");   // 5 ms: entrega dupla
        assertEquals(Phase.DUPLICATE, dup.phase);
        assertEquals(1, sent.size());
        a.onEvent(1120, ACT, Byte.valueOf((byte) 5), Byte.valueOf((byte) 1), "", "");   // 115 ms depois: outro toque legítimo
        assertEquals("sem debounce amplo", 2, sent.size());
    }

    @Test public void repeatSuppressed_forwardsOnlyTheFirst_andLongPressFiresOnce() {
        SteeringKeyMap m = new SteeringKeyMap().validated(6, 1, MediaCommand.Action.PREVIOUS, MediaCommand.Action.PAUSE, true);
        KeyEventLog log = new KeyEventLog();
        KeyEventAdapter a = adapter(m, log);
        long t = 10_000;
        a.onEvent(t, ACT, Byte.valueOf((byte) 6), Byte.valueOf((byte) 1), "", "");
        for (int i = 1; i <= 12; i++) a.onEvent(t + i * 100L, ACT, Byte.valueOf((byte) 6), Byte.valueOf((byte) 1), "", "");   // 1,2 s de repetição
        assertEquals("clique + uma pressão longa", 2, sent.size());
        assertEquals(MediaCommand.Action.PREVIOUS, sent.get(0).action);
        assertEquals(MediaCommand.Action.PAUSE, sent.get(1).action);
        List<KeyEventLog.Record> rec = log.snapshot();
        assertEquals(Phase.FIRST, rec.get(0).phase);
        assertEquals(Phase.REPEAT, rec.get(1).phase);
        assertEquals(1200, rec.get(12).sinceFirstMs);
        // nova pressão depois da pausa maior que a janela: volta a ser FIRST e dispara o clique de novo
        a.onEvent(t + 3000, ACT, Byte.valueOf((byte) 6), Byte.valueOf((byte) 1), "", "");
        assertEquals(3, sent.size());
    }

    @Test public void pressMidSourceSwitch_isRoutedByCurrentActiveSource() {
        // o adaptador não decide a fonte: encaminha ACTIVE e o roteador resolve no instante do envio
        SteeringKeyMap m = new SteeringKeyMap().validated(7, null, MediaCommand.Action.PLAY_PAUSE, null, false);
        MediaCommandRouter r = new MediaCommandRouter();
        final List<String> hits = new ArrayList<>();
        final MediaCommand.Target[] active = {MediaCommand.Target.RADIO};
        r.setPolicy(c -> active[0]);
        r.setSink(MediaCommand.Target.RADIO, c -> { hits.add("radio"); return true; });
        r.setSink(MediaCommand.Target.AA, c -> { hits.add("aa"); return true; });
        KeyEventAdapter a = new KeyEventAdapter(new KeyEventLog(), m, r::dispatch);
        a.onEvent(1000, ACT, Byte.valueOf((byte) 7), null, "", "RADIO");
        active[0] = MediaCommand.Target.AA;
        a.onEvent(3000, ACT, Byte.valueOf((byte) 7), null, "", "AA");
        assertEquals("[radio, aa]", hits.toString());
    }

    @Test public void logIsBoundedByRingAndRate() {
        KeyEventLog log = new KeyEventLog();
        KeyEventAdapter a = adapter(SteeringKeyMap.disabled(), log);
        for (int i = 0; i < 100; i++) a.onEvent(i, ACT, Byte.valueOf((byte) 1), Byte.valueOf((byte) 1), "", "");   // 100 eventos em 100 ms
        assertEquals(KeyEventLog.MAX_PER_SECOND, log.snapshot().size());
        assertEquals(100, log.total());
        assertEquals(100 - KeyEventLog.MAX_PER_SECOND, log.rateDropped());
        for (int i = 0; i < 400; i++) a.onEvent(10_000L + i * 1000L, ACT, Byte.valueOf((byte) (i % 100)), Byte.valueOf((byte) 1), "", "");
        assertEquals(KeyEventLog.CAPACITY, log.snapshot().size());
    }

    /** Compensa a nova pasta {@code keys}, que está fora da varredura de media/ e vehicle/: aqui só se RECEBE. */
    @Test public void keysPackage_isPassiveReceiveOnly() throws IOException {
        File dir = new File("src/main/java/br/os308/shell/keys");
        if (!dir.isDirectory()) dir = new File("app/src/main/java/br/os308/shell/keys");
        assertTrue(dir.isDirectory());
        Pattern[] forbidden = {
                Pattern.compile("\\bsend\\w*Broadcast\\w*\\s*\\("), Pattern.compile("\\babortBroadcast\\s*\\("),
                Pattern.compile("\\bstartService\\s*\\("), Pattern.compile("\\bstartForegroundService\\s*\\("),
                Pattern.compile("\\bbindService\\s*\\("), Pattern.compile("\\.transact\\s*\\("),
                Pattern.compile("Settings\\s*\\.\\s*(System|Global|Secure)\\s*\\.\\s*put\\w*\\s*\\("),
                Pattern.compile("EMU_SEND_DATA_TO_MCU"), Pattern.compile("ACTION_TEST_KEY"),
                Pattern.compile("dispatchMediaKeyEvent"), Pattern.compile("setResult\\w*\\s*\\("),
        };
        try (Stream<java.nio.file.Path> s = Files.list(dir.toPath())) {
            for (java.nio.file.Path p : (Iterable<java.nio.file.Path>) s::iterator) {
                String src = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                for (Pattern f : forbidden) assertFalse(p + " contém " + f.pattern(), f.matcher(src).find());
            }
        }
    }
}
