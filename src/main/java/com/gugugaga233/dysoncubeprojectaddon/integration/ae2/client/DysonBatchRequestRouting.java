package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import net.minecraft.world.inventory.ClickType;

public final class DysonBatchRequestRouting {
    private DysonBatchRequestRouting() {
    }

    public static boolean shouldOpenSelectedOutput(boolean selectingOutput, boolean plainItem) {
        return selectingOutput && plainItem;
    }

    public static boolean shouldOpen(boolean plainItem, boolean craftable, boolean emptyCarried,
                                     boolean viewOnlyCraftable, long storedAmount,
                                     int mouseButton, ClickType clickType, boolean movingRegion) {
        if (!plainItem || !craftable || !emptyCarried || movingRegion) return false;
        return clickType == ClickType.CLONE || clickType == ClickType.PICKUP && mouseButton == 0
                && (viewOnlyCraftable || storedAmount == 0);
    }
}
