package br.os308.aaengine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.Arrays;

import org.junit.Test;

import br.os308.aaengine.AaPhoneStatus.Call;
import br.os308.aaengine.AaPhoneStatus.State;

/**
 * C18 (ADR-024): testes JVM do decodificador do canal PhoneStatus (mensagem 0x8001). Toda a carga é sintética, montada
 * aqui em bytes — sem fixture de nome, número ou texto de pessoa real; nada disso vai para log, caixa-preta ou exportação.
 */
public class AaPhoneStatusTest {

    /** Mini-escritor protobuf (varint + campos) só para estes testes; espelha o esquema GAL 13. */
    private static final class Pb {
        private final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();

        Pb var(int field, int value) { tag(field, 0); varint(value); return this; }

        Pb bytes(int field, byte[] data) {
            tag(field, 2);
            varint(data.length);
            try { out.write(data); } catch (java.io.IOException e) { throw new IllegalStateException(e); }
            return this;
        }

        byte[] build() { return out.toByteArray(); }

        private void tag(int field, int wire) { varint((field << 3) | wire); }

        private void varint(int v) {
            while ((v & ~0x7f) != 0) { out.write((v & 0x7f) | 0x80); v >>>= 7; }
            out.write(v);
        }
    }

    /** Chamada só com o estado (campo 1). */
    private static byte[] call(int state) { return new Pb().var(1, state).build(); }

    /** Mensagem 0x8001 com as chamadas dadas (campo 1, repetido) e, opcionalmente, o sinal (campo 2). */
    private static byte[] msg(byte[]... calls) {
        Pb p = new Pb();
        for (byte[] c : calls) p.bytes(1, c);
        return p.build();
    }

    @Test
    public void mensagemValida() {
        // Privacidade (C18): nenhum nome/número/texto de fixture — os campos de texto entram VAZIOS e só se pode afirmar "".
        byte[] body = new Pb().var(1, 4).var(2, 42).bytes(3, new byte[0]).bytes(4, new byte[0]).bytes(6, new byte[]{1, 2, 3}).build();
        AaPhoneStatus s = AaPhoneStatus.parse(msg(body));
        assertNotNull(s);
        Call c = s.current();
        assertNotNull(c);
        assertEquals(State.INCOMING, c.state);
        assertEquals(42, c.seconds);
        assertEquals("", c.number);
        assertEquals("", c.name);
        assertEquals(3, c.photo.length);
        assertEquals(1, s.calls.size());
    }

    @Test
    public void sinalDoTelefone() {
        Pb p = new Pb().bytes(1, call(1)).var(2, 3);
        assertEquals(3, AaPhoneStatus.parse(p.build()).signal);
        assertEquals(-1, AaPhoneStatus.parse(msg(call(1))).signal);
    }

    @Test
    public void valorForaDaListaViraUnknownENaoEViva() {
        AaPhoneStatus s = AaPhoneStatus.parse(msg(new Pb().var(1, 99).build()));
        assertEquals(1, s.calls.size());
        assertEquals(State.UNKNOWN, s.calls.get(0).state);
        assertNull(s.current());
    }

    @Test
    public void recebidaTemPrioridadeSobreViva() {
        AaPhoneStatus s = AaPhoneStatus.parse(msg(call(1), call(4)));   // IN_CALL primeiro, INCOMING depois
        assertEquals(State.INCOMING, s.current().state);
    }

    @Test
    public void semRecebidaAPrimeiraVivaVence() {
        AaPhoneStatus s = AaPhoneStatus.parse(msg(call(2), call(1), call(3)));   // ON_HOLD, IN_CALL, INACTIVE
        assertEquals(State.ON_HOLD, s.current().state);
    }

    @Test
    public void nenhumaVivaNaoHaCorrente() {
        assertNull(AaPhoneStatus.parse(msg(call(3))).current());   // INACTIVE não é viva
        assertNull(AaPhoneStatus.parse(new byte[0]).current());    // lista vazia é válida e sem corrente
    }

    @Test
    public void malformadaIgnoradaEContada() {
        int before = AaPhoneStatus.malformedCount();
        assertNull(AaPhoneStatus.parse(new byte[]{(byte) 0x80}));   // varint truncado
        assertNull(AaPhoneStatus.parse(msg(new byte[0])));          // chamada sem estado
        assertNull(AaPhoneStatus.parse(null));                      // limites inválidos no ponto de cópia (handler)
        assertEquals(before + 3, AaPhoneStatus.malformedCount());
        // a boa a seguir não conta
        assertNotNull(AaPhoneStatus.parse(msg(call(1))));
        assertEquals(before + 3, AaPhoneStatus.malformedCount());
    }

    @Test
    public void limiteDeChamadas() {
        AaPhoneStatus s = AaPhoneStatus.parse(msg(call(1), call(2), call(3), call(4), call(5), call(1)));
        assertEquals(AaPhoneStatus.MAX_CALLS, s.calls.size());
    }

    @Test
    public void fotoDe256KiBAceitaEAcimaDescartada() {
        byte[] ok = new byte[AaPhoneStatus.MAX_PHOTO];
        Arrays.fill(ok, (byte) 1);
        AaPhoneStatus s = AaPhoneStatus.parse(msg(new Pb().var(1, 1).bytes(6, ok).build()));
        assertNotNull(s.current().photo);
        assertEquals(AaPhoneStatus.MAX_PHOTO, s.current().photo.length);

        byte[] big = new byte[AaPhoneStatus.MAX_PHOTO + 1];
        s = AaPhoneStatus.parse(msg(new Pb().var(1, 1).bytes(6, big).build()));
        assertNotNull(s);                    // a mensagem segue válida...
        assertNull(s.current().photo);        // ...só a foto acima de 256 KiB é descartada
    }

    @Test
    public void anuncioChaveDesligadaEAcesa() {
        assertEquals(-1, AaPhoneStatus.announcedChannel(false));   // desligada: nenhum byte/ordem do discovery muda
        assertEquals(12, AaPhoneStatus.announcedChannel(true));    // ligada: um único serviço vazio no canal 12
        assertEquals(AaPhoneStatus.PHONE_STATUS_CHANNEL, AaPhoneStatus.announcedChannel(true));
    }
}
