package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(targets = "appeng.crafting.execution.ExecutingCraftingJob$TaskProgress", remap = false)
public interface DysonCraftingTaskAccessor {
    @Accessor("value")
    long dcpAddon$getRemaining();

    @Accessor("value")
    void dcpAddon$setRemaining(long remaining);
}
