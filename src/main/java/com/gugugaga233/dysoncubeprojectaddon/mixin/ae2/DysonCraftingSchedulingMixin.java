package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.crafting.execution.CraftingCpuLogic;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonMultiCraftingCpuLogic;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = CraftingCPUCluster.class, remap = false)
public abstract class DysonCraftingSchedulingMixin {
    @Shadow @Final @Mutable public CraftingCpuLogic craftingLogic;

    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void dcpAddon$installSessions(BlockPos min, BlockPos max, CallbackInfo ci) {
        craftingLogic = new DysonMultiCraftingCpuLogic((CraftingCPUCluster) (Object) this);
    }
}
