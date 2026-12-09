package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.lang.reflect.Modifier;
import org.junit.jupiter.api.Test;

class OreProcessingHubScreenCompatibilityTest {
    @Test
    void legacyEntryUsesTheNativeScreenWithoutALdLibDependency() {
        assertEquals(OreProcessingHubScreen.class, OreProcessingHubLDLib2Screen.class.getSuperclass());
        assertFalse(Modifier.isFinal(OreProcessingHubScreen.class.getModifiers()));
    }
}
