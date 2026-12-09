package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.blockentity.crafting.CraftingBlockEntity;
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
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "appeng.me.cluster.implementations.CraftingCPUCluster", remap = false)
public abstract class CraftingCpuCapacityMixin {
    @Shadow
    private long storage;

    @Shadow @Final @Mutable
    public CraftingCpuLogic craftingLogic;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void installCpuSessions(BlockPos min, BlockPos max, CallbackInfo callback) {
        craftingLogic = new DysonMultiCraftingCpuLogic((CraftingCPUCluster) (Object) this);
    }

    @Redirect(method = "addBlockEntity", at = @At(value = "INVOKE",
            target = "Lappeng/blockentity/crafting/CraftingBlockEntity;getStorageBytes()J", ordinal = 1))
    private long boundStorageContribution(CraftingBlockEntity unit) {
        return Math.min(unit.getStorageBytes(), Long.MAX_VALUE - storage);
    }
}
