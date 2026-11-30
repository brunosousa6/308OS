package br.os308.nwdsim;

import android.os.Parcel;

import br.os308.nwdsim.sim.CarInfoWire;

/** {@link CarInfoWire.Out} sobre um android.os.Parcel real. */
public final class ParcelOut implements CarInfoWire.Out {
    private final Parcel p;

    public ParcelOut(Parcel p) { this.p = p; }

    @Override public void writeInt(int v) { p.writeInt(v); }

    @Override public void writeByte(byte v) { p.writeByte(v); }

    @Override public void writeFloat(float v) { p.writeFloat(v); }

    @Override public void writeString(String v) { p.writeString(v); }
}
