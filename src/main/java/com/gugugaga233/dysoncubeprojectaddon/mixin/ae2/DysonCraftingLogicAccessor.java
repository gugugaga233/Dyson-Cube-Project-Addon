package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.crafting.execution.CraftingCpuLogic;
import appeng.crafting.execution.ExecutingCraftingJob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(value = CraftingCpuLogic.class, remap = false)
public interface DysonCraftingLogicAccessor {
    @Accessor("job")
    ExecutingCraftingJob dcpAddon$getJob();

    @Accessor("cantStoreItems")
    void dcpAddon$setCantStoreItems(boolean cantStore);
}
