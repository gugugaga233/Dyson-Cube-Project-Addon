package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.stacks.GenericStack;
import appeng.crafting.pattern.AECraftingPattern;
import appeng.crafting.pattern.AEProcessingPattern;
import appeng.helpers.IPatternTerminalLogicHost;
import appeng.parts.encoding.EncodingMode;
import appeng.parts.encoding.PatternEncodingLogic;
import appeng.util.ConfigInventory;
import appeng.util.inv.AppEngInternalInventory;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public final class DysonPatternEncodingLogic extends PatternEncodingLogic {
    private final IPatternTerminalLogicHost owner;
    private ResourceLocation selectedRecipe;

    public DysonPatternEncodingLogic(IPatternTerminalLogicHost host) {
        super(host);
        owner = host;
    }

    @Override
    public void onChangeInventory(AppEngInternalInventory inventory, int slot) {
        ItemStack stack = inventory.getStackInSlot(slot);
        if (inventory != getEncodedPatternInv()) {
            super.onChangeInventory(inventory, slot);
            return;
        }
        if (!DysonPatternCodec.isDedicated(stack)) {
            selectedRecipe = null;
            super.onChangeInventory(inventory, slot);
            return;
        }
        if (!loadDedicatedPattern(stack)) {
            selectedRecipe = null;
        }
    }

    boolean loadDedicatedPattern(ItemStack stack) {
        var details = DysonPatternCodec.decode(stack, owner.getLevel());
        if (details instanceof AECraftingPattern crafting) {
            setMode(EncodingMode.CRAFTING);
            setSubstitution(crafting.canSubstitute());
            setFluidSubstitution(crafting.canSubstituteFluids());
            fill(getEncodedInputInv(), crafting.getSparseInputs());
            fill(getEncodedOutputInv(), crafting.getSparseOutputs());
        } else if (details instanceof AEProcessingPattern processing) {
            setMode(EncodingMode.PROCESSING);
            fill(getEncodedInputInv(), processing.getSparseInputs());
            fill(getEncodedOutputInv(), processing.getSparseOutputs());
        } else {
            return false;
        }
        var binding = DysonPatternCodec.binding(stack);
        selectedRecipe = binding == null ? null : binding.recipeId();
        saveChanges();
        return true;
    }

    @Override
    public void setMode(EncodingMode mode) {
        if (mode == EncodingMode.CRAFTING || mode == EncodingMode.PROCESSING) super.setMode(mode);
    }

    static void fill(ConfigInventory inventory, List<GenericStack> stacks) {
        inventory.beginBatch();
        try {
            for (int slot = 0; slot < inventory.size(); slot++) {
                inventory.setStack(slot, slot < stacks.size() ? stacks.get(slot) : null);
            }
        } finally {
            inventory.endBatch();
        }
    }

    public ResourceLocation selectedRecipe() {
        return selectedRecipe;
    }

    public void selectRecipe(ResourceLocation recipe) {
        selectedRecipe = recipe;
        saveChanges();
    }

    @Override
    public void readFromNBT(CompoundTag data, HolderLookup.Provider registries) {
        super.readFromNBT(data, registries);
        if (getMode() != EncodingMode.CRAFTING && getMode() != EncodingMode.PROCESSING) {
            super.setMode(EncodingMode.CRAFTING);
        }
        String saved = data.getString("dysonSelectedRecipe");
        selectedRecipe = saved.isBlank() ? null : ResourceLocation.tryParse(saved);
    }

    @Override
    public void writeToNBT(CompoundTag data, HolderLookup.Provider registries) {
        super.writeToNBT(data, registries);
        if (selectedRecipe != null) data.putString("dysonSelectedRecipe", selectedRecipe.toString());
        else data.remove("dysonSelectedRecipe");
    }
}
