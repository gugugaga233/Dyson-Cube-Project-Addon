package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import java.util.Map;
import java.util.Objects;

/** Keeps AE2's original reservation and result while replacing recipe operations with one task. */
public final class DysonBatchCraftingPlan implements ICraftingPlan {
    private final ICraftingPlan source;
    private final DysonBatchPatternDetails batchPattern;
    private final KeyCounter emittedItems;
    private final Map<IPatternDetails, Long> patternTimes;

    public DysonBatchCraftingPlan(ICraftingPlan source, DysonBatchPatternDetails batchPattern) {
        this.source = Objects.requireNonNull(source, "source");
        this.batchPattern = Objects.requireNonNull(batchPattern, "batchPattern");
        this.emittedItems = new KeyCounter();
        this.emittedItems.add(batchPattern.output().what(), batchPattern.output().amount());
        this.patternTimes = Map.of(batchPattern, 1L);
    }

    @Override
    public GenericStack finalOutput() {
        return source.finalOutput();
    }

    @Override
    public long bytes() {
        return source.bytes();
    }

    @Override
    public boolean simulation() {
        return source.simulation();
    }

    @Override
    public boolean multiplePaths() {
        return false;
    }

    @Override
    public KeyCounter usedItems() {
        return source.usedItems();
    }

    @Override
    public KeyCounter emittedItems() {
        return emittedItems;
    }

    @Override
    public KeyCounter missingItems() {
        return source.missingItems();
    }

    @Override
    public Map<IPatternDetails, Long> patternTimes() {
        return patternTimes;
    }
}
