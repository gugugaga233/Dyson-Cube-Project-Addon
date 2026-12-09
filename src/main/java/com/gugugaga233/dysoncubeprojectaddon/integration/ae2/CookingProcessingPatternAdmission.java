package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.ids.AEComponents;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.crafting.pattern.AEProcessingPattern;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;

public final class CookingProcessingPatternAdmission {
    private static final ResourceLocation ADAPTER_ID =
            ResourceLocation.fromNamespaceAndPath("dysoncubeproject_addon", "vanilla_cooking");

    private CookingProcessingPatternAdmission() {
    }

    public static VerifiedRecipe verify(IPatternDetails details, ServerLevel level,
                                        ResourceLocation recipeId) {
        if (details == null || details.getClass() != AEProcessingPattern.class
                || level == null || recipeId == null || details.getDefinition() == null) return null;
        var definition = details.getDefinition();
        var encoded = definition.get(AEComponents.ENCODED_PROCESSING_PATTERN);
        if (encoded == null) return null;
        GenericStack declaredInput = singleStack(encoded.sparseInputs(), AEProcessingPattern.MAX_INPUT_SLOTS);
        GenericStack declaredOutput = singleStack(encoded.sparseOutputs(), AEProcessingPattern.MAX_OUTPUT_SLOTS);
        if (declaredInput == null || declaredOutput == null) return null;
        if (!(declaredInput.what() instanceof AEItemKey inputKey)
                || !(declaredOutput.what() instanceof AEItemKey outputKey)
                || declaredInput.amount() != 1 || declaredOutput.amount() <= 0
                || declaredOutput.amount() > Integer.MAX_VALUE
                || !BatchItemIdentity.isSupportedOutput(inputKey)
                || !BatchItemIdentity.isSupportedOutput(outputKey)) return null;

        AEProcessingPattern pattern;
        try {
            pattern = new AEProcessingPattern(definition);
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            return null;
        }
        if (!details.getOutputs().equals(pattern.getOutputs())) return null;
        var patternInputs = details.getInputs();
        if (patternInputs == null || patternInputs.length != 1 || patternInputs[0] == null
                || patternInputs[0].getMultiplier() != 1) return null;
        GenericStack[] choices = patternInputs[0].getPossibleInputs();
        if (choices == null || choices.length != 1 || choices[0] == null
                || !choices[0].equals(new GenericStack(inputKey, 1))
                || patternInputs[0].getRemainingKey(inputKey) != null) return null;

        RecipeHolder<?> holder = level.getRecipeManager().byKey(recipeId).orElse(null);
        if (holder == null) return null;
        RecipeKind kind;
        if (holder.value().getClass() == SmeltingRecipe.class
                && holder.value().getType() == RecipeType.SMELTING) {
            kind = RecipeKind.SMELTING;
        } else if (holder.value().getClass() == BlastingRecipe.class
                && holder.value().getType() == RecipeType.BLASTING) {
            kind = RecipeKind.BLASTING;
        } else {
            return null;
        }
        if (!DysonPatternCodec.bindingMatches(definition, recipeId,
                kind == RecipeKind.SMELTING ? "smelting" : "blasting")) return null;
        AbstractCookingRecipe recipe = (AbstractCookingRecipe) holder.value();
        if (recipe.getIngredients().size() != 1 || recipe.getIngredients().getFirst().isCustom()
                || !Float.isFinite(recipe.getExperience()) || recipe.getExperience() < 0.0F
                || recipe.getCookingTime() < 0) return null;
        ItemStack inputStack = inputKey.toStack(1);
        SingleRecipeInput recipeInput = new SingleRecipeInput(inputStack);
        if (!recipe.matches(recipeInput, level)
                || recipe.getRemainingItems(recipeInput).stream().anyMatch(stack -> !stack.isEmpty())) return null;
        ItemStack actualOutput = recipe.assemble(recipeInput, level.registryAccess());
        ItemStack declaredStack = outputKey.toStack((int) declaredOutput.amount());
        if (actualOutput.isEmpty() || !ItemStack.matches(actualOutput, declaredStack)
                || !ItemStack.matches(actualOutput, recipe.getResultItem(level.registryAccess()))) return null;

        return new VerifiedRecipe(level, level.getRecipeManager(), recipe, holder.id(), kind,
                pattern.getDefinition(), inputKey, declaredInput.amount(), outputKey, declaredOutput.amount());
    }

    private static GenericStack singleStack(List<GenericStack> stacks, int maximumSlots) {
        if (stacks == null || stacks.isEmpty() || stacks.size() > maximumSlots) return null;
        GenericStack found = null;
        for (GenericStack stack : stacks) {
            if (stack == null) continue;
            if (found != null || stack.amount() <= 0) return null;
            found = stack;
        }
        return found;
    }

    public enum RecipeKind {
        SMELTING,
        BLASTING
    }

    public static final class VerifiedRecipe {
        private final ServerLevel level;
        private final RecipeManager manager;
        private final AbstractCookingRecipe recipe;
        private final ResourceLocation recipeId;
        private final RecipeKind kind;
        private final AEItemKey patternKey;
        private final AEItemKey input;
        private final long inputAmount;
        private final AEItemKey output;
        private final long outputAmount;
        private final float experiencePerOperation;
        private final int cookingTime;

        private VerifiedRecipe(ServerLevel level, RecipeManager manager, AbstractCookingRecipe recipe,
                               ResourceLocation recipeId, RecipeKind kind, AEItemKey patternKey,
                               AEItemKey input, long inputAmount, AEItemKey output, long outputAmount) {
            this.level = level;
            this.manager = manager;
            this.recipe = recipe;
            this.recipeId = recipeId;
            this.kind = kind;
            this.patternKey = patternKey;
            this.input = input;
            this.inputAmount = inputAmount;
            this.output = output;
            this.outputAmount = outputAmount;
            this.experiencePerOperation = recipe.getExperience();
            this.cookingTime = recipe.getCookingTime();
        }

        public ResourceLocation recipeId() {
            return recipeId;
        }

        public RecipeKind kind() {
            return kind;
        }

        public AEItemKey patternKey() {
            return patternKey;
        }

        public AEItemKey input() {
            return input;
        }

        public long inputAmount() {
            return inputAmount;
        }

        public AEItemKey output() {
            return output;
        }

        public long outputAmount() {
            return outputAmount;
        }

        public ResourceLocation adapterId() {
            return ADAPTER_ID;
        }

        public float experiencePerOperation() {
            return experiencePerOperation;
        }

        public int cookingTime() {
            return cookingTime;
        }

        public boolean matchesCurrentRecipe(IPatternDetails details, ServerLevel level) {
            if (this.level != level || manager != level.getRecipeManager()) return false;
            VerifiedRecipe current = verify(details, level, recipeId);
            return current != null && recipe == current.recipe && kind == current.kind
                    && patternKey.equals(current.patternKey)
                    && input.equals(current.input) && inputAmount == current.inputAmount
                    && output.equals(current.output) && outputAmount == current.outputAmount
                    && Float.compare(experiencePerOperation, current.experiencePerOperation) == 0
                    && cookingTime == current.cookingTime;
        }

    }
}
