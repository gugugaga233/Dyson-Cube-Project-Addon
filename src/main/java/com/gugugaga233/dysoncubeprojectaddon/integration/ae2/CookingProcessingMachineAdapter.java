package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.crafting.pattern.AEProcessingPattern;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity.CookingBatchState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class CookingProcessingMachineAdapter {
    private CookingProcessingMachineAdapter() {
    }

    public static Quote quote(OreProcessingHubBlockEntity machine, Player player,
                              IPatternDetails pattern, CraftingQuantity operations) {
        if (machine == null || !(machine.getLevel() instanceof ServerLevel level)
                || pattern == null || pattern.getClass() != AEProcessingPattern.class
                || operations == null || operations.isZero()
                || !operations.isWholeNumber()) return null;
        var encoded = pattern.getDefinition();
        if (encoded == null) return null;
        var processing = encoded.get(appeng.api.ids.AEComponents.ENCODED_PROCESSING_PATTERN);
        if (processing == null) return null;
        AEItemKey input = null;
        for (var stack : processing.sparseInputs()) {
            if (stack == null) continue;
            if (input != null || stack.amount() != 1 || !(stack.what() instanceof AEItemKey key)
                    || !BatchItemIdentity.isSupportedOutput(key)) return null;
            input = key;
        }
        if (input == null) return null;
        var binding = DysonPatternCodec.binding(encoded.toStack());
        CookingBatchState state = machine.previewCookingBatch(player, input.getItem(),
                binding == null ? null : binding.recipeId());
        if (state == null) return null;
        var verified = CookingProcessingPatternAdmission.verify(pattern, level, state.recipe().id());
        if (verified == null || !verified.input().equals(input)
                || level.getRecipeManager().byKey(state.recipe().id())
                .map(holder -> holder.value() != state.recipe().value()).orElse(true)
                || !ItemStack.matches(state.output(), verified.output().toStack((int) verified.outputAmount()))) {
            return null;
        }
        return new Quote(machine, level, state, verified, operations);
    }

    public static final class Quote {
        private final OreProcessingHubBlockEntity machine;
        private final ServerLevel level;
        private final CookingBatchState state;
        private final CookingProcessingPatternAdmission.VerifiedRecipe recipe;
        private final CraftingQuantity operations;
        private final CraftingQuantity outputAmount;
        private final CraftingQuantity energyRequiredFe;
        private final CraftingQuantity missingInput;
        private final CraftingQuantity missingEnergyFe;
        private final boolean quotaExceeded;
        private final boolean parallelExceeded;

        private Quote(OreProcessingHubBlockEntity machine, ServerLevel level, CookingBatchState state,
                      CookingProcessingPatternAdmission.VerifiedRecipe recipe, CraftingQuantity operations) {
            this.machine = machine;
            this.level = level;
            this.state = state;
            this.recipe = recipe;
            this.operations = operations;
            this.outputAmount = CraftingQuantity.from(state.terms().outputAmount(
                    operations.toFluxValue(), (int) recipe.outputAmount()));
            this.energyRequiredFe = CraftingQuantity.from(state.terms().energyCost(operations.toFluxValue()));
            this.missingInput = missing(operations, CraftingQuantity.from(state.available()));
            this.missingEnergyFe = missing(energyRequiredFe, CraftingQuantity.from(state.energy()));
            this.quotaExceeded = missingInput.isZero()
                    && operations.compareTo(CraftingQuantity.from(state.permitted())) > 0;
            this.parallelExceeded = operations.compareTo(
                    CraftingQuantity.from(state.parallelAvailable())) > 0;
        }

        public CookingProcessingPatternAdmission.VerifiedRecipe recipe() { return recipe; }
        public CraftingQuantity inputAmount() { return operations; }
        public CraftingQuantity outputAmount() { return outputAmount; }
        public CraftingQuantity energyRequiredFe() { return energyRequiredFe; }
        public CraftingQuantity missingInput() { return missingInput; }
        public CraftingQuantity missingEnergyFe() { return missingEnergyFe; }
        public OreProcessingHubBlockEntity machine() { return machine; }
        public CookingBatchState state() { return state; }
        public boolean quotaExceeded() { return quotaExceeded; }
        public boolean parallelExceeded() { return parallelExceeded; }

        public boolean isReady() {
            return missingInput.isZero() && missingEnergyFe.isZero() && !quotaExceeded && !parallelExceeded;
        }

        public boolean isReadyAndCurrent(OreProcessingHubBlockEntity machine, Player player,
                                         IPatternDetails pattern) {
            if (this.machine != machine || machine.getLevel() != level || !isReady()
                    || !recipe.matchesCurrentRecipe(pattern, level)) return false;
            return state.matches(machine.previewCookingBatch(player, recipe.input().getItem(), recipe.recipeId()));
        }

        public java.util.UUID reserveParallel(OreProcessingHubBlockEntity machine, Player player,
                                              IPatternDetails pattern) {
            return isReadyAndCurrent(machine, player, pattern)
                    ? machine.reserveCookingParallel(player, recipe.input().getItem(), recipe.recipeId(),
                    operations.toFluxValue()) : null;
        }

        private static CraftingQuantity missing(CraftingQuantity required, CraftingQuantity available) {
            return required.compareTo(available) > 0 ? required.subtract(available) : CraftingQuantity.zero();
        }
    }
}
