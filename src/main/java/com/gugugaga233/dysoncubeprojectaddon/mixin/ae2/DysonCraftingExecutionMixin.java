package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.api.networking.energy.IEnergyService;
import appeng.crafting.execution.CraftingCpuLogic;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.service.CraftingService;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCraftingCapacity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonWorkbenchParallelBridge;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonMultiCraftingCpuLogic;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(value = CraftingCpuLogic.class, remap = false)
public abstract class DysonCraftingExecutionMixin {
    @Shadow @Final private CraftingCPUCluster cluster;

    @ModifyExpressionValue(method = "tickCraftingLogic", at = @At(value = "INVOKE",
            target = "Lappeng/me/cluster/implementations/CraftingCPUCluster;getCoProcessors()I"),
            remap = false, require = 1)
    private int dcpAddon$avoidAllowanceOverflow(int coProcessors) {
        return DysonCraftingCapacity.coProcessorsBeforeAllowanceIncrement(coProcessors);
    }

    @WrapMethod(method = "executeCrafting")
    private int dcpAddon$executeWorkbenchBatch(int maxPatterns, CraftingService service,
                                              IEnergyService energy, Level level,
                                              Operation<Integer> original) {
        var sessions = cluster.craftingLogic instanceof DysonMultiCraftingCpuLogic multi ? multi : null;
        if (sessions != null) maxPatterns = sessions.dispatchBudget(maxPatterns);
        if (maxPatterns <= 0) return 0;
        int batches = DysonWorkbenchParallelBridge.execute(
                (CraftingCpuLogic) (Object) this, cluster, maxPatterns, service, energy, level);
        int dispatched = batches > 0 ? batches : original.call(maxPatterns, service, energy, level);
        if (sessions != null) sessions.recordDispatch(dispatched);
        return dispatched;
    }
}
