package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import net.minecraft.network.chat.Component;

public final class DysonAlephSymbol {
    private DysonAlephSymbol() {
    }

    public static Component create() {
        return symbol();
    }

    public static Component symbol() {
        return Component.literal("ℵ₀").withStyle(style ->
                style.withColor(0xFFFFFF).withBold(true));
    }

    public static Component bracketed() {
        return Component.empty()
                .append(Component.literal(" ["))
                .append(create())
                .append(Component.literal("]"));
    }

}
