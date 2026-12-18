package br.os308.aaengine;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Estado do telefone pelo canal PhoneStatus do Android Auto (GAL 13, mensagem 0x8001). Lê só os campos documentados e limita tudo.
 * payload = corpo protobuf, sem os 2 bytes do tipo. Mensagem malformada devolve null (nunca "sem chamada") e é contada.
 *
 * C18 (ADR-024): o serviço é anunciado vazio, atrás da chave EngineState.PHONE_STATUS_ENABLED; por este canal só se LÊ
 * (atender e recusar continuam no Bluetooth existente). Nome, número e foto nunca vão para log: o único diagnóstico é o
 * contador de malformadas ([malformedCount]), sem conteúdo.
 */
public final class AaPhoneStatus {
    public static final int MESSAGE = 0x8001, MAX_CALLS = 4, MAX_PHOTO = 256 * 1024;

    /** Canal do serviço. Igual a com.andrerinas.openheadunit.aap.protocol.Channel.ID_PHONE; repetido aqui para o arquivo seguir sem dependências. */
    public static final int PHONE_STATUS_CHANNEL = 12;

    /** Códigos do protocolo. Valor fora da lista vira UNKNOWN. */
    public enum State { UNKNOWN, IN_CALL, ON_HOLD, INACTIVE, INCOMING, CONFERENCED, MUTED }

    public static final class Call {
        public State state = State.UNKNOWN;
        public int seconds;
        public String number = "", name = "";
        /** PNG da foto do contato ou null. Nunca vai no AIDL: gravar em arquivo, como a capa do álbum. */
        public byte[] photo;

        public boolean live() { return state == State.IN_CALL || state == State.ON_HOLD || state == State.INCOMING || state == State.CONFERENCED || state == State.MUTED; }
        public String label() { return !name.isEmpty() ? name : !number.isEmpty() ? number : "Número não informado"; }
    }

    public final List<Call> calls;
    /** Sinal informado pelo telefone ou -1 se ausente (a escala precisa ser confirmada em campo). */
    public final int signal;

    private AaPhoneStatus(List<Call> c, int s) { calls = Collections.unmodifiableList(c); signal = s; }

    /** Recebida tem prioridade; depois a primeira viva; null = nenhuma chamada. */
    public Call current() {
        Call first = null;
        for (Call c : calls) {
            if (c.state == State.INCOMING) return c;
            if (first == null && c.live()) first = c;
        }
        return first;
    }

    /**
     * Política do anúncio (C18): chave desligada (padrão de fábrica) => -1 e NADA é acrescentado ao discovery — a resposta
     * sai idêntica, byte a byte, à de hoje; chave ligada => um único serviço vazio em [PHONE_STATUS_CHANNEL].
     * Pura, sem Android: o teste da JVM trava o contrato sem depender do ServiceDiscoveryResponse.
     */
    public static int announcedChannel(boolean engineEnabled) { return engineEnabled ? PHONE_STATUS_CHANNEL : -1; }

    /** Mensagens malformadas ignoradas desde o carregamento da classe. Thread-safe; só o número, nunca o conteúdo. */
    public static int malformedCount() { return MALFORMED.get(); }

    private static final AtomicInteger MALFORMED = new AtomicInteger();
    private static void noteMalformed() { MALFORMED.incrementAndGet(); }

    /** null = malformada (contada). Um payload vazio é válido: nenhuma chamada, sinal ausente. */
    public static AaPhoneStatus parse(byte[] payload) {
        if (payload == null) { noteMalformed(); return null; }
        try {
            List<Call> calls = new ArrayList<>();
            int signal = -1;
            Reader r = new Reader(payload, 0, payload.length);
            while (r.more()) {
                int tag = r.int32();
                if (tag == (1 << 3 | 2)) { Reader c = r.sub(); if (calls.size() < MAX_CALLS) calls.add(call(c)); }
                else if (tag == 2 << 3) signal = r.int32();
                else r.skip(tag);
            }
            return new AaPhoneStatus(calls, signal);
        } catch (IllegalArgumentException bad) { noteMalformed(); return null; }
    }

    private static Call call(Reader r) {
        Call c = new Call();
        boolean state = false;
        while (r.more()) {
            int tag = r.int32();
            switch (tag) {
                case 1 << 3: { int v = r.int32(); State[] all = State.values(); c.state = v > 0 && v < all.length ? all[v] : State.UNKNOWN; state = true; break; }
                case 2 << 3: c.seconds = Math.max(0, r.int32()); break;
                case 3 << 3 | 2: c.number = text(r.sub(), 32); break;
                case 4 << 3 | 2: c.name = text(r.sub(), 48); break;
                case 6 << 3 | 2: { Reader p = r.sub(); if (p.end - p.at <= MAX_PHOTO) c.photo = p.rest(); break; }
                default: r.skip(tag);
            }
        }
        if (!state) throw new IllegalArgumentException("chamada sem estado");
        return c;
    }

    /** Sem controles nem marcas de direção; corte por caractere inteiro. Sem dependências: este arquivo vai para o módulo do motor. */
    private static String text(Reader r, int max) {
        String s = new String(r.rest(), StandardCharsets.UTF_8).replaceAll("[\\p{Cntrl}\\u202A-\\u202E\\u2066-\\u2069\\u200E\\u200F]+", " ").trim();
        return s.codePointCount(0, s.length()) <= max ? s : s.substring(0, s.offsetByCodePoints(0, max));
    }

    private static final class Reader {
        final byte[] b; final int end; int at;
        Reader(byte[] b, int at, int end) { this.b = b; this.at = at; this.end = end; }
        boolean more() { return at < end; }
        int int32() {
            long v = 0;
            for (int s = 0; s < 70; s += 7) {
                if (at >= end) break;
                byte x = b[at++];
                if (s < 64) v |= (long) (x & 0x7f) << s;
                if (x >= 0) return (int) v;
            }
            throw new IllegalArgumentException("varint");
        }
        Reader sub() {
            int n = int32();
            if (n < 0 || n > end - at) throw new IllegalArgumentException("tamanho");
            Reader r = new Reader(b, at, at + n);
            at += n;
            return r;
        }
        byte[] rest() { byte[] o = new byte[end - at]; System.arraycopy(b, at, o, 0, o.length); at = end; return o; }
        void skip(int tag) {
            int n;
            switch (tag & 7) {
                case 0: int32(); return;
                case 1: n = 8; break;
                case 2: sub(); return;
                case 5: n = 4; break;
                default: throw new IllegalArgumentException("tipo");
            }
            if (n > end - at) throw new IllegalArgumentException("tamanho");
            at += n;
        }
    }
}
