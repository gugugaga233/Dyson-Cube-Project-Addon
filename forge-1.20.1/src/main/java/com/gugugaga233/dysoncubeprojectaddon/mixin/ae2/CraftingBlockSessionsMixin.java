package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonMultiCraftingCpuLogic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "appeng.blockentity.crafting.CraftingBlockEntity", remap = false)
public abstract class CraftingBlockSessionsMixin {
    @Redirect(method = "breakCluster", at = @At(value = "INVOKE",
            target = "Lappeng/me/cluster/implementations/CraftingCPUCluster;cancelJob()V"))
    private void returnOrderInventory(CraftingCPUCluster cpu) {
        var host = (CraftingBlockEntity) (Object) this;
        var level = host.getLevel();
        if (level != null && !level.isClientSide && cpu.craftingLogic instanceof DysonMultiCraftingCpuLogic multi) {
            multi.breakOrders(level, host.getBlockPos());
        }
        cpu.cancelJob();
    }
}
