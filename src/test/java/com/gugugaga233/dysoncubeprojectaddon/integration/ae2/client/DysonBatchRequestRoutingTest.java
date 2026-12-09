package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.inventory.ClickType;
import org.junit.jupiter.api.Test;

class DysonBatchRequestRoutingTest {
    @Test
    void explicitSelectionModeAcceptsNetworkItemsWithoutMakingPlayerTypeAnId() {
        assertTrue(DysonBatchRequestRouting.shouldOpenSelectedOutput(true, true));
        assertFalse(DysonBatchRequestRouting.shouldOpenSelectedOutput(false, true));
        assertFalse(DysonBatchRequestRouting.shouldOpenSelectedOutput(true, false));
    }

    @Test
    void craftOnlyAndMiddleClickOpenBigNumberRequest() {
        assertTrue(DysonBatchRequestRouting.shouldOpen(true, true, true, false, 0,
                0, ClickType.PICKUP, false));
        assertTrue(DysonBatchRequestRouting.shouldOpen(true, true, true, false, 64,
                2, ClickType.CLONE, false));
        assertTrue(DysonBatchRequestRouting.shouldOpen(true, true, true, true, 64,
                0, ClickType.PICKUP, false));
    }

    @Test
    void ordinaryInventoryActionsAndComponentVariantsKeepNativeHandling() {
        assertFalse(DysonBatchRequestRouting.shouldOpen(true, true, true, false, 64,
                0, ClickType.PICKUP, false));
        assertFalse(DysonBatchRequestRouting.shouldOpen(true, true, true, false, 0,
                1, ClickType.PICKUP, false));
        assertFalse(DysonBatchRequestRouting.shouldOpen(true, true, true, false, 0,
                0, ClickType.QUICK_MOVE, false));
        assertFalse(DysonBatchRequestRouting.shouldOpen(false, true, true, false, 0,
                2, ClickType.CLONE, false));
        assertFalse(DysonBatchRequestRouting.shouldOpen(true, true, false, false, 0,
                2, ClickType.CLONE, false));
        assertFalse(DysonBatchRequestRouting.shouldOpen(true, true, true, false, 0,
                2, ClickType.CLONE, true));
    }
}
