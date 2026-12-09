package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AE2NodeCreationScheduleTest {
    @Test
    void canceledLoadCannotInvalidateTheNextLoadTicket() {
        AE2NodeCreationSchedule schedule = new AE2NodeCreationSchedule();
        Object unloadedTicket = schedule.schedule();

        assertNotNull(unloadedTicket);
        assertNull(schedule.schedule());
        schedule.cancel();

        Object reloadedTicket = schedule.schedule();
        assertNotNull(reloadedTicket);
        assertFalse(schedule.isCurrent(unloadedTicket));
        schedule.cancel(unloadedTicket);
        assertTrue(schedule.isCurrent(reloadedTicket));
        schedule.cancel();
        assertFalse(schedule.isCurrent(reloadedTicket));
    }
}
