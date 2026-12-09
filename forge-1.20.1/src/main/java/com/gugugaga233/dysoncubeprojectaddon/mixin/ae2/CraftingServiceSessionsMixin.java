package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.UnsuitableCpus;
import appeng.api.networking.security.IActionSource;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonMultiCraftingCpuLogic;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "appeng.me.service.CraftingService", remap = false)
public abstract class CraftingServiceSessionsMixin {
    @Redirect(method = "findSuitableCraftingCPU", at = @At(value = "INVOKE",
            target = "Lappeng/me/cluster/implementations/CraftingCPUCluster;isBusy()Z"))
    private boolean isUnavailable(CraftingCPUCluster cpu, ICraftingPlan plan, boolean prioritizePower,
                                  IActionSource source, MutableObject<UnsuitableCpus> unsuitable) {
        return cpu.isBusy() && !(cpu.craftingLogic instanceof DysonMultiCraftingCpuLogic multi && multi.canJoin(plan));
    }
}
