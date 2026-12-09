package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record NetworkWorkbenchCraftingPlan(IGrid grid, CompiledWorkbenchPlan<AEItemKey> execution,
                                           GenericStack finalOutput, UUID requestId) implements ICraftingPlan {
    public NetworkWorkbenchCraftingPlan {
        Objects.requireNonNull(grid, "grid");
        Objects.requireNonNull(execution, "execution");
        Objects.requireNonNull(finalOutput, "finalOutput");
        Objects.requireNonNull(requestId, "requestId");
        if (!execution.target().equals(finalOutput.what()) || finalOutput.amount() <= 0
                || !execution.requestedAmount().equals(CraftingQuantity.of(finalOutput.amount()))
                || !execution.availableTargetAmount().isZero()) {
            throw new IllegalArgumentException("not a new-output workbench plan");
        }
    }

    @Override
    public long bytes() {
        return Math.max(1L, execution.visitedNodes()) * 64L;
    }

    @Override
    public boolean simulation() {
        return false;
    }

    @Override
    public boolean multiplePaths() {
        return false;
    }

    @Override
    public KeyCounter usedItems() {
        return new KeyCounter();
    }

    @Override
    public KeyCounter emittedItems() {
        return new KeyCounter();
    }

    @Override
    public KeyCounter missingItems() {
        return new KeyCounter();
    }

    @Override
    public Map<IPatternDetails, Long> patternTimes() {
        IPatternDetails preview = new IPatternDetails() {
            @Override
            public AEItemKey getDefinition() {
                return null;
            }

            @Override
            public IInput[] getInputs() {
                return new IInput[0];
            }

            @Override
            public List<GenericStack> getOutputs() {
                return List.of(finalOutput);
            }
        };
        return Map.of(preview, 1L);
    }
}
