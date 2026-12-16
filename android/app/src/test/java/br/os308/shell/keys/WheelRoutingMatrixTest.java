package br.os308.shell.keys;

import static org.junit.Assert.assertEquals;

import br.os308.shell.media.MediaCommand;
import br.os308.shell.media.MediaCommandRouter;
import br.os308.shell.media.MediaSourcePolicy;
import br.os308.shell.media.NwdMediaDecode;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * UD-08s: matriz de roteamento do volante. Fontes de áudio x estado de conexão x tecla: destino ÚNICO. O Shell só age no AA
 * (NEXT/PREV com AA tocando e sem outra fonte); volume e chamada são SEMPRE do OEM; nada vai a dois destinos.
 * Fluxo real: KeyEventAdapter(production) -> MediaCommandRouter -> MediaSourcePolicy.resolveSteering -> sinks contadores.
 * CALL/ENDCALL: o código NWD NÃO está verificado; usam-se códigos sintéticos fora do mapa (100/101), logo nunca são encaminhados.
 */
public class WheelRoutingMatrixTest {
    private enum Src { AA, FM, BT_NATIVE, LOCAL, CALL }
    private enum Key { VOL_UP(14), VOL_DOWN(15), NEXT(5), PREV(6), CALL(100), ENDCALL(101);
        final int nwd; Key(int c) { nwd = c; } }

    private static final String ACT = "com.nwd.action.ACTION_KEY_VALUE";

    /** Destinos que receberam o comando; vazio = ninguém do Shell agiu, ou seja, fica com o OEM (NWD). */
    private List<MediaCommand.Target> route(Src src, boolean aaConnected, boolean btConnected, Key key) {
        final List<MediaCommand.Target> hits = new ArrayList<>();
        final NwdMediaDecode.Call call = src == Src.CALL ? NwdMediaDecode.Call.ACTIVE : NwdMediaDecode.Call.NONE;
        final boolean local = src == Src.LOCAL, radio = src == Src.FM;
        final NwdMediaDecode.A2dp a2dp = src == Src.BT_NATIVE ? NwdMediaDecode.A2dp.PLAYING
                : btConnected ? NwdMediaDecode.A2dp.CONNECTED : NwdMediaDecode.A2dp.DISCONNECTED;
        final boolean aaPlaying = aaConnected;   // AA vivo e tocando em segundo plano também vale para as outras fontes
        MediaCommandRouter r = new MediaCommandRouter();
        r.setPolicy(c -> MediaSourcePolicy.resolveSteering(c.action, call, local, radio, a2dp, aaPlaying, false));
        for (MediaCommand.Target t : MediaCommand.Target.values()) {
            if (t == MediaCommand.Target.ACTIVE) continue;
            final MediaCommand.Target tt = t;
            r.setSink(t, c -> { hits.add(tt); return true; });
        }
        KeyEventAdapter a = new KeyEventAdapter(new KeyEventLog(), SteeringKeyMap.production(), r::dispatch);
        a.onEvent(1000, ACT, Byte.valueOf((byte) key.nwd), Byte.valueOf((byte) SteeringKeyMap.TYPE_STEERING), "", src.name());
        return hits;
    }

    @Test public void singleDestinationAlways_volumeAndCallAreOem() {
        int cases = 0;
        for (Src src : Src.values()) for (boolean aa : new boolean[] {true, false}) for (boolean bt : new boolean[] {true, false}) {
            if (src == Src.BT_NATIVE && !bt) continue;   // BT nativo tocando exige telefone conectado
            for (Key key : Key.values()) {
                List<MediaCommand.Target> hits = route(src, aa, bt, key);
                String ctx = src + " aa=" + aa + " bt=" + bt + " " + key;
                assertEquals(ctx + " nunca mais de um destino", true, hits.size() <= 1);
                boolean trackKey = key == Key.NEXT || key == Key.PREV;
                // AA só quando: tecla de faixa, AA vivo, nenhuma outra fonte tocando e sem A2DP conectado (a NWD manda AVRCP).
                boolean expectAa = trackKey && src == Src.AA && aa && !bt;
                if (expectAa) assertEquals(ctx, java.util.Collections.singletonList(MediaCommand.Target.AA), hits);
                else assertEquals(ctx + " fica com o OEM", java.util.Collections.emptyList(), hits);
                cases++;
            }
        }
        assertEquals("4 fontes x 4 combinacoes x 6 teclas + BT nativo (2 combinacoes) x 6", 4 * 4 * 6 + 2 * 6, cases);
    }

    @Test public void volumeKeysNeverForwardedInAnyState() {
        for (Src src : Src.values()) for (boolean aa : new boolean[] {true, false}) for (boolean bt : new boolean[] {true, false}) {
            if (src == Src.BT_NATIVE && !bt) continue;
            assertEquals(java.util.Collections.emptyList(), route(src, aa, bt, Key.VOL_UP));
            assertEquals(java.util.Collections.emptyList(), route(src, aa, bt, Key.VOL_DOWN));
        }
    }

    @Test public void localFmBtNativeAndCallNeverReceiveSteeringFromShell() {
        for (Src src : new Src[] {Src.FM, Src.BT_NATIVE, Src.LOCAL, Src.CALL}) for (Key key : Key.values())
            assertEquals(src + " " + key, java.util.Collections.emptyList(), route(src, true, true, key));
    }
}
