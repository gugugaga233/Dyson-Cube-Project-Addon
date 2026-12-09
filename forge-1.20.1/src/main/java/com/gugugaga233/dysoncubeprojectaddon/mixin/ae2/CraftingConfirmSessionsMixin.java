package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonMultiCraftingCpuLogic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "appeng.menu.me.crafting.CraftConfirmMenu", remap = false)
public abstract class CraftingConfirmSessionsMixin {
    @Shadow
    private ICraftingPlan result;

    @Redirect(method = "cpuMatches", at = @At(value = "INVOKE",
            target = "Lappeng/api/networking/crafting/ICraftingCPU;isBusy()Z"))
    private boolean isUnavailable(ICraftingCPU cpu) {
        return cpu.isBusy() && !(cpu instanceof CraftingCPUCluster cluster
                && cluster.craftingLogic instanceof DysonMultiCraftingCpuLogic multi && multi.canJoin(result));
    }
}
