package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.media.NwdMediaDecode;
import br.os308.shell.media.NwdMediaDecode.A2dp;
import br.os308.shell.media.NwdMediaDecode.Call;
import br.os308.shell.media.NwdMediaDecode.Pick;

/** Decodificação pura da exibição NWD (BT/rádio): entrada inválida vira "indisponível", nunca valor inventado. */
public class NwdMediaDecodeTest {

    private static String fm(int band, int freq) {
        return NwdMediaDecode.frequencyLabel(Byte.valueOf((byte) band), Integer.valueOf(freq));
    }

    @Test
    public void constantesDeAcaoEExtras() {
        assertEquals("com.bt.ACTION_AVRCP_MUSIC_ID3", NwdMediaDecode.ACTION_ID3);
        assertEquals("extra_avrcp_id3_title", NwdMediaDecode.EXTRA_ID3_TITLE);
        assertEquals("extra_avrcp_id3_artist", NwdMediaDecode.EXTRA_ID3_ARTIST);
        assertEquals("com.nwd.action.ACTION_SEND_RADIO_FREQUENCE_NEW", NwdMediaDecode.ACTION_RADIO_FREQ);
        assertEquals("extra_frequence", NwdMediaDecode.EXTRA_FREQ);
        assertEquals("extra_band", NwdMediaDecode.EXTRA_BAND);
        assertEquals("key_bt_state", NwdMediaDecode.KEY_BT_STATE);
        assertEquals("key_bt_a2dp_state", NwdMediaDecode.KEY_BT_A2DP_STATE);
        assertEquals("mcu_current_source", NwdMediaDecode.KEY_CURRENT_SOURCE);
    }

    @Test
    public void id3AceitaSoStringNaoVazia() {
        assertEquals("Faixa", NwdMediaDecode.id3Text("Faixa"));
        assertEquals("Tom e Jerry", NwdMediaDecode.id3Text("  Tom\te\nJerry\u0000 "));
        assertNull(NwdMediaDecode.id3Text(null));
        assertNull(NwdMediaDecode.id3Text(""));
        assertNull(NwdMediaDecode.id3Text("   \n\t"));
        assertNull(NwdMediaDecode.id3Text(Integer.valueOf(5)));        // tipo errado
        assertNull(NwdMediaDecode.id3Text(new byte[]{65, 66}));
        assertEquals(200, NwdMediaDecode.id3Text(new String(new char[500]).replace('\0', 'x')).length());
    }

    @Test
    public void frequenciaFmEmDezKhz() {
        assertEquals("FM 98,5 MHz", fm(0, 9850));
        assertEquals("FM 87,5 MHz", fm(0, 8750));
        assertEquals("FM 108,0 MHz", fm(2, 10800));                   // limite superior
        assertEquals("FM 87,55 MHz", fm(1, 8755));                    // passo de 50 kHz (região 0)
        assertEquals("FM 65,0 MHz", fm(0, 6500));                     // limite inferior regional (OIRT)
    }

    @Test
    public void frequenciaAmEmKhz() {
        assertEquals("AM 531 kHz", fm(3, 531));
        assertEquals("AM 1710 kHz", fm(5, 1710));
    }

    @Test
    public void frequenciaInvalidaViraIndisponivel() {
        assertNull(fm(0, 6499));
        assertNull(fm(0, 10801));
        assertNull(fm(0, 0));
        assertNull(fm(0, -9850));
        assertNull(fm(3, 519));
        assertNull(fm(3, 1711));
        assertNull(fm(6, 9850));                                       // banda desconhecida
        assertNull(fm(-1, 9850));
        assertNull(NwdMediaDecode.frequencyLabel(null, Integer.valueOf(9850)));
        assertNull(NwdMediaDecode.frequencyLabel(Byte.valueOf((byte) 0), null));
        assertNull(NwdMediaDecode.frequencyLabel(Integer.valueOf(0), Integer.valueOf(9850)));    // banda Integer: tipo errado
        assertNull(NwdMediaDecode.frequencyLabel(Byte.valueOf((byte) 0), Long.valueOf(9850)));   // freq Long: tipo errado
        assertNull(NwdMediaDecode.frequencyLabel(Byte.valueOf((byte) 0), "9850"));
    }

    @Test
    public void estadoDaChamada() {
        assertEquals(Call.INCOMING, NwdMediaDecode.call("3"));
        assertEquals(Call.OUTGOING, NwdMediaDecode.call("4"));
        assertEquals(Call.ACTIVE, NwdMediaDecode.call("5"));
        assertEquals(Call.ACTIVE, NwdMediaDecode.call(" 5 "));
        for (String s : new String[]{"0", "1", "2", "6", "9", "-3", null, "", "x", "3.0", "99999999999"}) {
            assertEquals("valor " + s, Call.NONE, NwdMediaDecode.call(s));
        }
        assertEquals("Em chamada", NwdMediaDecode.callLabel(Call.ACTIVE));
        assertEquals("Chamada entrando", NwdMediaDecode.callLabel(Call.INCOMING));
        assertEquals("Chamada saindo", NwdMediaDecode.callLabel(Call.OUTGOING));
        assertNull(NwdMediaDecode.callLabel(Call.NONE));
    }

    @Test
    public void estadoA2dp() {
        assertEquals(A2dp.DISCONNECTED, NwdMediaDecode.a2dp("0"));
        assertEquals(A2dp.CONNECTING, NwdMediaDecode.a2dp("1"));
        assertEquals(A2dp.CONNECTED, NwdMediaDecode.a2dp("2"));
        assertEquals(A2dp.PLAYING, NwdMediaDecode.a2dp("3"));
        for (String s : new String[]{"4", "-1", null, "", "lixo"}) {
            assertEquals("valor " + s, A2dp.UNKNOWN, NwdMediaDecode.a2dp(s));
        }
    }

    @Test
    public void fonteRadioEhQuatro() {
        assertEquals(true, NwdMediaDecode.radioSource("4"));
        assertEquals(false, NwdMediaDecode.radioSource("0"));
        assertEquals(false, NwdMediaDecode.radioSource("14"));
        assertEquals(false, NwdMediaDecode.radioSource(null));
        assertEquals(false, NwdMediaDecode.radioSource("x"));
    }

    @Test
    public void precedenciaDasFontes() {
        // chamada vence tudo
        assertEquals(Pick.CALL, NwdMediaDecode.pick(Call.ACTIVE, true, true, true, A2dp.PLAYING));
        // player com sessão tocando vence rádio e BT
        assertEquals(Pick.SESSION, NwdMediaDecode.pick(Call.NONE, true, true, true, A2dp.PLAYING));
        // rádio vence BT e sessão pausada
        assertEquals(Pick.RADIO, NwdMediaDecode.pick(Call.NONE, false, true, true, A2dp.PLAYING));
        assertEquals(Pick.RADIO, NwdMediaDecode.pick(Call.NONE, false, false, true, A2dp.UNKNOWN));
        // BT só tocando (a2dp 3); conectado/pausado não mostra
        assertEquals(Pick.BLUETOOTH, NwdMediaDecode.pick(Call.NONE, false, true, false, A2dp.PLAYING));
        assertEquals(Pick.BLUETOOTH, NwdMediaDecode.pick(Call.NONE, false, false, false, A2dp.PLAYING));
        assertEquals(Pick.NONE, NwdMediaDecode.pick(Call.NONE, false, false, false, A2dp.CONNECTED));
        // sem fonte NWD: sessão pausada ou nada
        assertEquals(Pick.SESSION, NwdMediaDecode.pick(Call.NONE, false, true, false, A2dp.CONNECTED));
        assertEquals(Pick.NONE, NwdMediaDecode.pick(Call.NONE, false, false, false, A2dp.UNKNOWN));
        assertEquals(Pick.NONE, NwdMediaDecode.pick(null, false, false, false, null));
    }

    // ---- decisão dos botões: tecla de mídia ao sistema nunca com chamada/rádio/A2DP da NWD

    @Test
    public void botoesNuncaEnviamTeclaComChamadaRadioOuA2dpConectado() {
        for (Call call : Call.values()) {
            for (A2dp a : A2dp.values()) {
                for (boolean radio : new boolean[] {false, true}) {
                    for (boolean present : new boolean[] {false, true}) {
                        for (boolean playing : new boolean[] {false, true}) {
                            if (playing && !present) continue;
                            NwdMediaDecode.Control c = NwdMediaDecode.control(call, playing, present, radio, a);
                            boolean nwdBusy = call != Call.NONE || radio || a == A2dp.CONNECTED || a == A2dp.PLAYING;
                            if (nwdBusy) {
                                assertTrue("sem tecla: " + call + radio + a + present + playing,
                                        c != NwdMediaDecode.Control.SEND_KEY);
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    public void botoesAbremOAppNwdCorrespondente() {
        assertEquals(NwdMediaDecode.Control.OPEN_PHONE, NwdMediaDecode.control(Call.INCOMING, true, true, true, A2dp.PLAYING));
        assertEquals(NwdMediaDecode.Control.OPEN_RADIO, NwdMediaDecode.control(Call.NONE, false, false, true, A2dp.PLAYING));
        assertEquals(NwdMediaDecode.Control.OPEN_BLUETOOTH, NwdMediaDecode.control(Call.NONE, false, false, false, A2dp.CONNECTED));
        assertEquals(NwdMediaDecode.Control.OPEN_BLUETOOTH, NwdMediaDecode.control(Call.NONE, false, false, false, A2dp.PLAYING));
        // sessão tocando é controlada diretamente (TransportControls da sessão, não tecla de sistema)
        assertEquals(NwdMediaDecode.Control.SESSION, NwdMediaDecode.control(Call.NONE, true, true, false, A2dp.CONNECTED));
        // sessão pausada exibida: continua a ser a controlada (coerente com pick)
        assertEquals(NwdMediaDecode.Control.SESSION, NwdMediaDecode.control(Call.NONE, false, true, false, A2dp.CONNECTED));
    }

    @Test
    public void teclaDeMidiaSoSemNadaDaNwdESemSessao() {
        assertEquals(NwdMediaDecode.Control.SEND_KEY, NwdMediaDecode.control(Call.NONE, false, false, false, A2dp.DISCONNECTED));
        assertEquals(NwdMediaDecode.Control.SEND_KEY, NwdMediaDecode.control(Call.NONE, false, false, false, A2dp.UNKNOWN));
        assertEquals(NwdMediaDecode.Control.SEND_KEY, NwdMediaDecode.control(Call.NONE, false, false, false, A2dp.CONNECTING));
        assertEquals(NwdMediaDecode.Control.SEND_KEY, NwdMediaDecode.control(null, false, false, false, null));
    }
}
