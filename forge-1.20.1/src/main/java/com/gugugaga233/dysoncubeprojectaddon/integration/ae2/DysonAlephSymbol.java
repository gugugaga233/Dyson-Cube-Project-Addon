package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import net.minecraft.network.chat.Component;

public final class DysonAlephSymbol {
    public static final String MARKER = "dysoncubeproject_addon:aleph";

    private DysonAlephSymbol() {}

    public static Component create() {
        return Component.literal("ℵ₀").withStyle(style ->
                style.withColor(0xFFFFFF).withBold(true).withInsertion(MARKER));
    }
}
