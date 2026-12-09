package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.blockentity.crafting.IMolecularAssemblerSupportedPattern;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import java.math.BigInteger;
import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.CraftingContainer;
import java.util.Objects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public final class CompressionPatternDetails implements IMolecularAssemblerSupportedPattern {
    private static final int GRID_SIZE = 9;

    private final AEItemKey definition;
    private final AEItemKey inputKey;
    private final AEItemKey outputKey;
    private final IInput[] inputs;
    private final GenericStack[] outputs;

    private CompressionPatternDetails(AEItemKey definition, AEItemKey inputKey, AEItemKey outputKey) {
        this.definition = definition;
        this.inputKey = inputKey;
        this.outputKey = outputKey;
        this.inputs = new IInput[]{new CompressionInput(inputKey)};
        this.outputs = new GenericStack[]{new GenericStack(outputKey, 1)};
    }

    @Nullable
    public static CompressionPatternDetails decode(AEItemKey definition, Level level) {
        if (!(definition.getItem() instanceof CompressionPatternItem)) {
            return null;
        }

        ItemStack target = DCPAttachments.AE2_COMPRESSION_TARGET.get(definition.getReadOnlyStack());
        if (target == null || target.isEmpty() || !(target.getItem() instanceof CompressedItem)) {
            return null;
        }

        ItemStack input = target.copyWithCount(1);
        BigInteger inputLevel = CompressedItem.getLevel(input);
        if (inputLevel.signum() < 1) {
            return null;
        }

        ItemStack output = input.copy();
        DCPAttachments.COMPRESSION_LEVEL.set(output, inputLevel.add(BigInteger.ONE));
        AEItemKey inputKey = AEItemKey.of(input);
        AEItemKey outputKey = AEItemKey.of(output);
        if (inputKey == null || outputKey == null) {
            return null;
        }
        return new CompressionPatternDetails(definition, inputKey, outputKey);
    }

    @Override
    public AEItemKey getDefinition() {
        return definition;
    }

    @Override
    public IInput[] getInputs() {
        return inputs;
    }

    @Override
    public GenericStack[] getOutputs() {
        return outputs;
    }

    @Override
    public ItemStack assemble(Container input, Level level) {
        if (input.getContainerSize() != GRID_SIZE) {
            return ItemStack.EMPTY;
        }
        for (int slot = 0; slot < input.getContainerSize(); slot++) {
            ItemStack stack = input.getItem(slot);
            if (stack.isEmpty() || !inputKey.matches(stack)) {
                return ItemStack.EMPTY;
            }
        }
        return outputKey.toStack();
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingContainer input) {
        return NonNullList.withSize(input.getContainerSize(), ItemStack.EMPTY);
    }

    @Override
    public boolean isItemValid(int slot, AEItemKey key, Level level) {
        return isSlotEnabled(slot) && inputKey.equals(key);
    }

    @Override
    public boolean isSlotEnabled(int slot) {
        return slot >= 0 && slot < GRID_SIZE;
    }

    @Override
    public void fillCraftingGrid(KeyCounter[] inputs, CraftingGridAccessor grid) {
        if (inputs.length == 0) {
            return;
        }
        KeyCounter available = inputs[0];
        for (int slot = 0; slot < GRID_SIZE && available.get(inputKey) > 0; slot++) {
            grid.set(slot, inputKey.toStack());
            available.remove(inputKey, 1);
        }
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof CompressionPatternDetails details
                && definition.equals(details.definition);
    }

    @Override
    public int hashCode() {
        return definition.hashCode();
    }

    private static final class CompressionInput implements IPatternDetails.IInput {
        private final AEItemKey key;
        private final GenericStack[] possibleInputs;

        private CompressionInput(AEItemKey key) {
            this.key = key;
            this.possibleInputs = new GenericStack[]{new GenericStack(key, 1)};
        }

        @Override
        public GenericStack[] getPossibleInputs() {
            return possibleInputs;
        }

        @Override
        public long getMultiplier() {
            return GRID_SIZE;
        }

        @Override
        public boolean isValid(AEKey input, Level level) {
            return key.equals(input);
        }

        @Override
        public AEKey getRemainingKey(AEKey template) {
            return null;
        }

        @Override
        public boolean equals(Object other) {
            return this == other || other instanceof CompressionInput input && key.equals(input.key);
        }

        @Override
        public int hashCode() {
            return Objects.hash(key, GRID_SIZE);
        }
    }
}

