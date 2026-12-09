package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.ids.AEComponents;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.AEKeyTypes;
import appeng.api.stacks.AEKeyTypesInternal;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.StorageCells;
import appeng.api.storage.cells.CellState;
import appeng.api.storage.cells.IBasicCellItem;
import appeng.api.storage.cells.StorageCell;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.ItemDefinition;
import appeng.me.cells.BasicCellHandler;
import appeng.me.cells.BasicCellInventory;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.DCPContent;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe.DysonExactFluidStorageCellRecipe;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe.DysonExactStorageCellRecipe;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe.DysonFluidStorageCellRecipe;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import com.gugugaga233.dysoncubeprojectaddon.testsupport.TestRuntimeRegistrationContext;
import com.mojang.serialization.Lifecycle;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.SharedConstants;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.GameData;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Uses real Dyson and AE2 item registries and the native storage cell handler")
class DysonCellUpgradeSafetyTest {
    private static boolean addedNativeHandler;

    @BeforeAll
    static void registerRealCells() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TestRuntimeRegistrationContext.ensureInitializedFor(DysonCellUpgradeSafetyTest.class);
        initializeKeyTypes();
        GameData.unfreezeData();
        try {
            for (ItemDefinition<?> definition : List.of(AEItems.FLUID_CELL_256K,
                    AEItems.INVERTER_CARD, AEItems.FUZZY_CARD,
                    AEItems.EQUAL_DISTRIBUTION_CARD, AEItems.VOID_CARD)) {
                registerOriginalFactory(AEItems.DR, BuiltInRegistries.ITEM, definition.id());
            }
            for (String name : List.of("upgrades", "storage_cell_inv",
                    "storage_cell_config_inv", "storage_cell_fuzzy_mode")) {
                registerOriginalFactory(AEComponents.DR, BuiltInRegistries.DATA_COMPONENT_TYPE,
                        ResourceLocation.fromNamespaceAndPath("ae2", name));
            }
        } finally {
            BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                    .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
        }
        if (StorageCells.getHandler(AEItems.FLUID_CELL_256K.stack()) == null) {
            StorageCells.addCellHandler(BasicCellHandler.INSTANCE);
            addedNativeHandler = true;
        }
        assertInstanceOf(BasicCellHandler.class,
                StorageCells.getHandler(AEItems.FLUID_CELL_256K.stack()));
    }

    @AfterAll
    static void restoreNativeHandlerRegistration() throws ReflectiveOperationException {
        if (addedNativeHandler) {
            Field handlers = StorageCells.class.getDeclaredField("handlers");
            handlers.setAccessible(true);
            ((List<?>) handlers.get(null)).remove(BasicCellHandler.INSTANCE);
            addedNativeHandler = false;
        }
    }

    @Test
    void loadedDysonItemCellCanUpgradeAndPreservesEveryComponentAndExactBalance() throws IOException {
        assertLoadedDysonUpgrade(new DysonExactStorageCellRecipe(CraftingBookCategory.MISC),
                AE2Integration.DYSON_STORAGE_CELL.get(), AE2Integration.DYSON_EXACT_STORAGE_CELL.get(),
                DysonStorageCellInventory.Kind.ITEM,
                ResourceLocation.parse("minecraft:iron_ingot"), ResourceLocation.parse("minecraft:gold_ingot"));
    }

    @Test
    void loadedDysonFluidCellCanUpgradeAndPreservesEveryComponentAndExactBalance() throws IOException {
        assertLoadedDysonUpgrade(new DysonExactFluidStorageCellRecipe(CraftingBookCategory.MISC),
                AE2Integration.DYSON_FLUID_STORAGE_CELL.get(),
                AE2Integration.DYSON_EXACT_FLUID_STORAGE_CELL.get(),
                DysonStorageCellInventory.Kind.FLUID,
                ResourceLocation.parse("minecraft:water"), ResourceLocation.parse("minecraft:lava"));
    }

    @Test
    void native256kFluidCellOnlyConvertsWhileEmptyAndKeepsRejectedContents() {
        ItemStack source = AEItems.FLUID_CELL_256K.stack();
        StorageCell inventory = nativeInventory(source);
        assertEquals(CellState.EMPTY, inventory.getStatus());
        assertTrue(inventory.getAvailableStacks().isEmpty());
        assertTrue(assertInstanceOf(IBasicCellItem.class, source.getItem()).getUpgrades(source).isEmpty());
        var recipe = new DysonFluidStorageCellRecipe(CraftingBookCategory.MISC);
        ItemStack emptyBefore = source.copy();
        CraftingInput emptyInput = upgradeGrid(source);

        assertTrue(recipe.matches(emptyInput, null), "A genuinely empty native fluid cell must remain convertible");
        ItemStack result = recipe.assemble(emptyInput, registries());
        assertTrue(result.is(AE2Integration.DYSON_FLUID_STORAGE_CELL.get()));
        assertEquals(1, result.getCount());
        assertUnchanged(emptyBefore, source);

        AEFluidKey water = AEFluidKey.of(Fluids.WATER);
        assertEquals(1_000L, inventory.insert(water, 1_000L, Actionable.MODULATE, IActionSource.empty()));
        inventory.persist();
        StorageCell reloaded = nativeInventory(source.copy());
        assertEquals(CellState.NOT_EMPTY, reloaded.getStatus());
        assertEquals(1_000L, reloaded.getAvailableStacks().get(water));
        ItemStack loadedBefore = source.copy();

        assertAll(
                () -> assertFalse(recipe.matches(upgradeGrid(source), null),
                        "Converting a native fluid cell must never consume stored fluid"),
                () -> assertTrue(recipe.assemble(upgradeGrid(source), registries()).isEmpty()),
                () -> assertUnchanged(loadedBefore, source),
                () -> assertEquals(CellState.NOT_EMPTY, nativeInventory(source).getStatus()),
                () -> assertEquals(1_000L, nativeInventory(source).getAvailableStacks().get(water)));
    }

    @Test
    void emptyNative256kFluidCellWithAnUpgradeCardCannotConvertOrConsumeTheCard() {
        ItemStack source = AEItems.FLUID_CELL_256K.stack();
        IBasicCellItem cellItem = assertInstanceOf(IBasicCellItem.class, source.getItem());
        assertTrue(cellItem.getUpgrades(source).isEmpty());
        cellItem.getUpgrades(source).setItemDirect(0, AEItems.INVERTER_CARD.stack());
        assertFalse(cellItem.getUpgrades(source).isEmpty());
        assertTrue(AEItems.INVERTER_CARD.is(cellItem.getUpgrades(source).getStackInSlot(0)));
        assertEquals(CellState.EMPTY, nativeInventory(source.copy()).getStatus());
        assertTrue(nativeInventory(source.copy()).getAvailableStacks().isEmpty());
        ItemStack before = source.copy();
        var recipe = new DysonFluidStorageCellRecipe(CraftingBookCategory.MISC);

        assertAll(
                () -> assertFalse(recipe.matches(upgradeGrid(source), null),
                        "Empty fluid inventory does not make an installed upgrade card expendable"),
                () -> assertTrue(recipe.assemble(upgradeGrid(source), registries()).isEmpty()),
                () -> assertUnchanged(before, source),
                () -> assertFalse(cellItem.getUpgrades(source).isEmpty()),
                () -> assertTrue(AEItems.INVERTER_CARD.is(cellItem.getUpgrades(source).getStackInSlot(0))),
                () -> assertEquals(1, cellItem.getUpgrades(source).getStackInSlot(0).getCount()));
    }

    @Test
    void emptyButPreformattedNativeFluidCellCannotConvertOrLoseItsFilter() {
        ItemStack source = AEItems.FLUID_CELL_256K.stack();
        IBasicCellItem cellItem = assertInstanceOf(IBasicCellItem.class, source.getItem());
        var config = cellItem.getConfigInventory(source);
        config.setStack(0, new GenericStack(AEFluidKey.of(Fluids.WATER), 1));
        assertFalse(config.isEmpty());
        assertEquals(CellState.EMPTY, nativeInventory(source.copy()).getStatus());
        assertTrue(nativeInventory(source.copy()).getAvailableStacks().isEmpty());
        ItemStack before = source.copy();
        var recipe = new DysonFluidStorageCellRecipe(CraftingBookCategory.MISC);

        assertAll(
                () -> assertFalse(recipe.matches(upgradeGrid(source), null),
                        "A saved partition filter must not disappear during cell conversion"),
                () -> assertTrue(recipe.assemble(upgradeGrid(source), registries()).isEmpty()),
                () -> assertUnchanged(before, source),
                () -> assertEquals(AEFluidKey.of(Fluids.WATER),
                        cellItem.getConfigInventory(source).getKey(0)));
    }

    @Test
    void drainedAndRenamedNativeCellCanConvertWithoutLosingOpaqueMetadata() {
        ItemStack source = AEItems.FLUID_CELL_256K.stack();
        StorageCell inventory = nativeInventory(source);
        AEFluidKey water = AEFluidKey.of(Fluids.WATER);
        assertEquals(1_000L, inventory.insert(water, 1_000L, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(1_000L, inventory.extract(water, 1_000L, Actionable.MODULATE, IActionSource.empty()));
        inventory.persist();
        assertEquals(CellState.EMPTY, nativeInventory(source).getStatus());
        source.set(DataComponents.CUSTOM_NAME, Component.literal("Keep my empty cell name"));
        CompoundTag metadata = new CompoundTag();
        metadata.putString("owner", "keep my metadata");
        source.set(DataComponents.CUSTOM_DATA, CustomData.of(metadata));
        ItemStack before = source.copy();
        var recipe = new DysonFluidStorageCellRecipe(CraftingBookCategory.MISC);

        assertTrue(recipe.matches(upgradeGrid(source), null));
        ItemStack result = recipe.assemble(upgradeGrid(source), registries());
        assertTrue(result.is(AE2Integration.DYSON_FLUID_STORAGE_CELL.get()));
        assertEquals(before.getComponents(), result.getComponents());
        assertUnchanged(before, source);
    }

    @Test
    void emptyDysonCellsStillUpgradeWithOneOutputAndNoInputMutation() {
        for (CraftingRecipe recipe : List.of(new DysonExactStorageCellRecipe(CraftingBookCategory.MISC),
                new DysonExactFluidStorageCellRecipe(CraftingBookCategory.MISC))) {
            boolean fluid = recipe instanceof DysonExactFluidStorageCellRecipe;
            ItemStack source = new ItemStack(fluid ? AE2Integration.DYSON_FLUID_STORAGE_CELL.get()
                    : AE2Integration.DYSON_STORAGE_CELL.get());
            ItemStack before = source.copy();
            assertTrue(recipe.matches(upgradeGrid(source), null));
            ItemStack result = recipe.assemble(upgradeGrid(source), registries());
            assertTrue(result.is(fluid ? AE2Integration.DYSON_EXACT_FLUID_STORAGE_CELL.get()
                    : AE2Integration.DYSON_EXACT_STORAGE_CELL.get()));
            assertEquals(1, result.getCount());
            assertUnchanged(before, source);
        }
    }

    @Test
    void directAssemblyRejectsWrongCenterAndIncompleteGridWithoutChangingInputs() {
        for (CraftingRecipe recipe : List.of(new DysonExactStorageCellRecipe(CraftingBookCategory.MISC),
                new DysonExactFluidStorageCellRecipe(CraftingBookCategory.MISC),
                new DysonFluidStorageCellRecipe(CraftingBookCategory.MISC))) {
            ItemStack source = new ItemStack(Items.DIRT);
            ItemStack before = source.copy();
            assertFalse(recipe.matches(upgradeGrid(source), null));
            assertTrue(recipe.assemble(upgradeGrid(source), registries()).isEmpty());
            CraftingInput incomplete = CraftingInput.of(1, 1, List.of(source));
            assertFalse(recipe.matches(incomplete, null));
            assertTrue(recipe.assemble(incomplete, registries()).isEmpty());
            assertUnchanged(before, source);
        }
    }

    private static void assertLoadedDysonUpgrade(CraftingRecipe recipe, Item sourceItem, Item targetItem,
                                                 DysonStorageCellInventory.Kind kind,
                                                 ResourceLocation primary, ResourceLocation secondary)
            throws IOException {
        ItemStack source = new ItemStack(sourceItem);
        var inventory = new DysonStorageCellInventory(source, null, kind, true);
        BigNumber huge = BigNumber.scientific("1", "30");
        BigNumber small = BigNumber.valueOf(37L);
        assertEquals(0, huge.compareTo(inventory.insertExact(primary, huge, false)));
        assertEquals(0, small.compareTo(inventory.insertExact(secondary, small, false)));
        inventory.persist();
        assertEquals(CellState.NOT_EMPTY, inventory.getStatus());

        DataComponentType<CompoundTag> contentsType = DCPAttachments.DYSON_AE_CELL_CONTENTS.get();
        CompoundTag storedContents = source.get(contentsType);
        assertNotNull(storedContents);
        CompoundTag contents = storedContents.copy();
        contents.putUUID("batchIdentity", UUID.fromString("7f50da79-8714-4c92-bbdb-ff1683eced84"));
        contents.putLong("revision", 73L);
        ListTag transactions = new ListTag();
        transactions.add(StringTag.valueOf("0f028472-fd99-4cb5-87e7-a1f4ba976a49"));
        contents.put("transactions", transactions);
        contents.put("protectedTransactions", transactions.copy());
        CompoundTag metadata = new CompoundTag();
        metadata.putString("owner", "keep unknown nested fields");
        metadata.putLongArray("history", new long[] {1L, Long.MAX_VALUE});
        contents.put("futureMetadata", metadata);
        contents.putByteArray("opaque", new byte[40_000]);
        source.set(contentsType, contents);
        source.set(DataComponents.CUSTOM_NAME, Component.literal("Loaded Dyson " + kind + " cell"));
        source.set(DataComponents.CUSTOM_DATA, CustomData.of(metadata.copy()));
        ItemStack before = source.copy();
        CompoundTag expectedContents = contents.copy();
        CraftingInput input = upgradeGrid(source);

        assertTrue(recipe.matches(input, null), "Loaded Dyson cells must retain the nonempty upgrade path");
        ItemStack result = recipe.assemble(input, registries());

        assertAll(
                () -> assertTrue(result.is(targetItem)),
                () -> assertEquals(1, result.getCount()),
                () -> assertEquals(expectedContents, result.get(contentsType),
                        "The complete CompoundTag, including metadata and transaction history, must survive"),
                () -> assertEquals(before.getComponents(), result.getComponents(),
                        "Upgrading must preserve every component, including custom name and custom data"),
                () -> assertUnchanged(before, source),
                () -> assertEquals(expectedContents, source.get(contentsType)));

        ItemStack restored = binaryRoundTrip(result);
        assertEquals(expectedContents, restored.get(contentsType));
        assertTrue(ItemStack.isSameItemSameComponents(result, restored));
        var upgraded = new DysonStorageCellInventory(restored, null, kind);
        assertAll(
                () -> assertFalse(upgraded.isQuarantined()),
                () -> assertEquals(2, upgraded.getStoredTypeCount()),
                () -> assertEquals(0, huge.compareTo(upgraded.getExactAmount(primary))),
                () -> assertEquals(0, small.compareTo(upgraded.getExactAmount(secondary))));
        assertEquals(0, BigNumber.valueOf(1L).compareTo(
                upgraded.extractExact(secondary, BigNumber.valueOf(1L), false)));
        assertEquals(0, small.compareTo(new DysonStorageCellInventory(source, null, kind, true)
                .getExactAmount(secondary)));
        var reloaded = new DysonStorageCellInventory(binaryRoundTrip(restored), null, kind);
        assertEquals(0, BigNumber.valueOf(36L).compareTo(reloaded.getExactAmount(secondary)));
        assertEquals(0, huge.compareTo(reloaded.getExactAmount(primary)));
    }

    private static ItemStack binaryRoundTrip(ItemStack stack) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(bytes)) {
            NbtIo.write((CompoundTag) stack.save(registries()), output);
        }
        try (var input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return ItemStack.parseOptional(registries(), NbtIo.read(input));
        }
    }

    private static CraftingInput upgradeGrid(ItemStack center) {
        List<ItemStack> stacks = new ArrayList<>(9);
        for (int slot = 0; slot < 9; slot++) {
            stacks.add(slot == 4 ? center : CompressedItem.withLevel(
                    DCPContent.Items.COMPRESSED_GOLD_BLOCK.get(), BigInteger.valueOf(20)));
        }
        return CraftingInput.of(3, 3, stacks);
    }

    private static StorageCell nativeInventory(ItemStack stack) {
        assertTrue(AEItems.FLUID_CELL_256K.is(stack));
        return assertInstanceOf(BasicCellInventory.class, StorageCells.getCellInventory(stack, null),
                "The fixture must use AE2's real persistent fluid cell inventory");
    }

    private static void assertUnchanged(ItemStack expected, ItemStack actual) {
        assertEquals(expected.getCount(), actual.getCount());
        assertTrue(ItemStack.isSameItemSameComponents(expected, actual),
                "Recipe inspection and assembly must not modify the input cell");
    }

    private static RegistryAccess registries() {
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    private static void initializeKeyTypes() {
        try {
            AEKeyTypes.getAll();
        } catch (IllegalStateException notInitialized) {
            var registry = new MappedRegistry<AEKeyType>(AEKeyType.REGISTRY_KEY, Lifecycle.stable());
            AEKeyTypesInternal.setRegistry(registry);
            Registry.register(registry, AEKeyType.items().getId(), AEKeyType.items());
            Registry.register(registry, AEKeyType.fluids().getId(), AEKeyType.fluids());
            registry.freeze();
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> void registerOriginalFactory(DeferredRegister<T> deferredRegister,
                                                   Registry<T> registry, ResourceLocation id)
            throws ReflectiveOperationException {
        if (registry.containsKey(id)) return;
        Field entries = DeferredRegister.class.getDeclaredField("entries");
        entries.setAccessible(true);
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) entries.get(deferredRegister)).entrySet()) {
            if (((DeferredHolder<?, ?>) entry.getKey()).getId().equals(id)) {
                Registry.register(registry, id, (T) ((Supplier<?>) entry.getValue()).get());
                return;
            }
        }
        throw new IllegalStateException("Missing AE2 registration factory for " + id);
    }
}
