package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.core.definitions.AEItems;
import appeng.parts.encoding.EncodingMode;
import appeng.util.ConfigInventory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;

public final class DysonPatternEncoder {
    private DysonPatternEncoder() {
    }

    public static ItemStack encodeCurrent(ServerLevel level, DysonPatternEncodingLogic logic, Item item) {
        if (level == null || logic == null) return ItemStack.EMPTY;
        if (logic.getMode() == EncodingMode.CRAFTING) {
            ItemStack[] inputs = new ItemStack[9];
            for (int slot = 0; slot < inputs.length; slot++) {
                var stack = logic.getEncodedInputInv().getStack(slot);
                if (stack != null && (!(stack.what() instanceof AEItemKey) || stack.amount() != 1)) {
                    return ItemStack.EMPTY;
                }
                inputs[slot] = stack == null ? ItemStack.EMPTY : ((AEItemKey) stack.what()).toStack(1);
            }
            for (int slot = 9; slot < logic.getEncodedInputInv().size(); slot++) {
                if (logic.getEncodedInputInv().getStack(slot) != null) return ItemStack.EMPTY;
            }
            var input = CraftingInput.ofPositioned(3, 3, Arrays.asList(inputs)).input();
            if (logic.selectedRecipe() != null) {
                var selected = level.getRecipeManager().byKey(logic.selectedRecipe()).orElse(null);
                if (selected != null && selected.value() instanceof CraftingRecipe selectedRecipe
                        && selectedRecipe.matches(input, level)) {
                    ItemStack encoded = DysonPatternCodec.encodeCrafting(level,
                            new RecipeHolder<>(selected.id(), selectedRecipe), inputs, logic.isSubstitution(),
                            logic.isFluidSubstitution(), item);
                    if (!encoded.isEmpty()) return encoded;
                }
            }
            var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElse(null);
            return DysonPatternCodec.encodeCrafting(level, recipe, inputs, logic.isSubstitution(),
                    logic.isFluidSubstitution(), item);
        }
        if (logic.getMode() != EncodingMode.PROCESSING) return ItemStack.EMPTY;
        List<GenericStack> inputs = stacks(logic.getEncodedInputInv());
        List<GenericStack> outputs = stacks(logic.getEncodedOutputInv());
        if (inputs.size() != 1 || outputs.size() != 1 || inputs.getFirst().amount() != 1
                || !(inputs.getFirst().what() instanceof AEItemKey input)) return ItemStack.EMPTY;
        if (logic.selectedRecipe() != null) {
            ItemStack encoded = encodeMatchingCooking(level, logic.selectedRecipe(), input, outputs, item);
            if (!encoded.isEmpty()) return encoded;
        }
        var recipeInput = new SingleRecipeInput(input.toStack(1));
        LinkedHashSet<ResourceLocation> candidateIds = new LinkedHashSet<>();
        level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, recipeInput, level)
                .ifPresent(recipe -> candidateIds.add(recipe.id()));
        level.getRecipeManager().getRecipeFor(RecipeType.BLASTING, recipeInput, level)
                .ifPresent(recipe -> candidateIds.add(recipe.id()));
        candidateIds.remove(logic.selectedRecipe());
        for (ResourceLocation candidateId : candidateIds) {
            ItemStack encoded = encodeMatchingCooking(level, candidateId, input, outputs, item);
            if (!encoded.isEmpty()) return encoded;
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack encodeMatchingCooking(ServerLevel level, ResourceLocation recipeId,
                                                   AEItemKey input, List<GenericStack> outputs, Item item) {
        var recipe = level.getRecipeManager().byKey(recipeId).orElse(null);
        if (recipe == null) return ItemStack.EMPTY;
        ItemStack encoded = DysonPatternCodec.encodeCooking(level, recipe, input.toStack(1), item);
        var details = DysonPatternCodec.decode(encoded, level);
        return details != null && details.getOutputs().equals(outputs) ? encoded : ItemStack.EMPTY;
    }

    public static boolean selectRecipe(ServerLevel level, DysonPatternEncodingLogic logic,
                                       ResourceLocation recipeId, List<ItemStack> inputs, Item item) {
        if (level == null || logic == null || recipeId == null || inputs == null
                || inputs.isEmpty() || inputs.size() > 9
                || inputs.stream().anyMatch(stack -> stack == null
                || !stack.isEmpty() && stack.getCount() != 1)) return false;
        RecipeHolder<?> holder = level.getRecipeManager().byKey(recipeId).orElse(null);
        if (holder == null) return false;
        ItemStack encoded = ItemStack.EMPTY;
        if (holder.value() instanceof CraftingRecipe recipe && inputs.size() == 9) {
            encoded = DysonPatternCodec.encodeCrafting(level, new RecipeHolder<>(holder.id(), recipe),
                    inputs.toArray(ItemStack[]::new), logic.isSubstitution(), logic.isFluidSubstitution(), item);
        } else if (inputs.size() == 1) {
            encoded = DysonPatternCodec.encodeCooking(level, holder, inputs.getFirst(), item);
        }
        return !encoded.isEmpty() && logic.loadDedicatedPattern(encoded);
    }

    public static boolean commitEncoding(ServerLevel level, DysonPatternEncodingLogic logic, ItemStack encoded) {
        if (logic == null || encoded == null || encoded.getCount() != 1
                || DysonPatternCodec.decode(encoded, level) == null) return false;
        var output = logic.getEncodedPatternInv();
        ItemStack previous = output.getStackInSlot(0);
        ResourceLocation previousItemId = BuiltInRegistries.ITEM.getKey(previous.getItem());
        boolean nativePattern = previousItemId.equals(AEItems.CRAFTING_PATTERN.id())
                || previousItemId.equals(AEItems.PROCESSING_PATTERN.id())
                || previousItemId.equals(AEItems.SMITHING_TABLE_PATTERN.id())
                || previousItemId.equals(AEItems.STONECUTTING_PATTERN.id());
        boolean reusable = !previous.isEmpty() && (AEItems.BLANK_PATTERN.is(previous)
                || nativePattern && PatternDetailsHelper.decodePattern(previous, level) != null
                || DysonPatternCodec.decode(previous, level) != null);
        if (!previous.isEmpty() && (!reusable || previous.getCount() != 1)) return false;
        if (previous.isEmpty()) {
            var blank = logic.getBlankPatternInv();
            if (!AEItems.BLANK_PATTERN.is(blank.getStackInSlot(0))
                    || blank.extractItem(0, 1, true).getCount() != 1) return false;
            blank.extractItem(0, 1, false);
        }
        output.setItemDirect(0, encoded.copy());
        return true;
    }

    private static List<GenericStack> stacks(ConfigInventory inventory) {
        List<GenericStack> stacks = new ArrayList<>();
        for (int slot = 0; slot < inventory.size(); slot++) {
            var stack = inventory.getStack(slot);
            if (stack != null) stacks.add(stack);
        }
        return stacks;
    }
}
