package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.world.item.Item;
import appeng.block.crafting.ICraftingUnitType;

/**
 * AE2 CPU unit values owned by this addon.
 *
 * <p>The symbolic capability is deliberately separate from the finite AE2 values. AE2's
 * public CPU contract is long/int based, so a unit must not return a primitive infinity
 * sentinel and call it an actual infinite capacity.</p>
 */
public final class DysonCraftingUnitType implements ICraftingUnitType {
    public static final long MAX_STORAGE_BYTES = Long.MAX_VALUE;
    public static final int AE2_MAX_THREADS_PER_UNIT = 16;

    private final Supplier<Item> item;
    private final long storageBytes;
    private final int acceleratorThreads;
    private final Capability capability;

    public DysonCraftingUnitType(Supplier<Item> item, Capability capability) {
        this.item = Objects.requireNonNull(item, "item");
        this.capability = Objects.requireNonNull(capability, "capability");
        this.storageBytes = capability == Capability.CRAFTING
                ? MAX_STORAGE_BYTES : 0L;
        this.acceleratorThreads = capability == Capability.PARALLEL
                ? AE2_MAX_THREADS_PER_UNIT : 0;
    }

    @Override
    public long getStorageBytes() {
        return storageBytes;
    }

    @Override
    public int getAcceleratorThreads() {
        return acceleratorThreads;
    }

    @Override
    public Item getItemFromType() {
        return item.get();
    }

    public Capability capability() {
        return capability;
    }

    public boolean isSymbolicCrafting() {
        return capability == Capability.CRAFTING;
    }

    public boolean isSymbolicParallel() {
        return capability == Capability.PARALLEL;
    }

    public enum Capability {
        CRAFTING,
        PARALLEL
    }
}
