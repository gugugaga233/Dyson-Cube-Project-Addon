package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.CONTENTS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputInventory;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.registries.GameData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Registers test item cells for adapter type checks")
class DysonOreProcessingCellInputTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ingot");

    @Test
    void readsExactAmountsBeyondLongAndMapsItemEntries() {
        ItemStack stack = new ItemStack(Items.STONE);
        DysonStorageCellInventory inventory = inventory(stack, true, null);
        DysonOreProcessingCellInput input = new DysonOreProcessingCellInput(inventory);
        BigNumber huge = BigNumber.scientific("3.5", "100");
        inventory.insertExact(IRON, huge, false);

        assertTrue(huge.compareTo(BigNumber.valueOf(Long.MAX_VALUE)) > 0);
        assertEquals(0, huge.compareTo(input.getItemAmount(IRON)));
        assertEquals(1, input.itemEntries().size());
        assertEquals(IRON, input.itemEntries().getFirst().id());
        assertEquals(0, huge.compareTo(input.itemEntries().getFirst().amount()));
        assertEquals(DysonStorageCellInventory.Kind.ITEM, inventory.kind());
        assertTrue(inventory.isBulk());
    }

    @Test
    void simulationLeavesContentsAndSaveCallbackUntouchedAndExtractionReturnsAvailableAmount() {
        ItemStack stack = new ItemStack(Items.STONE);
        AtomicInteger saves = new AtomicInteger();
        DysonStorageCellInventory inventory = inventory(stack, false, saves);
        DysonOreProcessingCellInput input = new DysonOreProcessingCellInput(inventory);
        inventory.insertExact(IRON, BigNumber.valueOf(5L), false);
        int savesBeforeSimulation = saves.get();

        assertEquals(0, BigNumber.valueOf(5L).compareTo(
                input.extractItemExact(IRON, BigNumber.valueOf(8L), true)));
        assertEquals(0, BigNumber.valueOf(5L).compareTo(input.getItemAmount(IRON)));
        assertEquals(savesBeforeSimulation, saves.get());

        assertEquals(0, BigNumber.valueOf(5L).compareTo(
                input.extractItemExact(IRON, BigNumber.valueOf(8L), false)));
        assertEquals(0, BigNumber.valueOf(0L).compareTo(input.getItemAmount(IRON)));
        assertEquals(savesBeforeSimulation + 1, saves.get());
    }

    @Test
    void extractionAcceptsDebitAbsorbedByFluxPrecision() {
        ItemStack stack = new ItemStack(Items.STONE);
        DysonStorageCellInventory inventory = inventory(stack, true, null);
        DysonOreProcessingCellInput input = new DysonOreProcessingCellInput(inventory);
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        inventory.insertExact(IRON, huge, false);

        assertEquals(0, BigNumber.valueOf(1L).compareTo(
                input.extractItemExact(IRON, BigNumber.valueOf(1L), false)));
        assertEquals(0, huge.compareTo(input.getItemAmount(IRON)));
    }

    @Test
    void restoresEveryItemAtomicallyAndPreservesTheBatchAcrossReload() {
        ItemStack stack = new ItemStack(Items.STONE);
        AtomicInteger saves = new AtomicInteger();
        DysonStorageCellInventory inventory = inventory(stack, false, saves);
        DysonOreProcessingCellInput input = new DysonOreProcessingCellInput(inventory);
        Map<ResourceLocation, BigNumber> before = new LinkedHashMap<>();
        before.put(IRON, BigNumber.valueOf(17L));
        before.put(GOLD, BigNumber.valueOf(23L));
        assertTrue(inventory.replaceExactAmounts(before));
        input.extractItemExact(IRON, BigNumber.valueOf(17L), false);
        input.extractItemExact(GOLD, BigNumber.valueOf(23L), false);
        int savesBeforeRestore = saves.get();

        assertTrue(input.restoreItems(before));
        assertEquals(savesBeforeRestore + 1, saves.get());
        assertEquals(0, before.get(IRON).compareTo(input.getItemAmount(IRON)));
        assertEquals(0, before.get(GOLD).compareTo(input.getItemAmount(GOLD)));

        DysonOreProcessingCellInput reloaded = new DysonOreProcessingCellInput(
                inventory(stack, false, null));
        assertEquals(0, before.get(IRON).compareTo(reloaded.getItemAmount(IRON)));
        assertEquals(0, before.get(GOLD).compareTo(reloaded.getItemAmount(GOLD)));
        assertEquals(2, reloaded.itemEntries().size());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void batchesExtractionAndRestoreWithOneSaveAndMatchingReloadedBalances(boolean bulk) {
        for (String exponent : List.of("3", "100", "100000000000")) {
            ItemStack stack = new ItemStack(Items.STONE);
            AtomicInteger saves = new AtomicInteger();
            DysonStorageCellInventory inventory = inventory(stack, bulk, saves);
            OreProcessingInputInventory input = new DysonOreProcessingCellInput(inventory);
            BigNumber huge = BigNumber.scientific("1", exponent);
            inventory.insertExact(IRON, huge, false);
            inventory.insertExact(GOLD, BigNumber.valueOf(23L), false);
            Map<ResourceLocation, BigNumber> before = new LinkedHashMap<>();
            before.put(IRON, input.getItemAmount(IRON));
            before.put(GOLD, input.getItemAmount(GOLD));
            CompoundTag savedBefore = stack.get(CONTENTS).copy();
            int savesBefore = saves.get();

            input.beginBatch();
            try {
                assertEquals(0, BigNumber.valueOf(1L).compareTo(
                        input.extractItemExact(IRON, BigNumber.valueOf(1L), false)));
                assertEquals(0, huge.deepCopy().subtract(BigNumber.valueOf(1L))
                        .compareTo(input.getItemAmount(IRON)));
                assertEquals(0, BigNumber.valueOf(7L).compareTo(
                        input.extractItemExact(GOLD, BigNumber.valueOf(7L), false)));
                assertEquals(0, BigNumber.valueOf(16L).compareTo(input.getItemAmount(GOLD)));
                assertEquals(savesBefore, saves.get());
                assertEquals(savedBefore, stack.get(CONTENTS));

                assertTrue(input.restoreItems(before));
                assertEquals(0, before.get(IRON).compareTo(input.getItemAmount(IRON)));
                assertEquals(0, before.get(GOLD).compareTo(input.getItemAmount(GOLD)));
                assertEquals(savesBefore, saves.get());
                assertEquals(savedBefore, stack.get(CONTENTS));
            } finally {
                input.endBatch();
            }

            assertEquals(savesBefore + 1, saves.get());
            OreProcessingInputInventory reloaded = new DysonOreProcessingCellInput(
                    inventory(stack, bulk, null));
            assertEquals(0, before.get(IRON).compareTo(input.getItemAmount(IRON)));
            assertEquals(0, before.get(GOLD).compareTo(input.getItemAmount(GOLD)));
            assertEquals(0, before.get(IRON).compareTo(reloaded.getItemAmount(IRON)));
            assertEquals(0, before.get(GOLD).compareTo(reloaded.getItemAmount(GOLD)));
            assertEquals(2, reloaded.itemEntries().size());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void batchCommitsMultipleExtractionsOnlyAtEnd(boolean bulk) {
        ItemStack stack = new ItemStack(Items.STONE);
        AtomicInteger saves = new AtomicInteger();
        DysonStorageCellInventory inventory = inventory(stack, bulk, saves);
        OreProcessingInputInventory input = new DysonOreProcessingCellInput(inventory);
        BigNumber huge = BigNumber.scientific("3.5", "100");
        BigNumber requested = BigNumber.scientific("2", "100");
        BigNumber remaining = BigNumber.scientific("1.5", "100");
        inventory.insertExact(IRON, huge, false);
        inventory.insertExact(GOLD, BigNumber.valueOf(23L), false);
        int savesBefore = saves.get();

        input.beginBatch();
        try {
            assertEquals(0, requested.compareTo(input.extractItemExact(IRON, requested, false)));
            assertEquals(0, BigNumber.valueOf(7L).compareTo(
                    input.extractItemExact(GOLD, BigNumber.valueOf(7L), false)));
            assertEquals(0, remaining.compareTo(input.getItemAmount(IRON)));
            assertEquals(0, BigNumber.valueOf(16L).compareTo(input.getItemAmount(GOLD)));
            assertEquals(savesBefore, saves.get());
        } finally {
            input.endBatch();
        }

        assertEquals(savesBefore + 1, saves.get());
        OreProcessingInputInventory reloaded = new DysonOreProcessingCellInput(
                inventory(stack, bulk, null));
        assertEquals(0, remaining.compareTo(reloaded.getItemAmount(IRON)));
        assertEquals(0, BigNumber.valueOf(16L).compareTo(reloaded.getItemAmount(GOLD)));
    }

    @Test
    void rejectedRestoreLeavesAllExistingEntriesUnchanged() {
        ItemStack stack = new ItemStack(Items.STONE);
        DysonStorageCellInventory inventory = inventory(stack, false, null);
        DysonOreProcessingCellInput input = new DysonOreProcessingCellInput(inventory);
        Map<ResourceLocation, BigNumber> full = new LinkedHashMap<>();
        for (int index = 0; index < 300; index++) {
            full.put(ResourceLocation.parse("test:resource_" + index), BigNumber.valueOf(1L));
        }
        assertTrue(input.restoreItems(full));

        Map<ResourceLocation, BigNumber> rejected = new LinkedHashMap<>();
        rejected.put(full.keySet().iterator().next(), BigNumber.valueOf(2L));
        rejected.put(ResourceLocation.parse("test:invalid"), BigNumber.valueOf(-3L));

        assertFalse(input.restoreItems(rejected));
        assertEquals(300, input.itemEntries().size());
        assertEquals(0, BigNumber.valueOf(1L).compareTo(
                input.getItemAmount(full.keySet().iterator().next())));
        assertEquals(0, BigNumber.valueOf(0L).compareTo(
                input.getItemAmount(ResourceLocation.parse("test:invalid"))));
    }

    @Test
    void acceptsOnlyDysonItemCellsAndRejectsFluidCells() {
        ItemStack bulkItemCell = cellStack("bulk_item",
                () -> new DysonBulkStorageCellItem(new Item.Properties()));
        ItemStack exactItemCell = cellStack("exact_item",
                () -> new DysonStorageCellItem(new Item.Properties()));
        ItemStack bulkFluidCell = cellStack("bulk_fluid",
                () -> new DysonBulkFluidStorageCellItem(new Item.Properties()));
        ItemStack exactFluidCell = cellStack("exact_fluid",
                () -> new DysonFluidStorageCellItem(new Item.Properties()));

        assertTrue(DysonOreProcessingCellInput.supports(bulkItemCell));
        assertTrue(DysonOreProcessingCellInput.supports(exactItemCell));
        assertFalse(DysonOreProcessingCellInput.supports(bulkFluidCell));
        assertFalse(DysonOreProcessingCellInput.supports(exactFluidCell));
        assertFalse(DysonOreProcessingCellInput.supports(new ItemStack(Items.STONE)));
        assertFalse(DysonOreProcessingCellInput.supports(ItemStack.EMPTY));
        assertFalse(DysonOreProcessingCellInput.supports(null));
        assertNull(DysonOreProcessingCellInput.create(bulkFluidCell, () -> { }));
        assertNull(DysonOreProcessingCellInput.create(exactFluidCell, () -> { }));
        assertNull(DysonOreProcessingCellInput.create(new ItemStack(Items.STONE), () -> { }));
        assertNull(DysonOreProcessingCellInput.create(ItemStack.EMPTY, () -> { }));
    }

    private static DysonStorageCellInventory inventory(
            ItemStack stack, boolean bulk, AtomicInteger saves) {
        return new DysonStorageCellInventory(stack,
                saves == null ? null : () -> saves.incrementAndGet(),
                DysonStorageCellInventory.Kind.ITEM, bulk, CONTENTS);
    }

    private static synchronized ItemStack cellStack(String name, Supplier<Item> itemFactory) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("dyson_ore_input_test", name);
        Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (item == null) {
            GameData.unfreezeData();
            try {
                item = Registry.register(BuiltInRegistries.ITEM, id, itemFactory.get());
            } finally {
                BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                        .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
            }
        }
        return new ItemStack(item);
    }
}
