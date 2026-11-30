package com.nwd.can.service;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import br.os308.shell.vehicle.NwdTxGuard;

public class CanServiceContractTest {
    @Test public void descriptorEqualsShellToken() {
        assertEquals(NwdTxGuard.DESCRIPTOR, CanService.DESCRIPTOR);
    }

    @Test public void classNameIsTheOneTheShellBindsTo() {
        assertEquals("com.nwd.can.service.CanService", CanService.class.getName());
    }
}
