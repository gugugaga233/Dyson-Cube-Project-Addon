package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingSimulationRequester;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.networking.IGrid;
import appeng.crafting.execution.CraftingSubmitResult;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.service.CraftingService;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonWorkbenchBatchExecutor;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonMultiCraftingCpuLogic;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonWorkbenchParallelBridge;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.NetworkWorkbenchCraftingPlan;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.Comparator;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(value = CraftingService.class, remap = false)
public abstract class DysonCraftingServiceSessionsMixin {
    @Shadow @Final private IGrid grid;

    @WrapMethod(method = "beginCraftingCalculation")
    private Future<ICraftingPlan> dcpAddon$planMountedDysonInputs(
            Level level, ICraftingSimulationRequester requester, AEKey output, long amount,
            appeng.api.networking.crafting.CalculationStrategy strategy,
            Operation<Future<ICraftingPlan>> original) {
        var source = dcpAddon$playerSource(requester, grid);
        if (source != null) {
            var direct = DysonWorkbenchBatchExecutor.calculateNormalPlan(
                    level, grid, source, output, amount);
            if (direct != null) return CompletableFuture.completedFuture(direct);
        }
        return original.call(level, requester, output, amount, strategy);
    }

    @WrapMethod(method = "submitJob")
    private ICraftingSubmitResult dcpAddon$submitMountedDysonInputs(
            ICraftingPlan plan, ICraftingRequester requester, ICraftingCPU selectedCpu,
            boolean prioritizePower, IActionSource source,
            Operation<ICraftingSubmitResult> original) {
        if (!(plan instanceof NetworkWorkbenchCraftingPlan direct)) {
            return original.call(plan, requester, selectedCpu, prioritizePower, source);
        }
        if (!dcpAddon$canSubmitMountedBatch(direct, requester, source)) {
            return CraftingSubmitResult.INCOMPLETE_PLAN;
        }
        if (selectedCpu != null) {
            return selectedCpu instanceof CraftingCPUCluster cluster && dcpAddon$canHostBatch(cluster, direct)
                    ? cluster.submitJob(grid, direct, source, null) : CraftingSubmitResult.NO_CPU_FOUND;
        }
        Comparator<CraftingCPUCluster> performance = Comparator
                .comparingInt(CraftingCPUCluster::getCoProcessors);
        if (prioritizePower) performance = performance.reversed();
        performance = performance.thenComparingLong(CraftingCPUCluster::getAvailableStorage);
        Comparator<CraftingCPUCluster> preference = Comparator
                .comparing((CraftingCPUCluster cpu) -> cpu.isPreferredFor(source)).reversed();
        CraftingCPUCluster selected = grid.getCraftingService().getCpus().stream()
                .filter(CraftingCPUCluster.class::isInstance)
                .map(CraftingCPUCluster.class::cast)
                .filter(this::dcpAddon$canRunDirect)
                .filter(cpu -> cpu.canBeAutoSelectedFor(source))
                .filter(cpu -> ((DysonMultiCraftingCpuLogic) cpu.craftingLogic).canSubmit(direct))
                .sorted(preference.thenComparing(performance))
                .findFirst().orElse(null);
        return selected == null ? CraftingSubmitResult.NO_CPU_FOUND
                : selected.submitJob(grid, direct, source, null);
    }

    private boolean dcpAddon$canSubmitMountedBatch(NetworkWorkbenchCraftingPlan plan,
                                                    ICraftingRequester requester,
                                                    IActionSource source) {
        if (plan == null || plan.grid() != grid || source == null || source.player().isEmpty()) return false;
        if (requester == null) return true;
        var node = requester.getActionableNode();
        return node == null || node.getGrid() == grid;
    }

    private static IActionSource dcpAddon$playerSource(ICraftingSimulationRequester requester, IGrid grid) {
        if (requester == null) return null;
        var source = requester.getActionSource();
        if (source == null || source.player().isEmpty()) return null;
        var node = requester.getGridNode();
        return node == null || node.getGrid() == grid ? source : null;
    }

    private boolean dcpAddon$canRunDirect(CraftingCPUCluster cpu) {
        return cpu.getGrid() == grid && cpu.isActive() && !cpu.isDestroyed()
                && cpu.craftingLogic instanceof DysonMultiCraftingCpuLogic
                && DysonWorkbenchParallelBridge.enabled(cpu, true)
                && DysonWorkbenchBatchExecutor.hasBatchUnits(grid);
    }

    private boolean dcpAddon$canHostBatch(CraftingCPUCluster cpu, NetworkWorkbenchCraftingPlan plan) {
        return cpu.getGrid() == grid && cpu.isActive() && !cpu.isDestroyed()
                && cpu.craftingLogic instanceof DysonMultiCraftingCpuLogic sessions
                && sessions.canSubmit(plan);
    }

    @WrapOperation(method = "findSuitableCraftingCPU", at = @At(value = "INVOKE",
            target = "Lappeng/me/cluster/implementations/CraftingCPUCluster;isBusy()Z"), require = 1)
    private boolean dcpAddon$canJoinBusyCpu(CraftingCPUCluster cpu, Operation<Boolean> original,
                                            @Local(argsOnly = true) ICraftingPlan plan) {
        return original.call(cpu) && !(cpu.craftingLogic instanceof DysonMultiCraftingCpuLogic sessions
                && sessions.canSubmit(plan));
    }
}
