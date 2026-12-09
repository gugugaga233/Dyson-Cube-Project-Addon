package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsTooltip;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Internal, persisted single-operation pattern used to settle a validated crafting plan. */
public final class DysonBatchPatternDetails implements IPatternDetails {
    private static final String DATA_TAG = "DysonBatch";
    private static final String INPUTS_TAG = "Inputs";
    private static final String OUTPUT_TAG = "Output";

    private final AEItemKey definition;
    private final List<GenericStack> inputStacks;
    private final IInput[] inputs;
    private final GenericStack output;

    private DysonBatchPatternDetails(AEItemKey definition, List<GenericStack> inputStacks,
                                     GenericStack output) {
        this.definition = definition;
        this.inputStacks = List.copyOf(inputStacks);
        this.inputs = inputStacks.stream().map(BatchInput::new).toArray(IInput[]::new);
        this.output = output;
    }

    public static DysonBatchPatternDetails create(
            KeyCounter debits, GenericStack output, HolderLookup.Provider registries) {
        Objects.requireNonNull(debits, "debits");
        Objects.requireNonNull(output, "output");
        Objects.requireNonNull(registries, "registries");
        if (!(output.what() instanceof AEItemKey) || output.amount() <= 0 || debits.isEmpty()) {
            return null;
        }

        List<GenericStack> inputStacks = new ArrayList<>(debits.size());
        for (var entry : debits) {
            if (!(entry.getKey() instanceof AEItemKey) || entry.getLongValue() <= 0) {
                return null;
            }
            inputStacks.add(new GenericStack(entry.getKey(), entry.getLongValue()));
        }
        inputStacks.sort((left, right) -> {
            int idOrder = left.what().getId().compareTo(right.what().getId());
            return idOrder != 0 ? idOrder : left.what().toString().compareTo(right.what().toString());
        });

        ItemStack encodedStack = new ItemStack(AE2Integration.DYSON_BATCH_PATTERN.get());
        CompoundTag payload = new CompoundTag();
        ListTag encodedInputs = new ListTag();
        for (GenericStack input : inputStacks) {
            encodedInputs.add(GenericStack.writeTag(registries, input));
        }
        payload.put(INPUTS_TAG, encodedInputs);
        payload.put(OUTPUT_TAG, GenericStack.writeTag(registries, output));
        CompoundTag customDataTag = new CompoundTag();
        customDataTag.put(DATA_TAG, payload);
        encodedStack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                CustomData.of(customDataTag));

        AEItemKey definition = AEItemKey.of(encodedStack);
        return definition == null ? null : new DysonBatchPatternDetails(definition, inputStacks, output);
    }

    @Nullable
    public static DysonBatchPatternDetails decode(AEItemKey definition, Level level) {
        if (!definition.is(AE2Integration.DYSON_BATCH_PATTERN.get())) {
            return null;
        }
        CustomData customData = definition.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if (customData == null) {
            return null;
        }
        CompoundTag customTag = customData.copyTag();
        if (!customTag.contains(DATA_TAG, CompoundTag.TAG_COMPOUND)) {
            return null;
        }

        CompoundTag payload = customTag.getCompound(DATA_TAG);
        ListTag encodedInputs = payload.getList(INPUTS_TAG, CompoundTag.TAG_COMPOUND);
        GenericStack output = GenericStack.readTag(level.registryAccess(), payload.getCompound(OUTPUT_TAG));
        if (output == null || !(output.what() instanceof AEItemKey) || output.amount() <= 0
                || encodedInputs.isEmpty()) {
            return null;
        }

        List<GenericStack> inputStacks = new ArrayList<>(encodedInputs.size());
        for (int index = 0; index < encodedInputs.size(); index++) {
            GenericStack input = GenericStack.readTag(
                    level.registryAccess(), encodedInputs.getCompound(index));
            if (input == null || !(input.what() instanceof AEItemKey) || input.amount() <= 0) {
                return null;
            }
            inputStacks.add(input);
        }
        return new DysonBatchPatternDetails(definition, inputStacks, output);
    }

    @Override
    public AEItemKey getDefinition() {
        return definition;
    }

    @Override
    public IInput[] getInputs() {
        return inputs.clone();
    }

    @Override
    public List<GenericStack> getOutputs() {
        return List.of(output);
    }

    public List<GenericStack> inputStacks() {
        return inputStacks;
    }

    public GenericStack output() {
        return output;
    }

    @Override
    public PatternDetailsTooltip getTooltip(Level level, TooltipFlag flag) {
        PatternDetailsTooltip tooltip = new PatternDetailsTooltip(
                Component.translatable("tooltip.dysoncubeproject_addon.dyson_batch_pattern"));
        tooltip.addInputsAndOutputs(this);
        return tooltip;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof DysonBatchPatternDetails details
                && definition.equals(details.definition);
    }

    @Override
    public int hashCode() {
        return definition.hashCode();
    }

    private static final class BatchInput implements IInput {
        private final GenericStack stack;
        private final GenericStack[] possibleInputs;

        private BatchInput(GenericStack stack) {
            this.stack = stack;
            this.possibleInputs = new GenericStack[]{new GenericStack(stack.what(), 1)};
        }

        @Override
        public GenericStack[] getPossibleInputs() {
            return possibleInputs.clone();
        }

        @Override
        public long getMultiplier() {
            return stack.amount();
        }

        @Override
        public boolean isValid(AEKey input, Level level) {
            return stack.what().equals(input);
        }

        @Override
        public AEKey getRemainingKey(AEKey template) {
            return null;
        }
    }
}
