package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.execution.CraftingCpuHelper;
import appeng.crafting.execution.CraftingCpuLogic;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.service.CraftingService;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.gugugaga233.dysoncubeprojectaddon.mixin.ae2.DysonCraftingJobAccessor;
import com.gugugaga233.dysoncubeprojectaddon.mixin.ae2.DysonCraftingLogicAccessor;
import com.gugugaga233.dysoncubeprojectaddon.mixin.ae2.DysonCraftingTaskAccessor;
import java.util.ArrayList;
import net.minecraft.world.level.Level;

public final class DysonWorkbenchParallelBridge {
    private DysonWorkbenchParallelBridge() {
    }

    public static boolean enabled(CraftingCPUCluster cpu, boolean requireParallel) {
        try {
            if (!DCPConfig.AE_NETWORK_ENABLED.get()) return false;
        } catch (IllegalStateException ignored) {
        }
        if (cpu.isDestroyed() || !cpu.isActive() || cpu.getGrid() == null) return false;
        var blocks = cpu.getBlockEntities();
        while (blocks.hasNext()) {
            var state = blocks.next().getBlockState();
            if (DysonCraftingUnitBlock.isSymbolicParallelUnit(state)
                    || !requireParallel && DysonCraftingUnitBlock.isSymbolicCraftingUnit(state)) return true;
        }
        return false;
    }

    public static int execute(CraftingCpuLogic logic, CraftingCPUCluster cpu, int maxPatterns,
                              CraftingService service, IEnergyService energy, Level level) {
        if (maxPatterns <= 0 || !enabled(cpu, true)
                || !(logic instanceof DysonCraftingLogicAccessor access)) return 0;
        var rawJob = access.dcpAddon$getJob();
        if (!(rawJob instanceof DysonCraftingJobAccessor job) || logic.isJobSuspended()) return 0;
        int batches = 0;
        var inventory = logic.getInventory();
        for (var task : new ArrayList<>(job.dcpAddon$getTasks().entrySet())) {
            if (!(task.getValue() instanceof DysonCraftingTaskAccessor progress)) continue;
            if (progress.dcpAddon$getRemaining() <= 0
                    || DysonWorkbenchPatterns.describe(task.getKey(), level) == null) continue;
            while (batches < maxPatterns && progress.dcpAddon$getRemaining() > 0) {
                KeyCounter expectedOutputs = new KeyCounter();
                KeyCounter expectedContainerItems = new KeyCounter();
                KeyCounter[] craftingContainer = CraftingCpuHelper.extractPatternInputs(
                        task.getKey(), inventory, level, expectedOutputs, expectedContainerItems);
                if (craftingContainer == null) break;
                double patternPower = CraftingCpuHelper.calculatePatternPower(craftingContainer);
                if (!Double.isFinite(patternPower)
                        || energy.extractAEPower(patternPower, Actionable.SIMULATE,
                        PowerMultiplier.CONFIG) < patternPower - 0.01) {
                    CraftingCpuHelper.reinjectPatternInputs(inventory, craftingContainer);
                    break;
                }
                if (!DysonWorkbenchPatterns.pushPattern(cpu.getGrid(), service, level,
                        task.getKey(), craftingContainer)) {
                    CraftingCpuHelper.reinjectPatternInputs(inventory, craftingContainer);
                    break;
                }
                energy.extractAEPower(patternPower, Actionable.MODULATE, PowerMultiplier.CONFIG);
                for (var expectedOutput : expectedOutputs) {
                    job.dcpAddon$getWaitingFor().insert(expectedOutput.getKey(),
                            expectedOutput.getLongValue(), Actionable.MODULATE);
                }
                for (var expectedContainer : expectedContainerItems) {
                    job.dcpAddon$getWaitingFor().insert(expectedContainer.getKey(),
                            expectedContainer.getLongValue(), Actionable.MODULATE);
                }
                progress.dcpAddon$setRemaining(progress.dcpAddon$getRemaining() - 1);
                if (progress.dcpAddon$getRemaining() == 0) {
                    job.dcpAddon$getTasks().remove(task.getKey());
                }
                cpu.markDirty();
                batches++;
                if (access.dcpAddon$getJob() != rawJob) break;
            }
            if (batches > 0) break;
        }
        return batches;
    }
}
