package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonMultiCraftingCpuLogic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = CraftingBlockEntity.class, remap = false)
public abstract class DysonCraftingBreakSessionsMixin {
    @Shadow private CraftingCPUCluster cluster;

    @Inject(method = "breakCluster", at = @At("HEAD"), require = 1)
    private void dcpAddon$refundSessions(CallbackInfo ci) {
        var block = (CraftingBlockEntity) (Object) this;
        if (cluster != null && cluster.craftingLogic instanceof DysonMultiCraftingCpuLogic sessions
                && block.getLevel() != null && !block.getLevel().isClientSide()) {
            sessions.breakSessions(block.getLevel(), block.getBlockPos());
        }
    }
}
