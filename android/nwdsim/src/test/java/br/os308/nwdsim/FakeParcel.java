package br.os308.nwdsim;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import br.os308.nwdsim.sim.CarInfoWire;
import br.os308.shell.vehicle.NwdParcelReader;
import br.os308.shell.vehicle.NwdParseException;

/**
 * Parcel de mentira com o MESMO layout de android.os.Parcel: tudo em 4 bytes little-endian, writeByte grava um int,
 * String = int (n chars, -1 = null) + (n+1) chars UTF-16LE alinhados a 4. Escreve pelo {@link CarInfoWire.Out} do simulador
 * e lê pelo {@link NwdParcelReader} que o parser REAL do Shell consome.
 */
public final class FakeParcel implements CarInfoWire.Out, NwdParcelReader {
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private ByteBuffer in;

    private void w(int v) {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
        out.write((v >> 16) & 0xFF);
        out.write((v >> 24) & 0xFF);
    }

    @Override public void writeInt(int v) { w(v); }

    @Override public void writeByte(byte v) { w(v); }

    @Override public void writeFloat(float v) { w(Float.floatToIntBits(v)); }

    @Override public void writeString(String s) {
        if (s == null) { w(-1); return; }
        w(s.length());
        int bytes = (((s.length() + 1) * 2) + 3) & ~3;
        byte[] b = new byte[bytes];
        for (int i = 0; i < s.length(); i++) {
            b[i * 2] = (byte) (s.charAt(i) & 0xFF);
            b[i * 2 + 1] = (byte) (s.charAt(i) >> 8);
        }
        out.write(b, 0, b.length);
    }

    /** Passa do modo escrita para leitura. */
    public FakeParcel rewind() {
        in = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        return this;
    }

    public int size() { return out.size(); }

    private void need(int n) { if (in.remaining() < n) throw new NwdParseException("dados insuficientes"); }

    @Override public int readInt() { need(4); return in.getInt(); }

    @Override public byte readByte() { need(4); return (byte) in.getInt(); }

    @Override public float readFloat() { need(4); return in.getFloat(); }

    @Override public String readString() {
        need(4);
        int n = in.getInt();
        if (n == -1) return null;
        int bytes = (((n + 1) * 2) + 3) & ~3;
        need(bytes);
        char[] c = new char[n];
        for (int i = 0; i < n; i++) c[i] = (char) ((in.get(in.position() + i * 2) & 0xFF) | ((in.get(in.position() + i * 2 + 1) & 0xFF) << 8));
        in.position(in.position() + bytes);
        return new String(c);
    }

    @Override public int remaining() { return in.remaining(); }
}
