package com.nwd.can.service;

import android.content.Intent;
import android.os.Parcel;
import android.os.RemoteException;

import br.os308.nwdsim.SimBus;
import br.os308.nwdsim.SimLog;
import br.os308.nwdsim.SimServiceBase;
import br.os308.nwdsim.can.CanHub;

/**
 * CanService SIMULADO. O nome de classe é o que o Shell usa no bind explícito (NwdCanBinderLink.CLS); este app NÃO é o da
 * NWD: pacote com o mesmo nome, mas só roda em emulador (trava em {@link br.os308.nwdsim.SimGuard}).
 * Implementa só as transações que o Shell chama: 17/18, 27/28 (callbacks de CarInfo) e 11/12 (portas). Qualquer outra é
 * VIOLAÇÃO (o Shell nunca deveria enviá-la) e fica no log.
 */
public class CanService extends SimServiceBase {
    static final String DESCRIPTOR = "com.nwd.can.sdk.outer.adil.ICanRemote4OuterFeature";

    private CanHub hub;

    @Override protected String tag() { return "can"; }

    @Override protected String descriptor() { return DESCRIPTOR; }

    @Override protected void onReady() { hub = CanHub.get(this); }

    @Override protected boolean handle(int code, Parcel data, Parcel reply, String caller) throws RemoteException {
        switch (code) {
            case 17: case 18: case 27: case 28: case 11: case 12:
                hub.register(code, data.readStrongBinder(), caller);
                reply.writeNoException();
                return true;
            default:
                return false;
        }
    }

    @Override protected void onControl(Intent i) {
        if (SimBus.ACTION_HUB.equals(i.getAction())) hub.onHubCommand(i);
    }

    @Override public void onDestroy() {
        if (!isBlocked()) SimLog.post(this, SimLog.INFO, "can", "CanService destruído");
        super.onDestroy();
    }
}
