package br.os308.shell.keys;

import static org.junit.Assert.assertEquals;

import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class KeyEventAdapterReplayTest {
    private static final int NEXT = 5;
    private static final int VOLUME_UP = 14;
    private static final int VOLUME_DOWN = 15;
    private static final int MUTE = 2;

    private final List<MediaCommand.Action> sent = new ArrayList<>();
    private final KeyEventLog log = new KeyEventLog();
    private final KeyEventAdapter adapter = new KeyEventAdapter(log, SteeringKeyMap.production(), command -> {
        sent.add(command.action);
        return MediaCommandRouter.Result.DELIVERED;
    });

    /*
     * Campo 2026-12-15 (ROM 0.9 nativeexp, 308os.keys): o volume (14/2) chega em eventos idênticos a cada 164-241 ms, sem campo
     * de fase. Pelo tempo, "segurar" e "dois toques rápidos" são indistinguíveis; por isso 5/6/7 suprimem eventos dentro de
     * REPEAT_GAP_MS (uma pressão segurada não pula várias faixas). "2 toques = 2 ações" abaixo de 350 ms fica PENDENTE de captura
     * física (10 simples, 10 duplos, 5 segurados de NEXT com o carro parado). Estes testes fixam o comportamento atual.
     */
    @Test public void tapsBeyondRepeatGapForwardTwice() {
        long start = 1000;
        for (int interval : new int[] {400, 500, 800}) {
            sent.clear();
            tap(start, NEXT);
            tap(start + interval, NEXT);
            assertEquals("intervalo de " + interval + " ms",
                    Arrays.asList(MediaCommand.Action.NEXT, MediaCommand.Action.NEXT), sent);
            start += 2000;
        }
    }

    @Test public void tapsInsideRepeatGapCountAsOnePressPendingFieldCapture() {
        long start = 1000;
        for (int interval : new int[] {100, 150, 180, 200, 300}) {
            sent.clear();
            tap(start, NEXT);
            tap(start + interval, NEXT);
            assertEquals("intervalo de " + interval + " ms", Collections.singletonList(MediaCommand.Action.NEXT), sent);
            start += 2000;
        }
    }

    @Test public void fortySeparatedDoublePressesForwardEightyActions() {
        long start = 1000;
        for (int pair = 0; pair < 40; pair++) {
            tap(start, NEXT);
            tap(start + 400, NEXT);
            start += 1200;
        }
        assertEquals(Collections.nCopies(80, MediaCommand.Action.NEXT), sent);
    }

    @Test public void nativeVolumeAndMuteEventsAreLoggedWithoutForwarding() {
        long start = 1000;
        for (int code : new int[] {VOLUME_UP, VOLUME_DOWN, MUTE}) {
            tap(start, code);
            tap(start + 100, code);
            start += 1000;
        }
        List<String> codes = new ArrayList<>();
        for (KeyEventLog.Record record : log.snapshot()) {
            codes.add(record.codeText);
        }
        assertEquals(Arrays.asList("Byte:14", "Byte:14", "Byte:15", "Byte:15", "Byte:2", "Byte:2"), codes);
        assertEquals(Collections.emptyList(), sent);
    }

    private void tap(long timeMs, int code) {
        adapter.onEvent(timeMs, "com.nwd.action.ACTION_KEY_VALUE", (byte) code,
                (byte) SteeringKeyMap.TYPE_STEERING, "", "AA");
    }
}
