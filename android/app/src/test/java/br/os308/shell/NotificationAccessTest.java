package br.os308.shell;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import br.os308.shell.media.MediaState;
import br.os308.shell.media.NotificationAccess;

public class NotificationAccessTest {
    private static final String CLS = "br.os308.shell.media.NotificationService";

    @Test public void enabledWithFullAndShortClass() {
        assertTrue(NotificationAccess.isEnabled("br.os308.shell/br.os308.shell.media.NotificationService", "br.os308.shell", CLS));
        assertTrue(NotificationAccess.isEnabled("x.y/x.y.A:br.os308.shell/.media.NotificationService", "br.os308.shell", CLS));
    }

    @Test public void notEnabledForOtherClassOrPackageOrNull() {
        assertFalse(NotificationAccess.isEnabled("br.os308.shell.eval/" + CLS, "br.os308.shell", CLS));   // prefixo do pacote não basta
        assertFalse(NotificationAccess.isEnabled("br.os308.shell/br.os308.shell.Other", "br.os308.shell", CLS));
        assertFalse(NotificationAccess.isEnabled(null, "br.os308.shell", CLS));
        assertFalse(NotificationAccess.isEnabled("", "br.os308.shell", CLS));
    }

    @Test public void statesDistinguishPermissionFromConnection() {
        assertEquals(NotificationAccess.State.NOT_GRANTED, NotificationAccess.state(false, false));
        assertEquals(NotificationAccess.State.GRANTED_WAITING, NotificationAccess.state(true, false));
        assertEquals(NotificationAccess.State.CONNECTED, NotificationAccess.state(true, true));
        assertEquals(MediaState.Kind.WAITING_LISTENER, MediaState.of(true, false, false));
        assertEquals(MediaState.Kind.NO_ACCESS, MediaState.of(false, false, false));
        assertEquals(MediaState.Kind.NO_SESSION, MediaState.of(true, true, false));
    }
}
