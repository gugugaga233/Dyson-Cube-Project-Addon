package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

class BiologicalHubScreenPauseTest {
    @Test
    void bothBiologicalViewsLeaveTheIntegratedServerRunning() {
        assertFalse(new BiologicalHubScreen(0L, false).isPauseScreen());
        assertFalse(new BiologicalHubScreen(0L, true).isPauseScreen());
    }
}
