package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AE2MachineGridBridgeTest {
    @Test
    void invalidatedFirstTickCannotCreateAfterReload() {
        AE2NodeCreationSchedule schedule = new AE2NodeCreationSchedule();

        var firstLoad = schedule.schedule();
        assertNotNull(firstLoad);
        assertNull(schedule.schedule());

        schedule.cancel();
        var reloaded = schedule.schedule();
        assertNotNull(reloaded);
        assertNotSame(firstLoad, reloaded);
        assertFalse(schedule.isCurrent(firstLoad));
        assertTrue(schedule.isCurrent(reloaded));

        schedule.cancel(firstLoad);
        assertTrue(schedule.isCurrent(reloaded));
        schedule.cancel(reloaded);
        assertFalse(schedule.isCurrent(reloaded));
    }
}
