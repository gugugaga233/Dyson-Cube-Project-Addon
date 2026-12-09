package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.*;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.crafting.IPatternDetails;
import appeng.api.implementations.blockentities.PatternContainerGroup;
import appeng.api.inventories.InternalInventory;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.pattern.CraftingPatternItem;
import appeng.crafting.pattern.ProcessingPatternItem;
import appeng.helpers.patternprovider.PatternContainer;
import appeng.me.service.CraftingService;
import appeng.util.inv.AppEngInternalInventory;
import com.gugugaga233.dysoncubeprojectaddon.ForgeVanillaBootstrapExtension;
import com.gugugaga233.dysoncubeprojectaddon.TestItems;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingPlanSession;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchBatchPlanner;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchRecipe;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapedRecipe;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ForgeVanillaBootstrapExtension.class)
class DysonWorkbenchPatternsTest {
    @Test
    void verifiedVanillaRecipesNetOnlyIronNuggetsAndIronBlocks() {
        var ingotRecipe = recipe("iron_ingot_from_nuggets", Items.IRON_NUGGET, Items.IRON_INGOT);
        var blockRecipe = recipe("iron_block", Items.IRON_INGOT, Items.IRON_BLOCK);
        var ingot = DysonWorkbenchPatterns.verify(
                DysonWorkbenchPatterns.encode(ingotRecipe, filled(Items.IRON_NUGGET), RegistryAccess.EMPTY, null),
                Map.of(ingotRecipe.getId(), ingotRecipe)::get, RegistryAccess.EMPTY, null);
        var block = DysonWorkbenchPatterns.verify(
                DysonWorkbenchPatterns.encode(blockRecipe, filled(Items.IRON_INGOT), RegistryAccess.EMPTY, null),
                Map.of(blockRecipe.getId(), blockRecipe)::get, RegistryAccess.EMPTY, null);
        assertNotNull(ingot);
        assertNotNull(block);

        var ironNugget = AEItemKey.of(Items.IRON_NUGGET);
        var planner = new WorkbenchBatchPlanner<AEItemKey>(key -> key.equals(ingot.output()) ? List.of(ingot)
                : key.equals(block.output()) ? List.of(block) : List.of());
        var plan = planner.plan(block.output(), CraftingQuantity.of(2), Map.of(ironNugget, CraftingQuantity.of(162)),
                new CraftingPlanSession<>(100, 2_000_000_000L)).compile();
        assertEquals(Map.of(ironNugget, CraftingQuantity.of(162)), plan.inputDebits());
        assertEquals(Map.of(block.output(), CraftingQuantity.of(2)), plan.finalOutputs());
    }

    @Test
    void replacementAndForgedOutputAndInvalidInputsCannotPassProof() {
        var ingot = recipe("iron_ingot_from_nuggets", Items.IRON_NUGGET, Items.IRON_INGOT);
        var replacement = recipe("iron_ingot_from_nuggets", Items.IRON_NUGGET, Items.DIAMOND);
        var valid = DysonWorkbenchPatterns.encode(ingot, filled(Items.IRON_NUGGET), RegistryAccess.EMPTY, null);
        assertNotNull(valid);
        assertNull(DysonWorkbenchPatterns.verify(valid, Map.of(ingot.getId(), replacement)::get,
                RegistryAccess.EMPTY, null));
        assertNull(DysonWorkbenchPatterns.verify(valid, ignored -> null, RegistryAccess.EMPTY, null));
        valid.put("output", new ItemStack(Items.DIAMOND).save(new CompoundTag()));
        assertNull(DysonWorkbenchPatterns.verify(valid, Map.of(ingot.getId(), ingot)::get,
                RegistryAccess.EMPTY, null));
        assertNull(DysonWorkbenchPatterns.encode(ingot, filled(Items.DIRT), RegistryAccess.EMPTY, null));
        assertNull(DysonWorkbenchPatterns.encode(recipe("with_container", Items.WATER_BUCKET, Items.IRON_INGOT),
                filled(Items.WATER_BUCKET), RegistryAccess.EMPTY, null));
        assertNull(DysonWorkbenchPatterns.encode(recipe("with_tool", Items.IRON_PICKAXE, Items.IRON_INGOT),
                filled(Items.IRON_PICKAXE), RegistryAccess.EMPTY, null));
    }

    @Test
    void nativeWorkbenchInputsMustMatchTheCurrentBoundRecipeAndOutput() {
        var recipe = recipe("native_nuggets", Items.IRON_NUGGET, Items.IRON_INGOT);
        var inputs = new appeng.api.stacks.GenericStack[9];
        var nugget = AEItemKey.of(Items.IRON_NUGGET);
        var ingot = AEItemKey.of(Items.IRON_INGOT);
        Arrays.fill(inputs, new appeng.api.stacks.GenericStack(nugget, 1));
        var output = new appeng.api.stacks.GenericStack(ingot, 1);
        var result = DysonWorkbenchPatterns.verifyPublishedCrafting(recipe.getId(), inputs, output, ingot,
                Map.of(recipe.getId(), recipe)::get, RegistryAccess.EMPTY, null);
        assertNotNull(result);
        assertEquals(Map.of(nugget, CraftingQuantity.of(9)), result.inputs());
        assertNull(DysonWorkbenchPatterns.verifyPublishedCrafting(recipe.getId(), inputs, output, ingot,
                ignored -> null, RegistryAccess.EMPTY, null));
        var replacement = recipe("native_nuggets", Items.IRON_NUGGET, Items.DIAMOND);
        assertNull(DysonWorkbenchPatterns.verifyPublishedCrafting(recipe.getId(), inputs, output, ingot,
                ignored -> replacement, RegistryAccess.EMPTY, null));
        inputs[8] = new appeng.api.stacks.GenericStack(nugget, 2);
        assertNull(DysonWorkbenchPatterns.verifyPublishedCrafting(recipe.getId(), inputs, output, ingot,
                ignored -> recipe, RegistryAccess.EMPTY, null));
    }

    @Test
    void recognizesDifferentHostsAndDelegatedPublishersThroughTheAeIndex() throws ReflectiveOperationException {
        ForgeVanillaBootstrapExtension.ensureAeKeyTypes();
        var crafting = TestItems.register("provider_workbench_pattern", () -> new CraftingPatternItem(new Item.Properties()));
        var processing = TestItems.register("provider_processing_pattern", () -> new ProcessingPatternItem(new Item.Properties()));
        var ingot = recipe("provider_ingot", Items.IRON_NUGGET, Items.IRON_INGOT);
        var block = recipe("provider_block", Items.IRON_INGOT, Items.IRON_BLOCK);
        var network = new PatternNetwork(Map.of(ingot.getId(), ingot, block.getId(), block));
        var first = new PatternHost(network.grid);
        var second = new CombinedProvider(network.grid);
        var nugget = AEItemKey.of(Items.IRON_NUGGET);
        var ingotKey = AEItemKey.of(Items.IRON_INGOT);
        var blockKey = AEItemKey.of(Items.IRON_BLOCK);
        first.inventory.setItemDirect(0, crafting.encode(ingot, filled(Items.IRON_NUGGET), new ItemStack(Items.IRON_INGOT), false, false));
        second.getTerminalPatternInventory().setItemDirect(0, crafting.encode(block, filled(Items.IRON_INGOT), new ItemStack(Items.IRON_BLOCK), false, false));
        var ingotPublication = processing(processing, nugget, 9, new GenericStack[]{new GenericStack(ingotKey, 1)});
        var blockPublication = processing(processing, ingotKey, 9, new GenericStack[]{new GenericStack(blockKey, 1)});
        var delegate = new TestProvider();
        delegate.patterns = List.of(ingotPublication);
        second.patterns = List.of(blockPublication);
        var ingotNode = network.add(first, delegate, () -> true, network.grid);
        network.add(second, second, () -> true, network.grid);
        var loader = network.loader();
        assertEquals(Set.of(ingotKey, blockKey), loader.indexedPatterns(key -> true));
        assertEquals(Set.of(blockKey), loader.indexedPatterns(blockKey::equals));
        var material = DysonWorkbenchBatchExecutor.planMaterials(blockKey, CraftingQuantity.of(2), Map.of(), loader);
        assertEquals(Map.of(nugget, CraftingQuantity.of(162)), material.plan().missingInputs());
        var compiled = DysonWorkbenchBatchExecutor.planNewOutput(blockKey, CraftingQuantity.of(2),
                Map.of(nugget, CraftingQuantity.of(162)), network.loader());
        assertEquals(Map.of(nugget, CraftingQuantity.of(162)), compiled.inputDebits());
        assertEquals(Map.of(blockKey, CraftingQuantity.of(2)), compiled.finalOutputs());

        first.inventory.setItemDirect(0, ItemStack.EMPTY);
        assertEquals(Set.of(blockKey), network.loader().indexedPatterns(key -> true));
        assertTrue(network.loader().apply(ingotKey).isEmpty());
        first.inventory.setItemDirect(0, crafting.encode(ingot, filled(Items.IRON_NUGGET), new ItemStack(Items.IRON_INGOT), false, false));
        network.service.removeNode(ingotNode);
        assertTrue(network.loader().apply(ingotKey).isEmpty());
    }

    @Test
    void rejectsUnprovenProcessingPatternsAndInvalidWorkbenchRecipes() throws ReflectiveOperationException {
        ForgeVanillaBootstrapExtension.ensureAeKeyTypes();
        var crafting = TestItems.register("proof_workbench_pattern", () -> new CraftingPatternItem(new Item.Properties()));
        var processing = TestItems.register("proof_processing_pattern", () -> new ProcessingPatternItem(new Item.Properties()));
        var ingot = recipe("proof_ingot", Items.IRON_NUGGET, Items.IRON_INGOT);
        var network = new PatternNetwork(Map.of(ingot.getId(), ingot));
        var host = new PatternHost(network.grid);
        var delegate = new TestProvider();
        var active = new AtomicBoolean(true);
        var ingotKey = AEItemKey.of(Items.IRON_INGOT);
        var nugget = AEItemKey.of(Items.IRON_NUGGET);
        var outputs = new GenericStack[]{new GenericStack(ingotKey, 1)};
        var correct = processing(processing, nugget, 9, outputs);
        delegate.patterns = List.of(correct);
        var node = network.add(host, delegate, active::get, network.grid);
        var original = crafting.encode(ingot, filled(Items.IRON_NUGGET), new ItemStack(Items.IRON_INGOT), false, false);
        assertTrue(network.loader().apply(ingotKey).isEmpty());
        host.inventory.setItemDirect(0, original);

        var alien = new TestProvider();
        alien.patterns = List.of(correct);
        var foreign = new PatternNetwork(Map.of());
        network.add(new PatternHost(foreign.grid), alien, () -> true, foreign.grid);
        active.set(false);
        assertTrue(network.loader().apply(ingotKey).isEmpty());
        assertTrue(network.loader().indexedPatterns(key -> true).isEmpty());
        active.set(true);
        assertFalse(network.loader().apply(ingotKey).isEmpty());

        var anotherHost = new TestProvider();
        anotherHost.patterns = List.of(correct);
        network.add(new PatternHost(network.grid), anotherHost, () -> true, network.grid);
        network.service.removeNode(node);
        assertTrue(network.loader().apply(ingotKey).isEmpty());

        var cheaper = processing(processing, nugget, 1, outputs);
        var moreOutput = processing(processing, nugget, 9, new GenericStack[]{new GenericStack(ingotKey, 2)});
        var forged = processing(processing, nugget, 9, new GenericStack[]{new GenericStack(AEItemKey.of(Items.DIAMOND), 1)});
        delegate.patterns = List.of(cheaper, moreOutput, forged);
        network.service.addNode(node, null);
        assertTrue(network.loader().indexedPatterns(key -> true).isEmpty());

        delegate.patterns = List.of(correct);
        network.service.refreshNodeCraftingProvider(node);
        network.recipes.put(ingot.getId(), recipe("proof_ingot", Items.IRON_NUGGET, Items.DIAMOND));
        assertTrue(network.loader().apply(ingotKey).isEmpty());
        for (Item unsafe : List.of(Items.WATER_BUCKET, Items.IRON_PICKAXE)) {
            var unsafeRecipe = recipe("proof_ingot", unsafe, Items.IRON_INGOT);
            network.recipes.put(ingot.getId(), unsafeRecipe);
            host.inventory.setItemDirect(0, crafting.encode(unsafeRecipe, filled(unsafe), new ItemStack(Items.IRON_INGOT), false, false));
            delegate.patterns = List.of(processing(processing, AEItemKey.of(unsafe), 9, outputs));
            network.service.refreshNodeCraftingProvider(node);
            assertTrue(network.loader().apply(ingotKey).isEmpty());
        }
    }

    @Test
    void publishedLegacyCompressionIsOnlyUsableWithCurrentRealRecipe() {
        var compressed = TestItems.compressed("dysoncubeproject:test_legacy_workbench_compressed");
        var patternItem = TestItems.register("test_legacy_workbench_pattern",
                () -> new CompressionPatternItem(new net.minecraft.world.item.Item.Properties()));
        var input = CompressedItem.withLevel(compressed, BigInteger.valueOf(74));
        var patternStack = new ItemStack(patternItem);
        com.gugugaga233.dysoncubeprojectaddon.DCPAttachments.AE2_COMPRESSION_TARGET.set(patternStack, input);
        var pattern = CompressionPatternDetails.decode(AEItemKey.of(patternStack), null);
        var output = AEItemKey.of(CompressedItem.withLevel(compressed, BigInteger.valueOf(75)));
        var recipe = new CompressionRecipe(new ResourceLocation("dcp_test", "legacy_workbench"),
                CraftingBookCategory.MISC, compressed);
        var verified = DysonWorkbenchPatterns.verifyPublishedCompression(pattern, output, null, frame -> {
            assertEquals(9, frame.getContainerSize());
            for (int slot = 0; slot < 9; slot++) assertTrue(ItemStack.matches(input, frame.getItem(slot)));
            return recipe;
        });
        assertNotNull(verified);
        assertEquals(Map.of(AEItemKey.of(input), CraftingQuantity.of(9)), verified.inputs());
        assertNull(DysonWorkbenchPatterns.verifyPublishedCompression(pattern, output, null, frame -> null));
        assertNull(DysonWorkbenchPatterns.verifyPublishedCompression(pattern, output, null,
                frame -> recipe("replacement", Items.DIRT, Items.DIAMOND)));
    }

    @Test
    void highCompressionReadsVerifiedPatternsAndLayeredLeafRequirements() {
        var compressed = TestItems.compressed("dysoncubeproject:test_workbench_compressed");
        var baseRecipe = new CompressionRecipe(new ResourceLocation("dcp_test", "workbench_base"),
                CraftingBookCategory.MISC, compressed, Optional.of(Items.IRON_INGOT), true);
        var tierRecipe = new CompressionRecipe(new ResourceLocation("dcp_test", "workbench_tier"),
                CraftingBookCategory.MISC, compressed);
        var recipes = Map.of(baseRecipe.getId(), baseRecipe, tierRecipe.getId(), tierRecipe);
        Map<AEItemKey, CompoundTag> declarations = new HashMap<>();
        for (int tier = 1; tier <= 100; tier++) {
            var pattern = tier == 1 ? baseRecipe : tierRecipe;
            var input = tier == 1 ? new ItemStack(Items.IRON_INGOT)
                    : CompressedItem.withLevel(compressed, BigInteger.valueOf(tier - 1L));
            var slots = new ItemStack[9];
            Arrays.setAll(slots, ignored -> input.copy());
            var encoded = DysonWorkbenchPatterns.encode(pattern, slots, RegistryAccess.EMPTY, null);
            assertNotNull(encoded);
            declarations.put(AEItemKey.of(CompressedItem.withLevel(compressed, BigInteger.valueOf(tier))), encoded);
        }
        var source = AEItemKey.of(Items.IRON_INGOT);
        var firstTier = AEItemKey.of(CompressedItem.withLevel(compressed, BigInteger.ONE));
        var secondTier = AEItemKey.of(CompressedItem.withLevel(compressed, BigInteger.TWO));
        assertNotNull(DysonWorkbenchPatterns.verify(declarations.get(secondTier), recipes::get, RegistryAccess.EMPTY, null));
        var spoofed = declarations.get(secondTier).copy();
        var inputs = spoofed.getList("inputs", Tag.TAG_COMPOUND);
        inputs.set(8, new ItemStack(Items.DIRT).save(new CompoundTag()));
        assertNull(DysonWorkbenchPatterns.verify(spoofed, recipes::get, RegistryAccess.EMPTY, null));
        assertNull(DysonWorkbenchPatterns.verify(declarations.get(firstTier), ignored -> tierRecipe,
                RegistryAccess.EMPTY, null));
        var badOutput = declarations.get(secondTier).copy();
        badOutput.put("output", declarations.get(firstTier).getCompound("output").copy());
        assertNull(DysonWorkbenchPatterns.verify(badOutput, recipes::get, RegistryAccess.EMPTY, null));
        for (int tier : new int[]{75, 100}) {
            var quantity = BatchQuantityInput.parse(tier == 75 ? "1e(1e1000)" : "1e100");
            var target = AEItemKey.of(CompressedItem.withLevel(compressed, BigInteger.valueOf(tier)));
            Function<AEItemKey, List<WorkbenchRecipe<AEItemKey>>> loader = key -> {
                var recipe = DysonWorkbenchPatterns.verify(declarations.get(key), recipes::get, RegistryAccess.EMPTY, null);
                return recipe == null ? List.of() : List.of(recipe);
            };
            var material = DysonWorkbenchBatchExecutor.planMaterials(target, quantity, Map.of(), loader);
            var plan = material.plan();
            assertEquals(1, plan.missingInputs().size());
            var required = plan.missingInputs().get(source);
            assertTrue(required.compareTo(quantity) > 0);
            assertEquals(Map.of("dyson-compression-chain/" + tier, quantity), plan.recipeOperations());
            assertTrue(material.materials().stream().anyMatch(row -> row.key().equals(source)
                    && row.needed().equals(required)));
            var compiled = DysonWorkbenchBatchExecutor.planNewOutput(target, quantity, Map.of(source, required), loader);
            assertEquals(Map.of(source, required), compiled.inputDebits());
            assertEquals(Map.of(target, quantity), compiled.finalOutputs());
        }
    }

    @Test
    void hundredThousandPhysicalDeclarationsAcrossFourProvidersUseCurrentRecipes() {
        var compressed = TestItems.compressed("dysoncubeproject:test_indexed_compressed");
        var base = new CompressionRecipe(new ResourceLocation("dcp_test", "indexed_base"),
                CraftingBookCategory.MISC, compressed, Optional.of(Items.IRON_INGOT), true);
        var step = new CompressionRecipe(new ResourceLocation("dcp_test", "indexed_step"),
                CraftingBookCategory.MISC, compressed);
        var recipes = new HashMap<>(Map.of(base.getId(), base, step.getId(), step));
        var providers = List.of(new DysonWorkbenchPatternIndex(), new DysonWorkbenchPatternIndex(),
                new DysonWorkbenchPatternIndex(), new DysonWorkbenchPatternIndex());
        CompoundTag saved = null;
        long publishStarted = System.nanoTime();
        for (int tier = 1; tier <= 100_000; tier++) {
            var recipe = tier == 1 ? base : step;
            var input = tier == 1 ? new ItemStack(Items.IRON_INGOT)
                    : CompressedItem.withLevel(compressed, BigInteger.valueOf(tier - 1L));
            var slots = new ItemStack[9];
            Arrays.fill(slots, input);
            var encoded = DysonWorkbenchPatterns.encode(recipe, slots, RegistryAccess.EMPTY, null);
            assertNotNull(encoded);
            providers.get((tier - 1) % 4).set((tier - 1) / 4, encoded);
            if (tier == 50_000) saved = encoded;
        }
        double publishMs = (System.nanoTime() - publishStarted) / 1_000_000d;
        var loader = new DysonWorkbenchPatterns.Loader(providers, recipes::get, RegistryAccess.EMPTY, null);
        var source = AEItemKey.of(Items.IRON_INGOT);
        var target = AEItemKey.of(CompressedItem.withLevel(compressed, BigInteger.valueOf(100_000)));
        var quantity = BatchQuantityInput.parse("1e(1e1000)");
        var plan = DysonWorkbenchBatchExecutor.planMaterials(target, quantity, Map.of(), loader);
        var required = plan.plan().missingInputs().get(source);
        assertNotNull(required);
        assertTrue(required.compareTo(quantity) > 0);
        assertTrue(com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils
                .getCompactCraftingAmount(required.toFluxValue()).matches("[0-9.]+E\\(.+\\)"));
        long[] requests = new long[100];
        var stock = Map.of(source, required);
        for (int repeat = 0; repeat < requests.length; repeat++) {
            long started = System.nanoTime();
            var compiled = DysonWorkbenchBatchExecutor.planNewOutput(target, quantity, stock, loader);
            requests[repeat] = System.nanoTime() - started;
            assertEquals(stock, compiled.inputDebits());
            assertEquals(Map.of(target, quantity), compiled.finalOutputs());
        }
        Arrays.sort(requests);
        System.out.printf("100000 declarations published in %.2f ms, order p95 %.3f ms, maximum %.3f ms%n",
                publishMs, requests[94] / 1_000_000d, requests[99] / 1_000_000d);
        assertNull(loader.compressionBase(AEItemKey.of(CompressedItem.withLevel(
                compressed, BigInteger.valueOf(100_001L))), stock));
        assertNull(loader.compressionBase(target, Map.of(
                AEItemKey.of(CompressedItem.withLevel(compressed, BigInteger.valueOf(50_000L))),
                CraftingQuantity.one())));
        assertNull(new DysonWorkbenchPatterns.Loader(providers.subList(0, 3), recipes::get,
                RegistryAccess.EMPTY, null).compressionBase(target, stock));
        recipes.remove(step.getId());
        assertNull(loader.compressionBase(target, stock));
        recipes.put(step.getId(), new CompressionRecipe(step.getId(), CraftingBookCategory.MISC,
                compressed, Optional.of(Items.DIRT), true));
        assertNull(loader.compressionBase(target, stock));
        recipes.put(step.getId(), step);
        var provider = providers.get(3);
        provider.set(12_499, null);
        assertNull(loader.compressionBase(target, stock));
        assertNotNull(saved);
        var forged = saved.copy();
        forged.getList("inputs", Tag.TAG_COMPOUND).set(8, new ItemStack(Items.DIRT).save(new CompoundTag()));
        provider.set(12_499, forged);
        assertNull(loader.compressionBase(target, stock));
        provider.set(12_499, saved);
        assertEquals(source, loader.compressionBase(target, stock));
        provider.set(32_767, saved);
        provider.set(12_499, null);
        assertEquals(source, loader.compressionBase(target, stock));
        provider.set(32_767, null);
        assertNull(loader.compressionBase(target, stock));
    }

    @Test
    void providerInventoryPreservesHighSlotsAndSearchesCompressionTier() {
        var inventory = new appeng.util.inv.AppEngInternalInventory(DysonPatternProviderMenu.CAPACITY);
        inventory.setItemDirect(53, new ItemStack(Items.PAPER));
        inventory.setItemDirect(32_767, new ItemStack(Items.IRON_INGOT));
        var saved = new CompoundTag();
        inventory.writeToNBT(saved, "patterns");
        var restored = new appeng.util.inv.AppEngInternalInventory(DysonPatternProviderMenu.CAPACITY);
        restored.readFromNBT(saved, "patterns");
        assertTrue(restored.getStackInSlot(53).is(Items.PAPER));
        assertTrue(restored.getStackInSlot(32_767).is(Items.IRON_INGOT));
        assertTrue(restored.getStackInSlot(54).isEmpty());
        var compressed = TestItems.compressed("dysoncubeproject:test_provider_search_compressed");
        var level = CompressedItem.withLevel(compressed, BigInteger.valueOf(100_000));
        assertTrue(DysonPatternProviderMenu.matches(level, "lv.100000"));
        assertTrue(DysonPatternProviderMenu.matches(level, "等级 100000"));
        assertFalse(DysonPatternProviderMenu.matches(level, "lv.10000"));
    }

    private static ShapedRecipe recipe(String name, Item input, Item output) {
        return new ShapedRecipe(new ResourceLocation("minecraft", name), "",
                CraftingBookCategory.MISC, 3, 3, NonNullList.withSize(9, Ingredient.of(input)),
                new ItemStack(output));
    }

    private static ItemStack[] filled(Item item) {
        var slots = new ItemStack[9];
        Arrays.setAll(slots, ignored -> new ItemStack(item));
        return slots;
    }

    private static final class PatternNetwork {
        private final List<IGridNode> nodes = new ArrayList<>();
        private final Map<ResourceLocation, ShapedRecipe> recipes;
        private final IGrid grid;
        private final CraftingService service;

        PatternNetwork(Map<ResourceLocation, ShapedRecipe> recipes) {
            this.recipes = new HashMap<>(recipes);
            grid = proxy(IGrid.class, (object, method, args) -> switch (method.getName()) {
                case "getNodes" -> nodes;
                case "getCraftingService" -> service();
                default -> throw new UnsupportedOperationException(method.getName());
            });
            var storage = proxy(IStorageService.class, (object, method, args) -> {
                if (method.getName().equals("addGlobalStorageProvider")) return null;
                throw new UnsupportedOperationException(method.getName());
            });
            service = new CraftingService(grid, storage, null);
        }

        private CraftingService service() {
            return service;
        }

        IGridNode add(Object host, ICraftingProvider provider, BooleanSupplier active, IGrid nodeGrid) {
            var node = proxy(IGridNode.class, (object, method, args) -> switch (method.getName()) {
                case "getService" -> args[0] == ICraftingProvider.class ? provider : null;
                case "getOwner" -> host;
                case "getGrid" -> nodeGrid;
                case "isActive" -> active.getAsBoolean();
                case "hashCode" -> System.identityHashCode(object);
                case "equals" -> object == args[0];
                default -> throw new UnsupportedOperationException(method.getName());
            });
            nodes.add(node);
            service.addNode(node, null);
            return node;
        }

        DysonWorkbenchPatterns.Loader loader() {
            return new DysonWorkbenchPatterns.Loader(List.of(), recipes::get, RegistryAccess.EMPTY, null, grid);
        }
    }

    private record PatternHost(IGrid getGrid, InternalInventory inventory) implements PatternContainer {
        PatternHost(IGrid grid) {
            this(grid, new AppEngInternalInventory(2));
        }

        @Override
        public InternalInventory getTerminalPatternInventory() {
            return inventory;
        }

        @Override
        public PatternContainerGroup getTerminalGroup() {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isVisibleInTerminal() {
            return false;
        }
    }

    private static class TestProvider implements ICraftingProvider {
        List<IPatternDetails> patterns = List.of();

        @Override
        public List<IPatternDetails> getAvailablePatterns() {
            return patterns;
        }

        @Override
        public boolean pushPattern(IPatternDetails pattern, KeyCounter[] inputs) {
            throw new AssertionError("Dyson orders must not dispatch to AE providers");
        }

        @Override
        public boolean isBusy() {
            return false;
        }
    }

    private static final class CombinedProvider extends TestProvider implements PatternContainer {
        private final PatternHost host;

        CombinedProvider(IGrid grid) {
            host = new PatternHost(grid);
        }

        @Override
        public IGrid getGrid() {
            return host.getGrid();
        }

        @Override
        public InternalInventory getTerminalPatternInventory() {
            return host.inventory();
        }

        @Override
        public PatternContainerGroup getTerminalGroup() {
            return host.getTerminalGroup();
        }
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static IPatternDetails processing(ProcessingPatternItem item, AEItemKey input, long amount,
                                              GenericStack[] outputs) {
        var pattern = item.decode(item.encode(new GenericStack[]{new GenericStack(input, amount)}, outputs), null, false);
        assertNotNull(pattern);
        return pattern;
    }
}
