package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.LockCraftingMode;
import appeng.api.config.Settings;
import appeng.api.crafting.IPatternDetails;
import appeng.api.implementations.blockentities.ICraftingMachine;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.blockentity.crafting.MolecularAssemblerBlockEntity;
import appeng.api.stacks.AEItemKey;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import appeng.crafting.pattern.AECraftingPattern;
import appeng.helpers.patternprovider.PatternProviderLogic;
import appeng.me.service.CraftingService;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchRecipe;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchRecipeCatalog;
import com.gugugaga233.dysoncubeprojectaddon.mixin.ae2.DysonWorkbenchProviderAccessor;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.level.Level;

public final class DysonWorkbenchPatterns {
    private DysonWorkbenchPatterns() {
    }

    public static boolean isWorkbenchPlan(ICraftingPlan plan) {
        return plan != null && !plan.simulation()
                && !plan.patternTimes().isEmpty()
                && plan.patternTimes().entrySet().stream().allMatch(entry -> entry.getValue() > 0
                && entry.getKey().getDefinition() != null
                && entry.getKey().getDefinition().get(appeng.api.ids.AEComponents
                .ENCODED_CRAFTING_PATTERN) != null);
    }

    public static boolean isWorkbenchPlan(ICraftingPlan plan, Level level, IGrid grid,
                                          CraftingService service) {
        if (!isWorkbenchPlan(plan) || level == null || grid == null || service == null) return false;
        return plan.patternTimes().keySet().stream().allMatch(pattern -> {
            var recipe = describe(pattern, level);
            return recipe != null && service.getCraftingFor(recipe.output()).contains(pattern);
        });
    }

    public static WorkbenchRecipe<AEItemKey> describe(IPatternDetails details, Level level) {
        if (level == null || details == null || details.getDefinition() == null) return null;
        if (details instanceof CompressionPatternDetails) return describeCompression(details, level);
        var encoded = details.getDefinition().get(appeng.api.ids.AEComponents.ENCODED_CRAFTING_PATTERN);
        if (encoded == null || !DysonPatternCodec.bindingMatches(
                details.getDefinition(), encoded.recipeId(), "crafting")) return null;
        var holder = level.getRecipeManager().byKey(encoded.recipeId()).orElse(null);
        if (holder == null || !(holder.value() instanceof CraftingRecipe recipe)) return null;
        boolean compression = recipe.getClass() == CompressionRecipe.class;
        if (!compression && !WorkbenchRecipeCatalog.hasStaticResult(recipe, level.registryAccess())) return null;
        AECraftingPattern current;
        try {
            current = details instanceof AECraftingPattern crafting
                    ? crafting : new AECraftingPattern(details.getDefinition(), level);
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            return null;
        }
        if (current.getOutputs().size() != 1 || !current.getOutputs().equals(details.getOutputs())) return null;
        var output = current.getPrimaryOutput();
        if (!(output.what() instanceof AEItemKey outputKey) || output.amount() <= 0
                || output.amount() > Integer.MAX_VALUE
                || !safeItem(outputKey)) return null;
        List<ItemStack> grid = new ArrayList<>(current.getSparseInputs().size());
        for (var input : current.getSparseInputs()) {
            if (input == null) {
                grid.add(ItemStack.EMPTY);
                continue;
            }
            if (!(input.what() instanceof AEItemKey key) || input.amount() != 1 || !safeItem(key)
                    || key.toStack().hasCraftingRemainingItem()) return null;
            grid.add(key.toStack());
        }
        Map<AEItemKey, CraftingQuantity> inputs = declaredInputs(
                current.getSparseInputs(), details.getInputs());
        if (inputs == null || grid.size() != 9) return null;
        if (compression && (inputs.size() != 1 || ((CompressionRecipe) recipe).baseOnly()
                && inputs.keySet().stream().anyMatch(DysonStorageCellRules::hasCustomComponents))) return null;
        ItemStack expected = outputKey.toStack();
        expected.setCount((int) output.amount());
        if (!matchesResult(recipe, grid, expected, level.registryAccess(), level)) return null;
        String identity = encoded.recipeId() + "/" + inputs.entrySet().stream()
                .map(entry -> BatchItemIdentity.token(entry.getKey()) + "=" + entry.getValue()).sorted()
                .collect(java.util.stream.Collectors.joining(","));
        identity += "/" + BatchItemIdentity.token(outputKey);
        return new WorkbenchRecipe<>(identity, outputKey, CraftingQuantity.of(output.amount()), inputs, true);
    }

    private static WorkbenchRecipe<AEItemKey> describeCompression(IPatternDetails details, Level level) {
        CompressionPatternDetails current = CompressionPatternDetails.decode(details.getDefinition(), level);
        if (current == null || !current.getOutputs().equals(details.getOutputs())) return null;
        var declared = details.getInputs();
        if (declared.length != 1 || declared[0] == null || declared[0].getMultiplier() != 9) return null;
        var choices = declared[0].getPossibleInputs();
        var expected = current.getInputs()[0].getPossibleInputs()[0];
        if (choices.length != 1 || choices[0] == null || !choices[0].equals(expected)
                || declared[0].getRemainingKey(expected.what()) != null
                || !(expected.what() instanceof AEItemKey input) || !safeItem(input)
                || !(current.getPrimaryOutput().what() instanceof AEItemKey output) || !safeItem(output)) return null;
        return new WorkbenchRecipe<>("dyson-compression/" + compressionPlannerKey(input) + "/"
                + compressionPlannerKey(output), output, CraftingQuantity.one(),
                Map.of(input, CraftingQuantity.of(9)), true);
    }

    private static String compressionPlannerKey(AEItemKey key) {
        ItemStack stack = key.toStack();
        return key.getId() + "/" + CompressedItem.getLevel(stack) + "/"
                + stack.get(DCPAttachments.SOLAR_SAIL.get()) + "/"
                + stack.get(DCPAttachments.BEAM.get());
    }

    static Map<AEItemKey, CraftingQuantity> declaredInputs(
            List<GenericStack> sparseInputs, IPatternDetails.IInput[] declaredInputs) {
        if (sparseInputs == null || sparseInputs.size() != 9 || declaredInputs == null) return null;
        Map<AEItemKey, CraftingQuantity> encoded = new LinkedHashMap<>();
        for (var sparse : sparseInputs) {
            if (sparse == null) continue;
            if (!(sparse.what() instanceof AEItemKey key) || sparse.amount() != 1 || !safeItem(key)
                    || key.toStack().hasCraftingRemainingItem()) return null;
            encoded.merge(key, CraftingQuantity.one(), CraftingQuantity::add);
        }
        if (encoded.isEmpty()) return null;

        Map<AEItemKey, CraftingQuantity> declared = new LinkedHashMap<>();
        for (var input : declaredInputs) {
            if (input == null || input.getMultiplier() <= 0) return null;
            var choices = input.getPossibleInputs();
            if (choices == null || choices.length == 0 || choices[0] == null || choices[0].amount() <= 0
                    || !(choices[0].what() instanceof AEItemKey key)
                    || input.getRemainingKey(key) != null || key.toStack().hasCraftingRemainingItem()
                    || !safeItem(key)) return null;
            CraftingQuantity amount = CraftingQuantity.of(choices[0].amount())
                    .multiply(CraftingQuantity.of(input.getMultiplier()));
            declared.merge(key, amount, CraftingQuantity::add);
        }
        return encoded.equals(declared) ? Map.copyOf(encoded) : null;
    }

    static boolean matchesResult(CraftingRecipe recipe, List<ItemStack> sparseInputs,
                                 ItemStack expected, HolderLookup.Provider registries, Level level) {
        if (sparseInputs.size() != 9 || expected.isEmpty()) return false;
        CraftingInput input = CraftingInput.ofPositioned(3, 3, sparseInputs).input();
        if (!recipe.matches(input, level)) return false;
        ItemStack actual = recipe.assemble(input, registries);
        return ItemStack.matches(actual, expected)
                && recipe.getRemainingItems(input).stream().allMatch(ItemStack::isEmpty);
    }

    private static boolean safeItem(AEItemKey key) {
        return BatchItemIdentity.isSupportedOutput(key);
    }

    public static MolecularAssemblerBlockEntity assembler(
            IGrid grid, CraftingService service, IPatternDetails pattern) {
        return assembler(grid, service, pattern, true);
    }

    public static boolean hasWorkbenchProvider(
            IGrid grid, CraftingService service, IPatternDetails pattern) {
        return provider(grid, service, pattern, false) != null;
    }

    public static boolean pushPattern(IGrid grid, CraftingService service, Level level,
                                      IPatternDetails pattern, KeyCounter[] inputs) {
        if (grid == null || service == null || pattern == null || inputs == null
                || describe(pattern, level) == null) return false;
        for (var candidate : service.getProviders(pattern)) {
            if (!(candidate instanceof PatternProviderLogic logic)
                    || !(candidate instanceof DysonWorkbenchProviderAccessor access)
                    || logic.getGrid() != grid || !access.dcpAddon$getNode().isActive()
                    || logic.isBusy() || !logic.getAvailablePatterns().contains(pattern)
                    || logic.getConfigManager().getSetting(Settings.LOCK_CRAFTING_MODE) != LockCraftingMode.NONE
                    || logic.getCraftingLockedReason() != LockCraftingMode.NONE) continue;
            var host = access.dcpAddon$getHost().getBlockEntity();
            Level hostLevel = host.getLevel();
            if (hostLevel == null || host.isRemoved() || !hostLevel.hasChunkAt(host.getBlockPos())) continue;
            for (var side : access.dcpAddon$getActiveSides()) {
                var position = host.getBlockPos().relative(side);
                if (!hostLevel.hasChunkAt(position)) continue;
                var target = hostLevel.getBlockEntity(position);
                if (target == null || target.getClass() != MolecularAssemblerBlockEntity.class) continue;
                var assembler = (MolecularAssemblerBlockEntity) target;
                if (assembler.isRemoved() || !assembler.getMainNode().isActive()
                        || assembler.getMainNode().getGrid() != grid || !assembler.acceptsPlans()
                        || !assembler.getInternalInventory().isEmpty()) continue;
                ICraftingMachine machine = ICraftingMachine.of(assembler, side.getOpposite());
                if (machine != null && machine.acceptsPlans()
                        && machine.pushPattern(pattern, inputs, side.getOpposite())) {
                    access.dcpAddon$onPushPatternSuccess(pattern);
                    return true;
                }
            }
        }
        return false;
    }

    public static PatternProviderLogic provider(
            IGrid grid, CraftingService service, IPatternDetails pattern, boolean requireIdle) {
        if (grid == null || service == null || pattern == null) return null;
        for (var provider : service.getProviders(pattern)) {
            if (!(provider instanceof PatternProviderLogic logic)
                    || !(provider instanceof DysonWorkbenchProviderAccessor access)) continue;
            if (logic.getGrid() != grid || !access.dcpAddon$getNode().isActive()
                    || requireIdle && logic.isBusy()
                    || !logic.getAvailablePatterns().contains(pattern)
                    || logic.getConfigManager().getSetting(Settings.LOCK_CRAFTING_MODE) != LockCraftingMode.NONE
                    || logic.getCraftingLockedReason() != LockCraftingMode.NONE) continue;
            var host = access.dcpAddon$getHost().getBlockEntity();
            Level level = host.getLevel();
            if (level == null || host.isRemoved() || !level.hasChunkAt(host.getBlockPos())) continue;
            if (findAssembler(grid, access, requireIdle) != null) return logic;
        }
        return null;
    }

    private static MolecularAssemblerBlockEntity assembler(
            IGrid grid, CraftingService service, IPatternDetails pattern, boolean requireIdle) {
        PatternProviderLogic provider = provider(grid, service, pattern, requireIdle);
        if (provider == null) return null;
        for (var candidate : service.getProviders(pattern)) {
            if (!(candidate instanceof PatternProviderLogic logic) || logic != provider
                    || !(candidate instanceof DysonWorkbenchProviderAccessor access)) continue;
            MolecularAssemblerBlockEntity assembler = findAssembler(grid, access, requireIdle);
            if (assembler != null) return assembler;
        }
        return null;
    }

    private static MolecularAssemblerBlockEntity findAssembler(
            IGrid grid, DysonWorkbenchProviderAccessor access,
            boolean requireIdle) {
        var host = access.dcpAddon$getHost().getBlockEntity();
        Level level = host.getLevel();
        if (level == null || host.isRemoved() || !level.hasChunkAt(host.getBlockPos())) return null;
        for (var side : access.dcpAddon$getActiveSides()) {
            var position = host.getBlockPos().relative(side);
            if (!level.hasChunkAt(position)) continue;
            var target = level.getBlockEntity(position);
            if (target == null || target.getClass() != MolecularAssemblerBlockEntity.class) continue;
            var assembler = (MolecularAssemblerBlockEntity) target;
            if (!assembler.isRemoved() && assembler.getMainNode().isActive()
                    && assembler.getMainNode().getGrid() == grid && assembler.acceptsPlans()
                    && (!requireIdle || assembler.getInternalInventory().isEmpty())
                    && ICraftingMachine.of(assembler, side.getOpposite()) != null) return assembler;
        }
        return null;
    }

    public static Function<AEItemKey, List<WorkbenchRecipe<AEItemKey>>> loader(
            Level level, IGrid grid, Map<AEItemKey, CraftingQuantity> available) {
        if (level == null || grid == null) return ignored -> List.of();
        var service = grid.getCraftingService();
        return output -> {
            List<WorkbenchRecipe<AEItemKey>> result = new ArrayList<>();
            for (var pattern : service.getCraftingFor(output)) {
                var recipe = describe(pattern, level);
                if (recipe != null && recipe.output().equals(output) && result.stream().noneMatch(existing ->
                        existing.outputAmount().equals(recipe.outputAmount())
                                && existing.inputs().equals(recipe.inputs()))) result.add(recipe);
            }
            return List.copyOf(result);
        };
    }
}
