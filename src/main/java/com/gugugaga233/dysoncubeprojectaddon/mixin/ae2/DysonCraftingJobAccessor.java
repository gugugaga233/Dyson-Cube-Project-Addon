package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.crafting.execution.ExecutingCraftingJob;
import appeng.crafting.inv.ListCraftingInventory;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(value = ExecutingCraftingJob.class, remap = false)
public interface DysonCraftingJobAccessor {
    @Accessor("tasks")
    Map<IPatternDetails, Object> dcpAddon$getTasks();

    @Accessor("waitingFor")
    ListCraftingInventory dcpAddon$getWaitingFor();
}
