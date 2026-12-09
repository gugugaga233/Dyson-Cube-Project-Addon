package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.config.Actionable;
import appeng.api.ids.AEComponents;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.core.definitions.AEItems;
import appeng.crafting.CraftingPlan;
import appeng.crafting.pattern.AECraftingPattern;
import appeng.crafting.pattern.AEProcessingPattern;
import appeng.crafting.pattern.EncodedCraftingPattern;
import appeng.helpers.IPatternTerminalLogicHost;
import appeng.helpers.patternprovider.PatternProviderLogic;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.mixin.ae2.DysonPatternProviderAccessor;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.NonNullList;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.registries.GameData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Isolated("Exercises the real AE2 pattern-provider logic with isolated registry fixtures")
class DysonDedicatedPatternProviderTest {
    @BeforeAll
    static void bindPatternItems() {
        DysonWorkbenchPatternTestSupport.bindCraftingPatternItem();
        DysonWorkbenchPatternTestSupport.bindProcessingPatternItem();
        DysonDedicatedPatternTestSupport.bindDedicatedPatternItem();
        DysonDedicatedPatternTestSupport.bindPersistenceComponents();
        DysonDedicatedPatternTestSupport.bindBlankPatternItem();
    }

    @BeforeEach
    void clearCacheBeforeTest() {
        DysonPatternCodec.invalidateCaches();
    }

    @AfterEach
    void clearCacheAfterTest() {
        DysonPatternCodec.invalidateCaches();
    }

    @ParameterizedTest
    @EnumSource(PatternKind.class)
    void insertingAValidDedicatedPatternPublishesItsRealAE2Definition(PatternKind kind) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        PreparedPattern prepared = prepare(level, kind, "provider_insert");
        ItemStack encoded = prepared.stack();
        Fixture fixture = new Fixture(level);

        assertTrue(fixture.logic.getPatternInv().isItemValid(0, encoded));
        ItemStack remainder = fixture.logic.getPatternInv().insertItem(0, encoded.copy(), false);

        assertTrue(remainder.isEmpty());
        assertTrue(ItemStack.matches(encoded, fixture.logic.getPatternInv().getStackInSlot(0)));
        List<IPatternDetails> published = fixture.logic.getAvailablePatterns();
        assertEquals(1, published.size());
        IPatternDetails details = published.getFirst();
        if (kind == PatternKind.CRAFTING) assertInstanceOf(AECraftingPattern.class, details);
        else assertInstanceOf(AEProcessingPattern.class, details);
        assertEquals(prepared.output(), details.getPrimaryOutput().what());
        assertEquals(1, details.getPrimaryOutput().amount());
        assertEquals(AEItemKey.of(backend(encoded, kind)), details.getDefinition());
        assertNotEquals(AEItemKey.of(encoded), details.getDefinition());
        assertEquals(DysonPatternCodec.binding(encoded), DysonPatternCodec.binding(details.getDefinition().toStack()));
        assertEquals(details, PatternDetailsHelper.decodePattern(details.getDefinition(), level));
        assertEquals(Set.of(prepared.input()), fixture.logic.dcpAddon$getPatternInputs());
        assertTrue(fixture.host.dirtyCalls > 0);
    }

    @Test
    void ordinaryAE2ProviderDoesNotPublishDedicatedPatterns() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var prepared = prepare(level, PatternKind.CRAFTING, "native_provider");
        Host host = new Host(new FixtureBlockEntity(level));
        PatternProviderLogic logic = new PatternProviderLogic(new NodeProbe().node, host);
        host.logic = logic;

        assertNull(PatternDetailsHelper.decodePattern(prepared.stack(), level));
        logic.getPatternInv().setItemDirect(0, prepared.stack().copy());

        assertTrue(logic.getAvailablePatterns().isEmpty());
        assertTrue(ItemStack.matches(prepared.stack(), logic.getPatternInv().extractItem(0, 1, false)));
    }

    @ParameterizedTest(name = "one lookup per slot: {0}")
    @EnumSource(PatternKind.class)
    void validatesEachOccupiedSlotOncePerPatternListRead(PatternKind kind) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var manager = new DysonDedicatedPatternTestSupport.CountingRecipeManager();
        DysonDedicatedPatternTestSupport.replaceManager(level, manager);
        Fixture fixture = new Fixture(level);
        int slots = fixture.logic.getPatternInv().size();
        for (int slot = 0; slot < slots; slot++) {
            PreparedPattern prepared = prepare(level, kind, "linear_list_" + slot);
            assertFalse(prepared.stack().isEmpty());
            fixture.logic.getPatternInv().setItemDirect(slot, prepared.stack().copy());
        }
        List<IPatternDetails> published = fixture.logic.getAvailablePatterns();
        assertEquals(slots, published.size());
        int savesBefore = fixture.host.dirtyCalls;
        manager.byKeyCalls = 0;
        manager.enumerationCalls = 0;

        for (int read = 0; read < 4; read++) {
            assertEquals(published, fixture.logic.getAvailablePatterns());
        }

        assertEquals(slots * 4, manager.byKeyCalls);
        assertEquals(0, manager.enumerationCalls);
        assertEquals(savesBefore, fixture.host.dirtyCalls);
        assertTrue(fixture.logic.getReturnInv().isEmpty());
    }

    @ParameterizedTest(name = "fresh validation per read: {0}")
    @EnumSource(PatternKind.class)
    void consecutiveListReadsRevalidateEverySlotWithoutAProviderRefresh(PatternKind kind) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        PreparedPattern first = prepare(level, kind, "list_revalidate_first");
        PreparedPattern second = prepare(level, kind, "list_revalidate_second");
        Fixture fixture = new Fixture(level);
        fixture.logic.getPatternInv().setItemDirect(0, first.stack().copy());
        fixture.logic.getPatternInv().setItemDirect(1, second.stack().copy());
        List<IPatternDetails> original = fixture.logic.getAvailablePatterns();
        assertEquals(2, original.size());
        int savesBefore = fixture.host.dirtyCalls;

        level.remove(first.recipe().id());
        assertEquals(List.of(original.get(1)), fixture.logic.getAvailablePatterns());
        KeyCounter inputs = new KeyCounter();
        inputs.add(first.input(), 1);
        int activeChecks = fixture.nodeProbe.activeChecks;
        assertFalse(fixture.logic.pushPattern(original.getFirst(), new KeyCounter[]{inputs}));
        assertEquals(activeChecks, fixture.nodeProbe.activeChecks);
        assertEquals(1, inputs.get(first.input()));

        level.add(first.recipe());
        assertEquals(original, fixture.logic.getAvailablePatterns());
        fixture.logic.getPatternInv().getStackInSlot(1).remove(DataComponents.CUSTOM_DATA);
        assertEquals(List.of(original.getFirst()), fixture.logic.getAvailablePatterns());
        inputs = new KeyCounter();
        inputs.add(second.input(), 1);
        assertFalse(fixture.logic.pushPattern(original.get(1), new KeyCounter[]{inputs}));
        assertEquals(activeChecks, fixture.nodeProbe.activeChecks);
        assertEquals(1, inputs.get(second.input()));
        assertEquals(savesBefore, fixture.host.dirtyCalls);
        assertTrue(fixture.logic.getReturnInv().isEmpty());
        assertTrue(ItemStack.matches(first.stack(), fixture.logic.getPatternInv().getStackInSlot(0)));
    }

    @ParameterizedTest(name = "provider in-place payload mutation: {0}")
    @ValueSource(strings = {"input", "output"})
    void inPlacePayloadChangesStopPublishingAndRejectOldDetails(String changed) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        PreparedPattern prepared = prepare(level, PatternKind.CRAFTING, "provider_in_place_payload");
        Fixture fixture = new Fixture(level);
        fixture.logic.getPatternInv().setItemDirect(0, prepared.stack().copy());
        IPatternDetails published = fixture.logic.getAvailablePatterns().getFirst();
        ItemStack stored = fixture.logic.getPatternInv().getStackInSlot(0);
        var payload = stored.get(AEComponents.ENCODED_CRAFTING_PATTERN);
        assertNotNull(payload);
        if (changed.equals("input")) payload.inputs().getFirst().setCount(2);
        else payload.result().setCount(64);

        assertStalePatternRejected(fixture, prepared, published);
        payload.inputs().getFirst().setCount(1);
        payload.result().setCount(1);
        assertEquals(List.of(published), fixture.logic.getAvailablePatterns());
    }

    @Test
    void ordinaryStacksWithRealPatternPayloadsAreRejectedAtTheInventoryBoundary() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        ItemStack crafting = prepare(level, PatternKind.CRAFTING, "ordinary_crafting").stack();
        ItemStack processing = prepare(level, PatternKind.SMELTING, "ordinary_processing").stack();
        ItemStack impostor = new ItemStack(Items.STONE);
        impostor.applyComponents(crafting.getComponentsPatch());
        Fixture fixture = new Fixture(level);

        for (ItemStack ordinary : List.of(backend(crafting, PatternKind.CRAFTING),
                backend(processing, PatternKind.SMELTING), impostor)) {
            assertFalse(fixture.logic.getPatternInv().isItemValid(0, ordinary));
            assertFalse(fixture.handler().isItemValid(0, ordinary));
            assertTrue(ItemStack.matches(ordinary,
                    fixture.logic.getPatternInv().insertItem(0, ordinary.copy(), false)));
            assertTrue(ItemStack.matches(ordinary, fixture.handler().insertItem(0, ordinary.copy(), false)));
            fixture.logic.getPatternInv().setItemDirect(0, ordinary.copy());
            assertTrue(fixture.logic.getAvailablePatterns().isEmpty());
            assertTrue(fixture.logic.dcpAddon$getPatternInputs().isEmpty());
            assertTrue(ItemStack.matches(ordinary, fixture.handler().extractItem(0, 1, false)));
        }
        assertTrue(fixture.logic.getPatternInv().isEmpty());
    }

    @ParameterizedTest
    @EnumSource(Damage.class)
    void damagedDedicatedPatternsCanBeRecoveredButAreNeverPublished(Damage damage) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        ItemStack damaged = prepare(level, PatternKind.CRAFTING, "damaged_dedicated").stack().copy();
        switch (damage) {
            case MISSING_BINDING -> damaged.remove(DataComponents.CUSTOM_DATA);
            case MISSING_PAYLOAD -> damaged.remove(AEComponents.ENCODED_CRAFTING_PATTERN);
            case MISSING_RECIPE -> DysonDedicatedPatternTestSupport.bind(damaged, "crafting",
                    DysonDedicatedPatternTestSupport.recipeId("missing_recipe"));
            case FORGED_OUTPUT -> {
                EncodedCraftingPattern original = damaged.get(AEComponents.ENCODED_CRAFTING_PATTERN);
                damaged.set(AEComponents.ENCODED_CRAFTING_PATTERN, new EncodedCraftingPattern(
                        original.inputs(), new ItemStack(Items.DIAMOND), original.recipeId(),
                        original.canSubstitute(), original.canSubstituteFluids()));
            }
        }
        Fixture fixture = new Fixture(level);

        assertTrue(fixture.handler().insertItem(0, damaged.copy(), false).isEmpty());
        assertTrue(fixture.logic.getAvailablePatterns().isEmpty());
        assertTrue(fixture.logic.dcpAddon$getPatterns().isEmpty());
        assertTrue(fixture.logic.dcpAddon$getPatternInputs().isEmpty());
        assertTrue(ItemStack.matches(damaged, fixture.handler().extractItem(0, 1, false)));
    }

    @ParameterizedTest
    @EnumSource(LegacyContents.class)
    void legacyMisplacedItemsSurviveTwoBinarySavesAndCanBeExtracted(LegacyContents contents) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        ItemStack crafting = prepare(level, PatternKind.CRAFTING, "legacy_crafting").stack();
        ItemStack processing = prepare(level, PatternKind.SMELTING, "legacy_processing").stack();
        ItemStack legacy = switch (contents) {
            case NATIVE_CRAFTING -> backend(crafting, PatternKind.CRAFTING);
            case NATIVE_PROCESSING -> backend(processing, PatternKind.SMELTING);
            case ORDINARY_ITEM -> new ItemStack(Items.STONE, 23);
            case DAMAGED_DEDICATED -> {
                ItemStack damaged = crafting.copy();
                damaged.remove(AEComponents.ENCODED_CRAFTING_PATTERN);
                yield damaged;
            }
        };
        legacy.set(DataComponents.CUSTOM_NAME, Component.literal("legacy metadata must survive"));
        Fixture original = new Fixture(level);
        original.logic.getPatternInv().setItemDirect(7, legacy.copy());

        Fixture restored = restore(level, save(original));
        assertTrue(ItemStack.matches(legacy, restored.logic.getPatternInv().getStackInSlot(7)));
        restored = restore(level, save(restored));

        assertTrue(restored.logic.getAvailablePatterns().isEmpty());
        assertTrue(ItemStack.matches(legacy, restored.handler().extractItem(7, 64, true)));
        assertTrue(ItemStack.matches(legacy, restored.logic.getPatternInv().getStackInSlot(7)));
        ItemStack extracted = restored.handler().extractItem(7, 64, false);
        assertTrue(ItemStack.matches(legacy, extracted));
        assertTrue(restored.logic.getPatternInv().getStackInSlot(7).isEmpty());
        assertTrue(restored.handler().extractItem(7, 64, false).isEmpty());
    }

    @ParameterizedTest
    @EnumSource(PatternKind.class)
    void removingTheBoundRecipeStopsPublishingAndRejectsPreviouslyPublishedDetails(PatternKind kind)
            throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        PreparedPattern prepared = prepare(level, kind, "provider_removed");
        Fixture fixture = new Fixture(level);
        fixture.logic.getPatternInv().setItemDirect(0, prepared.stack().copy());
        IPatternDetails published = fixture.logic.getAvailablePatterns().getFirst();

        level.remove(prepared.recipe().id());

        assertStalePatternRejected(fixture, prepared, published);
        assertTrue(ItemStack.matches(prepared.stack(), fixture.handler().extractItem(0, 1, false)));
    }

    @ParameterizedTest
    @EnumSource(PatternKind.class)
    void sameIdRecipeReplacementStopsPublishingWithoutAnExplicitProviderRefresh(PatternKind kind)
            throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        PreparedPattern prepared = prepare(level, kind, "provider_replaced");
        Fixture fixture = new Fixture(level);
        fixture.logic.getPatternInv().setItemDirect(0, prepared.stack().copy());
        IPatternDetails published = fixture.logic.getAvailablePatterns().getFirst();
        RecipeHolder<?> replacement = switch (kind) {
            case CRAFTING -> DysonDedicatedPatternTestSupport.crafting(
                    "provider_replaced", Items.IRON_INGOT, Items.EMERALD);
            case SMELTING -> DysonDedicatedPatternTestSupport.smelting(
                    "provider_replaced", Items.IRON_ORE, Items.EMERALD);
            case BLASTING -> DysonDedicatedPatternTestSupport.blasting(
                    "provider_replaced", Items.RAW_IRON, Items.EMERALD);
        };
        assertEquals(prepared.recipe().id(), replacement.id());

        level.add(replacement);

        assertStalePatternRejected(fixture, prepared, published);
        assertTrue(ItemStack.matches(prepared.stack(), fixture.logic.getPatternInv().getStackInSlot(0)));
    }

    @ParameterizedTest
    @EnumSource(PatternKind.class)
    void providerBinaryNBTAndDropsPreserveEveryStoredItemBeforeClearing(PatternKind kind) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        ItemStack encoded = prepare(level, kind, "provider_persistence").stack();
        ItemStack damaged = encoded.copy();
        damaged.remove(DataComponents.CUSTOM_DATA);
        ItemStack nativePattern = backend(encoded, kind);
        ItemStack ordinary = new ItemStack(Items.STONE, 17);
        ordinary.set(DataComponents.CUSTOM_NAME, Component.literal("legacy provider contents"));
        ItemStack returnedIron = new ItemStack(Items.IRON_INGOT, 3);
        ItemStack returnedCoal = new ItemStack(Items.COAL, 7);
        Fixture original = new Fixture(level);
        original.logic.getPatternInv().setItemDirect(0, encoded.copy());
        original.logic.getPatternInv().setItemDirect(1, damaged.copy());
        original.logic.getPatternInv().setItemDirect(2, nativePattern.copy());
        original.logic.getPatternInv().setItemDirect(8, ordinary.copy());
        original.logic.getReturnInv().setStack(0, GenericStack.fromItemStack(returnedIron));
        original.logic.getReturnInv().setStack(8, GenericStack.fromItemStack(returnedCoal));
        original.logic.setPriority(37);

        Fixture restored = restore(level, save(original));
        List<IPatternDetails> published = restored.logic.getAvailablePatterns();
        assertEquals(1, published.size());
        assertEquals(37, restored.logic.getPriority());
        assertTrue(ItemStack.matches(encoded, restored.logic.getPatternInv().getStackInSlot(0)));
        assertTrue(ItemStack.matches(damaged, restored.logic.getPatternInv().getStackInSlot(1)));
        assertTrue(ItemStack.matches(nativePattern, restored.logic.getPatternInv().getStackInSlot(2)));
        assertTrue(ItemStack.matches(ordinary, restored.logic.getPatternInv().getStackInSlot(8)));
        assertEquals(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 3),
                restored.logic.getReturnInv().getStack(0));
        assertEquals(new GenericStack(AEItemKey.of(Items.COAL), 7), restored.logic.getReturnInv().getStack(8));

        List<ItemStack> drops = new ArrayList<>();
        restored.logic.addDrops(drops);
        assertEquals(itemCounts(List.of(encoded, damaged, nativePattern, ordinary, returnedIron, returnedCoal)),
                itemCounts(drops));
        assertTrue(ItemStack.matches(encoded, restored.logic.getPatternInv().getStackInSlot(0)));
        assertEquals(3, restored.logic.getReturnInv().getAmount(0));

        restored.logic.clearContent();
        assertTrue(restored.logic.getPatternInv().isEmpty());
        assertTrue(restored.logic.getReturnInv().isEmpty());
        assertTrue(restored.logic.getAvailablePatterns().isEmpty());
        assertTrue(restored.logic.dcpAddon$getPatternInputs().isEmpty());
        List<ItemStack> afterClearing = new ArrayList<>();
        restored.logic.addDrops(afterClearing);
        assertTrue(itemCounts(afterClearing).isEmpty());
        Fixture clearedReload = restore(level, save(restored));
        assertTrue(clearedReload.logic.getPatternInv().isEmpty());
        assertTrue(clearedReload.logic.getReturnInv().isEmpty());
        assertTrue(clearedReload.logic.getAvailablePatterns().isEmpty());
    }

    @ParameterizedTest
    @EnumSource(PatternKind.class)
    void patternAutomationHonorsSimulationStackSizeAndExtraction(PatternKind kind) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        ItemStack encoded = prepare(level, kind, "provider_automation").stack();
        Fixture fixture = new Fixture(level);
        IItemHandler handler = fixture.handler();
        int lastPatternSlot = fixture.logic.getPatternInv().size() - 1;
        ItemStack offered = encoded.copyWithCount(2);
        int savesBefore = fixture.host.dirtyCalls;

        assertEquals(fixture.logic.getPatternInv().size() + fixture.logic.getReturnInv().size(), handler.getSlots());
        assertEquals(fixture.logic.getPatternInv().getSlotLimit(lastPatternSlot), handler.getSlotLimit(lastPatternSlot));
        assertTrue(handler.isItemValid(lastPatternSlot, encoded));
        ItemStack simulatedRemainder = handler.insertItem(lastPatternSlot, offered, true);
        assertTrue(ItemStack.isSameItemSameComponents(encoded, simulatedRemainder));
        assertEquals(1, simulatedRemainder.getCount());
        assertTrue(handler.getStackInSlot(lastPatternSlot).isEmpty());
        assertTrue(fixture.logic.getAvailablePatterns().isEmpty());
        assertEquals(savesBefore, fixture.host.dirtyCalls);
        assertEquals(2, offered.getCount());

        ItemStack remainder = handler.insertItem(lastPatternSlot, offered, false);
        assertTrue(ItemStack.isSameItemSameComponents(encoded, remainder));
        assertEquals(1, remainder.getCount());
        assertTrue(ItemStack.matches(encoded, handler.getStackInSlot(lastPatternSlot)));
        assertEquals(1, fixture.logic.getAvailablePatterns().size());
        assertEquals(2, offered.getCount());
        int savesAfterInsertion = fixture.host.dirtyCalls;
        assertTrue(ItemStack.matches(encoded, handler.extractItem(lastPatternSlot, 64, true)));
        assertTrue(ItemStack.matches(encoded, handler.getStackInSlot(lastPatternSlot)));
        assertEquals(savesAfterInsertion, fixture.host.dirtyCalls);
        assertTrue(ItemStack.matches(encoded, handler.extractItem(lastPatternSlot, 64, false)));
        assertTrue(handler.getStackInSlot(lastPatternSlot).isEmpty());
        assertTrue(fixture.logic.getAvailablePatterns().isEmpty());
        assertTrue(fixture.logic.dcpAddon$getPatternInputs().isEmpty());
    }

    @Test
    void ordinaryMachineReturnsSkipEveryEmptyPatternSlotAndEnterTheReturnBuffer() throws Exception {
        Fixture fixture = new Fixture(DysonWorkbenchPatternTestSupport.level());
        IItemHandler handler = fixture.handler();
        ItemStack machineReturn = new ItemStack(Items.IRON_INGOT, 4);
        machineReturn.set(DataComponents.CUSTOM_NAME, Component.literal("machine return metadata"));
        int patternSlots = fixture.logic.getPatternInv().size();
        int savesBefore = fixture.host.dirtyCalls;

        for (int slot = 0; slot < patternSlots; slot++) {
            assertFalse(handler.isItemValid(slot, machineReturn));
            assertTrue(ItemStack.matches(machineReturn, handler.insertItem(slot, machineReturn.copy(), true)));
            assertTrue(ItemStack.matches(machineReturn, handler.insertItem(slot, machineReturn.copy(), false)));
            assertTrue(handler.getStackInSlot(slot).isEmpty());
        }
        assertEquals(savesBefore, fixture.host.dirtyCalls);
        assertTrue(handler.isItemValid(patternSlots, machineReturn));
        assertTrue(ItemHandlerHelper.insertItemStacked(handler, machineReturn.copy(), true).isEmpty());
        assertTrue(fixture.logic.getReturnInv().isEmpty());
        assertEquals(savesBefore, fixture.host.dirtyCalls);

        assertTrue(ItemHandlerHelper.insertItemStacked(handler, machineReturn.copy(), false).isEmpty());

        assertTrue(fixture.logic.getPatternInv().isEmpty());
        assertTrue(ItemStack.matches(machineReturn, handler.getStackInSlot(patternSlots)));
        assertEquals(GenericStack.fromItemStack(machineReturn), fixture.logic.getReturnInv().getStack(0));
        assertEquals(4, machineReturn.getCount());
        assertTrue(fixture.host.dirtyCalls > savesBefore);
        assertTrue(fixture.logic.getAvailablePatterns().isEmpty());
    }

    @Test
    void returnBufferSlotsMapToTheirOwnInventoryAndOnlyTheNetworkCanDrainThem() throws Exception {
        Fixture fixture = new Fixture(DysonWorkbenchPatternTestSupport.level());
        IItemHandler handler = fixture.handler();
        int firstReturnSlot = fixture.logic.getPatternInv().size();
        int lastReturnSlot = handler.getSlots() - 1;
        ItemStack iron = new ItemStack(Items.IRON_INGOT, 4);
        ItemStack coal = new ItemStack(Items.COAL, 7);

        assertTrue(handler.insertItem(firstReturnSlot, iron.copy(), false).isEmpty());
        assertTrue(handler.insertItem(lastReturnSlot, coal.copy(), true).isEmpty());
        assertTrue(handler.getStackInSlot(lastReturnSlot).isEmpty());
        assertTrue(handler.insertItem(lastReturnSlot, coal.copy(), false).isEmpty());
        assertTrue(ItemStack.matches(iron, handler.getStackInSlot(firstReturnSlot)));
        assertTrue(ItemStack.matches(coal, handler.getStackInSlot(lastReturnSlot)));
        assertTrue(handler.getSlotLimit(firstReturnSlot) >= iron.getCount());
        assertTrue(handler.getSlotLimit(lastReturnSlot) >= coal.getCount());
        assertTrue(handler.extractItem(firstReturnSlot, 64, true).isEmpty());
        assertTrue(handler.extractItem(firstReturnSlot, 64, false).isEmpty());
        assertTrue(handler.extractItem(lastReturnSlot, 64, false).isEmpty());
        assertTrue(ItemStack.matches(iron, handler.getStackInSlot(firstReturnSlot)));
        assertTrue(ItemStack.matches(coal, handler.getStackInSlot(lastReturnSlot)));

        var destination = new DysonBatchTestSupport.Ordinary(AEItemKey.of(Items.IRON_INGOT), 64, 0);
        List<GenericStack> delivered = new ArrayList<>();
        assertTrue(fixture.logic.getReturnInv().injectIntoNetwork(destination, IActionSource.empty(), delivered::add));
        assertEquals(4, destination.inserted);
        assertEquals(List.of(GenericStack.fromItemStack(iron)), delivered);
        assertTrue(handler.getStackInSlot(firstReturnSlot).isEmpty());
        assertTrue(ItemStack.matches(coal, handler.getStackInSlot(lastReturnSlot)));
        assertTrue(fixture.logic.getPatternInv().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 18})
    void automationRejectsOutOfRangeSlots(int slot) throws Exception {
        IItemHandler handler = new Fixture(DysonWorkbenchPatternTestSupport.level()).handler();
        assertEquals(18, handler.getSlots());
        assertThrows(IndexOutOfBoundsException.class, () -> handler.getStackInSlot(slot));
        assertThrows(IndexOutOfBoundsException.class, () -> handler.insertItem(slot, new ItemStack(Items.STONE), false));
        assertThrows(IndexOutOfBoundsException.class, () -> handler.extractItem(slot, 1, false));
        assertThrows(IndexOutOfBoundsException.class, () -> handler.getSlotLimit(slot));
        assertThrows(IndexOutOfBoundsException.class, () -> handler.isItemValid(slot, new ItemStack(Items.STONE)));
    }

    @Test
    void memoryCardWithoutBlankKeepsTheOldPatternAndInventory() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var original = prepare(level, PatternKind.CRAFTING, "import_original").stack();
        var replacement = prepare(level, PatternKind.SMELTING, "import_replacement").stack();
        Fixture fixture = new Fixture(level);
        fixture.logic.getPatternInv().setItemDirect(0, original.copy());
        var player = ImportPlayer.create(level, false);

        fixture.logic.importSettings(settings(replacement), player);

        assertTrue(ItemStack.matches(original, fixture.logic.getPatternInv().getStackInSlot(0)));
        assertTrue(player.getInventory().isEmpty());
        assertEquals(1, player.messages.size());
        assertEquals(1, fixture.logic.getAvailablePatterns().size());
        assertEquals(DysonPatternCodec.decode(original, level), fixture.logic.getAvailablePatterns().getFirst());
    }

    @Test
    void partialMemoryCardImportConsumesOneBlankAndReturnsOnlyTheReplacedPattern() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var original = prepare(level, PatternKind.CRAFTING, "partial_original").stack();
        var replacement = prepare(level, PatternKind.SMELTING, "partial_replacement").stack();
        var next = prepare(level, PatternKind.BLASTING, "partial_next").stack();
        Fixture fixture = new Fixture(level);
        for (int slot = 0; slot < 3; slot++) fixture.logic.getPatternInv().setItemDirect(slot, original.copy());
        var player = ImportPlayer.create(level, false);
        player.getInventory().setItem(0, AEItems.BLANK_PATTERN.stack());

        fixture.logic.importSettings(settings(replacement, next, new ItemStack(Items.DIAMOND)), player);

        assertTrue(ItemStack.matches(replacement, fixture.logic.getPatternInv().getStackInSlot(0)));
        assertTrue(ItemStack.matches(original, fixture.logic.getPatternInv().getStackInSlot(1)));
        assertTrue(ItemStack.matches(original, fixture.logic.getPatternInv().getStackInSlot(2)));
        assertEquals(0, player.getInventory().countItem(AEItems.BLANK_PATTERN.asItem()));
        assertEquals(1, player.getInventory().countItem(original.getItem()));
        assertEquals(1, player.messages.size());
    }

    @Test
    void memoryCardClearsOnlyExplicitEmptySlotsAndDoesNotConsumeForUnchangedPatterns() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var original = prepare(level, PatternKind.CRAFTING, "import_clear").stack();
        Fixture fixture = new Fixture(level);
        fixture.logic.getPatternInv().setItemDirect(0, original.copy());
        fixture.logic.getPatternInv().setItemDirect(1, original.copy());
        var player = ImportPlayer.create(level, false);
        assertFalse(level.isClientSide());
        var importedContents = settings(original, ItemStack.EMPTY).get(AEComponents.EXPORTED_PATTERNS);
        var importedInventory = new appeng.util.inv.AppEngInternalInventory(fixture.logic.getPatternInv().size());
        importedInventory.fromItemContainerContents(importedContents);
        assertTrue(importedInventory.getStackInSlot(1).isEmpty());

        fixture.logic.importSettings(DataComponentMap.EMPTY, player);
        assertTrue(ItemStack.matches(original, fixture.logic.getPatternInv().getStackInSlot(1)));
        fixture.logic.importSettings(settings(original, ItemStack.EMPTY), player);

        assertTrue(ItemStack.matches(original, fixture.logic.getPatternInv().getStackInSlot(0)));
        assertTrue(fixture.logic.getPatternInv().getStackInSlot(1).isEmpty());
        assertEquals(1, player.getInventory().countItem(original.getItem()));
        assertTrue(player.messages.isEmpty());
    }

    @Test
    void creativeMemoryCardImportStillRejectsUnverifiedPatterns() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var original = prepare(level, PatternKind.CRAFTING, "creative_original").stack();
        var replacement = prepare(level, PatternKind.BLASTING, "creative_replacement").stack();
        Fixture fixture = new Fixture(level);
        fixture.logic.getPatternInv().setItemDirect(0, original.copy());
        fixture.logic.getPatternInv().setItemDirect(1, original.copy());
        var player = ImportPlayer.create(level, true);

        fixture.logic.importSettings(settings(replacement, new ItemStack(original.getItem())), player);

        assertTrue(ItemStack.matches(replacement, fixture.logic.getPatternInv().getStackInSlot(0)));
        assertTrue(ItemStack.matches(original, fixture.logic.getPatternInv().getStackInSlot(1)));
        assertEquals(1, player.getInventory().countItem(original.getItem()));
        assertEquals(0, player.getInventory().countItem(AEItems.BLANK_PATTERN.asItem()));
        assertTrue(player.messages.isEmpty());
    }

    private static DataComponentMap settings(ItemStack... patterns) {
        return DataComponentMap.builder().set(AEComponents.EXPORTED_PATTERNS,
                ItemContainerContents.fromItems(List.of(patterns))).build();
    }

    @Test
    void memoryCardPreservesHolesInsteadOfCompressingPatternPositions() throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var original = prepare(level, PatternKind.CRAFTING, "holes_original").stack();
        var replacement = prepare(level, PatternKind.SMELTING, "holes_replacement").stack();
        Fixture fixture = new Fixture(level);
        fixture.logic.getPatternInv().setItemDirect(0, original.copy());
        fixture.logic.getPatternInv().setItemDirect(2, original.copy());
        var player = ImportPlayer.create(level, false);
        player.getInventory().setItem(0, AEItems.BLANK_PATTERN.stack(2));

        fixture.logic.importSettings(settings(ItemStack.EMPTY, replacement), player);

        assertTrue(fixture.logic.getPatternInv().getStackInSlot(0).isEmpty());
        assertTrue(ItemStack.matches(replacement, fixture.logic.getPatternInv().getStackInSlot(1)));
        assertTrue(fixture.logic.getPatternInv().getStackInSlot(2).isEmpty());
        assertEquals(1, player.getInventory().countItem(AEItems.BLANK_PATTERN.asItem()));
        assertEquals(2, player.getInventory().countItem(original.getItem()));
        assertTrue(player.messages.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"bucket", "damaged-tool"})
    void publishedDurabilityAndRemainderPatternsCompleteThroughNormalAEExecution(String kind) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var cpu = DysonCpuSessionTestSupport.fixture();
        var blocks = (List<?>) DysonCpuSessionTestSupport.field(cpu.cpu,
                CraftingCPUCluster.class, "blockEntities");
        for (Object block : blocks) ((CraftingBlockEntity) block).setLevel(level);
        var logic = new DysonMultiCraftingCpuLogic(cpu.cpu);
        DysonCpuSessionTestSupport.field(cpu.cpu, CraftingCPUCluster.class, "craftingLogic", logic);
        ItemStack ingredient = new ItemStack(kind.equals("bucket") ? Items.WATER_BUCKET : Items.IRON_PICKAXE);
        if (kind.equals("damaged-tool")) {
            ingredient.setDamageValue(17);
            ingredient.set(DataComponents.CUSTOM_NAME, Component.literal("Damaged native crafting input"));
        }
        var recipe = DysonWorkbenchPatternTestSupport.shaped("native_fallback_" + kind,
                new ItemStack(Items.DIAMOND), Map.of('I', Ingredient.of(ingredient.getItem())), "I");
        level.add(recipe);
        EncoderHost encoder = new EncoderHost(level);
        assertTrue(DysonPatternEncoder.selectRecipe(level, encoder.logic, recipe.id(),
                java.util.Arrays.asList(DysonWorkbenchPatternTestSupport.grid(ingredient)),
                DysonDedicatedPatternTestSupport.dedicatedPatternItem()));
        encoder.logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack());
        ItemStack encoded = DysonPatternEncoder.encodeCurrent(level, encoder.logic,
                DysonDedicatedPatternTestSupport.dedicatedPatternItem());
        assertTrue(DysonPatternEncoder.commitEncoding(level, encoder.logic, encoded));
        Fixture supplier = new Fixture(level);
        assertTrue(supplier.handler().insertItem(0, encoded.copy(), false).isEmpty());
        supplier = restore(level, save(supplier));
        Fixture publishedSupplier = supplier;
        IPatternDetails pattern = supplier.logic.getAvailablePatterns().getFirst();
        assertInstanceOf(AECraftingPattern.class, pattern);
        assertNull(DysonWorkbenchPatterns.describe(pattern, level));
        AEItemKey inputKey = AEItemKey.of(ingredient);
        AEItemKey outputKey = AEItemKey.of(Items.DIAMOND);
        List<ItemStack> dispatchedInputs = new ArrayList<>();
        List<ItemStack> producedOutputs = new ArrayList<>();
        List<ItemStack> producedRemainders = new ArrayList<>();
        cpu.network.service.addGlobalCraftingProvider(new ICraftingProvider() {
            @Override
            public List<IPatternDetails> getAvailablePatterns() {
                return publishedSupplier.logic.getAvailablePatterns();
            }

            @Override
            public boolean pushPattern(IPatternDetails dispatched, KeyCounter[] inputs) {
                assertTrue(publishedSupplier.logic.isCurrent(dispatched));
                var crafting = assertInstanceOf(AECraftingPattern.class, dispatched);
                NonNullList<ItemStack> grid = NonNullList.withSize(9, ItemStack.EMPTY);
                crafting.fillCraftingGrid(inputs, grid::set);
                for (ItemStack stack : grid) {
                    if (!stack.isEmpty()) dispatchedInputs.add(stack.copy());
                }
                CraftingInput actualInput = CraftingInput.ofPositioned(3, 3, grid).input();
                ItemStack output = crafting.assemble(actualInput, level);
                assertFalse(output.isEmpty());
                producedOutputs.add(output);
                for (ItemStack remainder : crafting.getRemainingItems(actualInput)) {
                    if (!remainder.isEmpty()) producedRemainders.add(remainder.copy());
                }
                return true;
            }

            @Override
            public boolean isBusy() { return false; }
        });
        cpu.network.inventory.contents.add(inputKey, 1);
        var untouchedCell = DysonBatchTestSupport.cell();
        assertTrue(untouchedCell.tryApplyExactTransaction(Map.of(), Map.of(
                inputKey.getId(), CraftingQuantity.of(10).toFluxValue(),
                outputKey.getId(), CraftingQuantity.of(10).toFluxValue())));
        cpu.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(untouchedCell, () -> {}), 0));
        KeyCounter used = new KeyCounter();
        used.add(inputKey, 1);
        var plan = new CraftingPlan(pattern.getPrimaryOutput(), 32, false, false, used,
                new KeyCounter(), new KeyCounter(), Map.of(pattern, 1L));
        assertFalse(DysonWorkbenchPatterns.isWorkbenchPlan(plan, level, cpu.network.grid, cpu.network.service));
        assertFalse(logic.canSubmit(plan));

        var submission = logic.trySubmitJob(cpu.network.grid, plan, DysonBatchTestSupport.SOURCE, null);

        assertTrue(submission.successful());
        assertNull(submission.link());
        var link = logic.getLastLink();
        assertNotNull(link);
        assertTrue(link.isStandalone());
        assertFalse(link.isDone());
        assertTrue(logic.hasJob());
        assertEquals(0, cpu.network.inventory.contents.get(inputKey));
        assertTrue(producedOutputs.isEmpty());
        logic.tickCraftingLogic(cpu.network.energy, cpu.network.service);
        assertEquals(1, dispatchedInputs.size());
        assertTrue(ItemStack.matches(ingredient, dispatchedInputs.getFirst()));
        assertEquals(1, producedOutputs.size());
        assertTrue(producedOutputs.getFirst().is(Items.DIAMOND));
        assertEquals(1, producedOutputs.getFirst().getCount());
        assertEquals(1, logic.getWaitingFor(outputKey));
        assertEquals(0, cpu.network.inventory.contents.get(outputKey));
        assertEquals(kind.equals("bucket") ? 1 : 0, producedRemainders.size());
        for (ItemStack remainder : producedRemainders) {
            assertTrue(remainder.is(Items.BUCKET));
            AEItemKey remainderKey = AEItemKey.of(remainder);
            assertEquals(1, logic.getWaitingFor(remainderKey));
            assertEquals(1, cpu.network.service.insertIntoCpus(remainderKey, 1, Actionable.MODULATE));
            assertEquals(0, logic.getWaitingFor(remainderKey));
        }
        assertEquals(0, cpu.network.service.insertIntoCpus(outputKey, 1, Actionable.MODULATE));
        assertEquals(1, cpu.network.inventory.insert(outputKey, 1, Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
        logic.tickCraftingLogic(cpu.network.energy, cpu.network.service);

        assertEquals(0, logic.getWaitingFor(outputKey));
        assertNull(logic.getFinalJobOutput());
        assertFalse(logic.hasJob());
        assertEquals(1, cpu.network.inventory.contents.get(outputKey));
        assertEquals(kind.equals("bucket") ? 1 : 0, cpu.network.inventory.contents.get(AEItemKey.of(Items.BUCKET)));
        assertEquals(CraftingQuantity.of(10), DysonBatchTestSupport.amount(untouchedCell, inputKey.getId()));
        assertEquals(CraftingQuantity.of(10), DysonBatchTestSupport.amount(untouchedCell, outputKey.getId()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2", "1e30", "1e(1e11)"})
    void encodedPatternsSurviveReloadAndDeliverCrossRecipeBatches(String requested) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var ingotRecipe = DysonWorkbenchPatternTestSupport.shaped("dedicated_ingots",
                new ItemStack(Items.IRON_INGOT), Map.of('I', net.minecraft.world.item.crafting.Ingredient.of(
                        Items.IRON_NUGGET)), "III", "III", "III");
        var blockRecipe = DysonWorkbenchPatternTestSupport.shaped("dedicated_blocks",
                new ItemStack(Items.IRON_BLOCK), Map.of('I', net.minecraft.world.item.crafting.Ingredient.of(
                        Items.IRON_INGOT)), "III", "III", "III");
        level.add(ingotRecipe);
        level.add(blockRecipe);
        Fixture fixture = new Fixture(level);
        ItemStack[] nuggetsGrid = new ItemStack[9];
        ItemStack[] ingotsGrid = new ItemStack[9];
        java.util.Arrays.setAll(nuggetsGrid, index -> new ItemStack(Items.IRON_NUGGET));
        java.util.Arrays.setAll(ingotsGrid, index -> new ItemStack(Items.IRON_INGOT));
        EncoderHost encoder = new EncoderHost(level);
        encoder.logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack(2));
        for (int slot = 0; slot < 2; slot++) {
            var recipe = slot == 0 ? ingotRecipe : blockRecipe;
            var inputs = java.util.Arrays.asList(slot == 0 ? nuggetsGrid : ingotsGrid);
            assertTrue(DysonPatternEncoder.selectRecipe(level, encoder.logic, recipe.id(), inputs,
                    DysonDedicatedPatternTestSupport.dedicatedPatternItem()));
            var encoded = DysonPatternEncoder.encodeCurrent(level, encoder.logic,
                    DysonDedicatedPatternTestSupport.dedicatedPatternItem());
            assertFalse(encoded.isEmpty());
            assertTrue(DysonPatternEncoder.commitEncoding(level, encoder.logic, encoded));
            assertEquals(1 - slot, encoder.logic.getBlankPatternInv().getStackInSlot(0).getCount());
            CompoundTag savedEncoder = new CompoundTag();
            encoder.logic.writeToNBT(savedEncoder, registries());
            encoder = new EncoderHost(level);
            encoder.logic.readFromNBT(roundTrip(savedEncoder), registries());
            assertEquals(recipe.id(), encoder.logic.selectedRecipe());
            ItemStack pattern = encoder.logic.getEncodedPatternInv().extractItem(0, 1, false);
            assertTrue(ItemStack.matches(encoded, pattern));
            assertTrue(fixture.handler().insertItem(slot, pattern, false).isEmpty());
            assertTrue(encoder.logic.getEncodedPatternInv().isEmpty());
        }
        assertTrue(encoder.logic.getBlankPatternInv().isEmpty());
        assertTrue(encoder.dirtyCalls > 0);
        fixture = restore(level, save(fixture));
        assertEquals(2, fixture.logic.getAvailablePatterns().size());
        var networkFixture = DysonCpuSessionTestSupport.fixture();
        networkFixture.network.service.addGlobalCraftingProvider(fixture.logic);
        var cell = DysonBatchTestSupport.cell();
        var nuggets = AEItemKey.of(Items.IRON_NUGGET);
        var blocks = AEItemKey.of(Items.IRON_BLOCK);
        var quantity = BatchQuantityInput.parse(requested);
        var required = quantity.multiply(CraftingQuantity.of(81));
        assertTrue(cell.tryApplyExactTransaction(Map.of(), Map.of(nuggets.getId(), required.toFluxValue())));
        networkFixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new appeng.me.storage.DriveWatcher(cell, () -> {}), 0));
        var preview = DysonWorkbenchBatchExecutor.preview(level, networkFixture.network.grid,
                DysonBatchTestSupport.SOURCE, blocks, quantity);
        assertEquals("ready", preview.status());
        assertEquals(required, DysonBatchTestSupport.amount(cell, nuggets.getId()));
        assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(cell, blocks.getId()));
        var session = new BatchPreviewSession();
        var previewId = UUID.randomUUID().toString();
        session.remember(previewId, BatchItemIdentity.token(blocks).toString(), requested,
                networkFixture.network.grid, 100, preview);
        var journal = new com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData();
        var request = UUID.randomUUID();

        var result = DysonAETerminalMenu.submitPreviewedBatch(level, networkFixture.network.grid,
                DysonBatchTestSupport.SOURCE, journal, UUID.randomUUID(), UUID.randomUUID(),
                request + "|" + BatchItemIdentity.token(blocks) + "|" + requested + "|" + previewId, session, 101);

        assertEquals("committed", result.status());
        assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(cell, nuggets.getId()));
        assertEquals(CraftingQuantity.zero(),
                DysonBatchTestSupport.amount(cell, AEItemKey.of(Items.IRON_INGOT).getId()));
        assertEquals(quantity, DysonBatchTestSupport.amount(cell, blocks.getId()));
        assertEquals(Map.of(nuggets.getId(), required), journal.get(request).inputs());
        assertFalse(networkFixture.logic.hasJob());
        assertEquals(0, networkFixture.network.linkAttachments);
        assertTrue(fixture.logic.getReturnInv().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"2, 2, true", "4, 0, true", "1, 1, false"})
    void encodedConcreteAlternativesSurviveReloadAndSubmitLadderBatches(
            int oakPlanks, int birchPlanks, boolean craftable) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var stickRecipe = DysonWorkbenchPatternTestSupport.shaped("dedicated_alternative_sticks",
                new ItemStack(Items.STICK, 4),
                Map.of('P', Ingredient.of(Items.OAK_PLANKS, Items.BIRCH_PLANKS)), "P", "P");
        var ladderRecipe = DysonWorkbenchPatternTestSupport.shaped("dedicated_alternative_ladders",
                new ItemStack(Items.LADDER, 3), Map.of('S', Ingredient.of(Items.STICK)),
                "S S", "SSS", "S S");
        level.add(stickRecipe);
        level.add(ladderRecipe);
        var patternInputs = List.of(
                java.util.Arrays.asList(DysonWorkbenchPatternTestSupport.grid(
                        new ItemStack(Items.OAK_PLANKS), ItemStack.EMPTY, ItemStack.EMPTY,
                        new ItemStack(Items.OAK_PLANKS))),
                java.util.Arrays.asList(DysonWorkbenchPatternTestSupport.grid(
                        new ItemStack(Items.BIRCH_PLANKS), ItemStack.EMPTY, ItemStack.EMPTY,
                        new ItemStack(Items.BIRCH_PLANKS))),
                java.util.Arrays.asList(DysonWorkbenchPatternTestSupport.grid(
                        new ItemStack(Items.STICK), ItemStack.EMPTY, new ItemStack(Items.STICK),
                        new ItemStack(Items.STICK), new ItemStack(Items.STICK), new ItemStack(Items.STICK),
                        new ItemStack(Items.STICK), ItemStack.EMPTY, new ItemStack(Items.STICK))));
        Fixture supplier = new Fixture(level);
        EncoderHost encoder = new EncoderHost(level);
        encoder.logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack(3));
        List<ItemStack> encodedPatterns = new ArrayList<>();
        for (int slot = 0; slot < patternInputs.size(); slot++) {
            var recipe = slot < 2 ? stickRecipe : ladderRecipe;
            assertTrue(DysonPatternEncoder.selectRecipe(level, encoder.logic, recipe.id(), patternInputs.get(slot),
                    DysonDedicatedPatternTestSupport.dedicatedPatternItem()));
            assertEquals(recipe.id(), encoder.logic.selectedRecipe());
            assertTrue(encoder.logic.getEncodedPatternInv().isEmpty());
            ItemStack encoded = DysonPatternEncoder.encodeCurrent(level, encoder.logic,
                    DysonDedicatedPatternTestSupport.dedicatedPatternItem());
            assertFalse(encoded.isEmpty());
            assertEquals(3 - slot, encoder.logic.getBlankPatternInv().getStackInSlot(0).getCount());
            assertTrue(DysonPatternEncoder.commitEncoding(level, encoder.logic, encoded));
            assertEquals(2 - slot, encoder.logic.getBlankPatternInv().getStackInSlot(0).getCount());
            CompoundTag savedEncoder = new CompoundTag();
            encoder.logic.writeToNBT(savedEncoder, registries());
            encoder = new EncoderHost(level);
            encoder.logic.readFromNBT(roundTrip(savedEncoder), registries());
            assertEquals(recipe.id(), encoder.logic.selectedRecipe());
            assertEquals(2 - slot, encoder.logic.getBlankPatternInv().getStackInSlot(0).getCount());
            ItemStack pattern = encoder.logic.getEncodedPatternInv().extractItem(0, 1, false);
            assertTrue(ItemStack.matches(encoded, pattern));
            encodedPatterns.add(pattern.copy());
            assertTrue(supplier.handler().isItemValid(slot, pattern));
            assertTrue(supplier.handler().insertItem(slot, pattern, false).isEmpty());
            assertTrue(encoder.logic.getEncodedPatternInv().isEmpty());
        }
        assertTrue(encoder.logic.getBlankPatternInv().isEmpty());
        assertTrue(encoder.dirtyCalls > 0);
        supplier = restore(level, save(supplier));
        for (int slot = 0; slot < encodedPatterns.size(); slot++) {
            assertTrue(ItemStack.matches(encodedPatterns.get(slot), supplier.logic.getPatternInv().getStackInSlot(slot)));
        }
        assertEquals(3, supplier.logic.getAvailablePatterns().size());
        var networkFixture = DysonCpuSessionTestSupport.fixture();
        networkFixture.network.service.addGlobalCraftingProvider(supplier.logic);
        var oak = AEItemKey.of(Items.OAK_PLANKS);
        var birch = AEItemKey.of(Items.BIRCH_PLANKS);
        var sticks = AEItemKey.of(Items.STICK);
        var ladders = AEItemKey.of(Items.LADDER);
        assertEquals(2, networkFixture.network.service.getCraftingFor(sticks).size());
        assertEquals(1, networkFixture.network.service.getCraftingFor(ladders).size());
        var stickAlternatives = DysonWorkbenchPatterns.loader(level, networkFixture.network.grid, Map.of()).apply(sticks);
        assertEquals(2, stickAlternatives.size());
        assertNotEquals(stickAlternatives.get(0).id(), stickAlternatives.get(1).id());
        assertEquals(Set.of(Map.of(oak, CraftingQuantity.of(2)), Map.of(birch, CraftingQuantity.of(2))),
                stickAlternatives.stream().map(recipe -> recipe.inputs()).collect(java.util.stream.Collectors.toSet()));
        assertTrue(stickAlternatives.stream().allMatch(recipe -> recipe.outputAmount().equals(CraftingQuantity.of(4))));
        Map<ResourceLocation, CraftingQuantity> initialInputs = new LinkedHashMap<>();
        initialInputs.put(oak.getId(), CraftingQuantity.of(oakPlanks));
        if (birchPlanks > 0) initialInputs.put(birch.getId(), CraftingQuantity.of(birchPlanks));
        ItemStack cellStack = new ItemStack(Items.STONE);
        List<ItemStack> persistedCellStates = new ArrayList<>();
        var cell = new DysonStorageCellInventory(cellStack, () -> persistedCellStates.add(cellStack.copy()),
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        for (var input : initialInputs.entrySet()) {
            assertTrue(cell.tryApplyExactTransaction(Map.of(), Map.of(input.getKey(), input.getValue().toFluxValue())));
        }
        networkFixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(cell, () -> {}), 0));
        ItemStack cellBefore = cellStack.copy();
        persistedCellStates.clear();
        var journal = new DysonBatchRequestSavedData();
        CompoundTag journalBefore = journal.save(new CompoundTag(), null);
        var quantity = CraftingQuantity.of(3);

        var preview = DysonWorkbenchBatchExecutor.preview(level, networkFixture.network.grid,
                DysonBatchTestSupport.SOURCE, ladders, quantity);

        assertEquals(craftable ? "ready" : "inputs", preview.status());
        assertTrue(ItemStack.matches(cellBefore, cellStack));
        assertTrue(persistedCellStates.isEmpty());
        assertEquals(journalBefore, journal.save(new CompoundTag(), null));
        assertFalse(journal.isDirty());
        assertFalse(networkFixture.logic.hasJob());
        assertEquals(0, networkFixture.network.linkAttachments);
        assertTrue(networkFixture.network.inventory.contents.isEmpty());
        var session = new BatchPreviewSession();
        String previewId = UUID.randomUUID().toString();
        session.remember(previewId, BatchItemIdentity.token(ladders).toString(), "3",
                networkFixture.network.grid, 100, preview);
        UUID request = UUID.randomUUID();

        var result = DysonAETerminalMenu.submitPreviewedBatch(level, networkFixture.network.grid,
                DysonBatchTestSupport.SOURCE, journal, UUID.randomUUID(), UUID.randomUUID(),
                request + "|" + BatchItemIdentity.token(ladders) + "|3|" + previewId, session, 101);

        if (craftable) {
            assertEquals("committed", result.status());
            assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(cell, oak.getId()));
            assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(cell, birch.getId()));
            assertEquals(quantity, DysonBatchTestSupport.amount(cell, ladders.getId()));
            assertEquals(CraftingQuantity.one(), DysonBatchTestSupport.amount(cell, sticks.getId()));
            assertEquals(2, cell.exactEntries().size());
            var receipt = journal.get(request);
            assertNotNull(receipt);
            assertEquals(DysonBatchRequestSavedData.State.COMMITTED, receipt.state());
            assertEquals(initialInputs, receipt.inputs());
            assertTrue(receipt.remaining().isEmpty());
            assertEquals(initialInputs.size() + 2, receipt.operation());
            assertFalse(persistedCellStates.isEmpty());
            for (ItemStack persisted : persistedCellStates) {
                var persistedCell = DysonBatchTestSupport.cell(persisted);
                assertTrue(DysonBatchTestSupport.amount(persistedCell, sticks.getId())
                        .compareTo(CraftingQuantity.one()) <= 0,
                        "Only the final spare stick may enter storage; the eight crafted sticks must remain symbolic");
            }
        } else {
            assertEquals("stale", result.status());
            assertTrue(preview.rows().stream().anyMatch(row -> !row.missing().equals("0")));
            assertTrue(ItemStack.matches(cellBefore, cellStack));
            assertEquals(CraftingQuantity.of(oakPlanks), DysonBatchTestSupport.amount(cell, oak.getId()));
            assertEquals(CraftingQuantity.of(birchPlanks), DysonBatchTestSupport.amount(cell, birch.getId()));
            assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(cell, sticks.getId()));
            assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(cell, ladders.getId()));
            assertTrue(persistedCellStates.isEmpty());
            assertNull(journal.get(request));
            assertEquals(journalBefore, journal.save(new CompoundTag(), null));
            assertFalse(journal.isDirty());
        }
        assertFalse(networkFixture.logic.hasJob());
        assertNull(networkFixture.logic.getFinalJobOutput());
        assertEquals(0, networkFixture.network.linkAttachments);
        assertTrue(networkFixture.network.inventory.contents.isEmpty());
        assertTrue(supplier.logic.getReturnInv().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"1, 1, true", "2, 0, true", "0, 2, true", "1, 0, false", "0, 1, false"})
    void encodedLogAlternativesSurviveReloadAndSubmitNestedLadderBatches(
            int oakLogs, int birchLogs, boolean craftable) throws Exception {
        var level = DysonWorkbenchPatternTestSupport.level();
        var oakPlankRecipe = DysonWorkbenchPatternTestSupport.shaped("dedicated_nested_oak_planks",
                new ItemStack(Items.OAK_PLANKS, 4), Map.of('L', Ingredient.of(Items.OAK_LOG)), "L");
        var birchPlankRecipe = DysonWorkbenchPatternTestSupport.shaped("dedicated_nested_birch_planks",
                new ItemStack(Items.BIRCH_PLANKS, 4), Map.of('L', Ingredient.of(Items.BIRCH_LOG)), "L");
        var stickRecipe = DysonWorkbenchPatternTestSupport.shaped("dedicated_nested_alternative_sticks",
                new ItemStack(Items.STICK, 4),
                Map.of('P', Ingredient.of(Items.OAK_PLANKS, Items.BIRCH_PLANKS)), "P", "P");
        var ladderRecipe = DysonWorkbenchPatternTestSupport.shaped("dedicated_nested_alternative_ladders",
                new ItemStack(Items.LADDER, 3), Map.of('S', Ingredient.of(Items.STICK)),
                "S S", "SSS", "S S");
        level.add(oakPlankRecipe);
        level.add(birchPlankRecipe);
        level.add(stickRecipe);
        level.add(ladderRecipe);
        var patternRecipes = List.of(oakPlankRecipe, birchPlankRecipe, stickRecipe, stickRecipe, ladderRecipe);
        var patternInputs = List.of(
                java.util.Arrays.asList(DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.OAK_LOG))),
                java.util.Arrays.asList(DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.BIRCH_LOG))),
                java.util.Arrays.asList(DysonWorkbenchPatternTestSupport.grid(
                        new ItemStack(Items.OAK_PLANKS), ItemStack.EMPTY, ItemStack.EMPTY,
                        new ItemStack(Items.OAK_PLANKS))),
                java.util.Arrays.asList(DysonWorkbenchPatternTestSupport.grid(
                        new ItemStack(Items.BIRCH_PLANKS), ItemStack.EMPTY, ItemStack.EMPTY,
                        new ItemStack(Items.BIRCH_PLANKS))),
                java.util.Arrays.asList(DysonWorkbenchPatternTestSupport.grid(
                        new ItemStack(Items.STICK), ItemStack.EMPTY, new ItemStack(Items.STICK),
                        new ItemStack(Items.STICK), new ItemStack(Items.STICK), new ItemStack(Items.STICK),
                        new ItemStack(Items.STICK), ItemStack.EMPTY, new ItemStack(Items.STICK))));
        Fixture supplier = new Fixture(level);
        EncoderHost encoder = new EncoderHost(level);
        encoder.logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack(patternInputs.size()));
        List<ItemStack> encodedPatterns = new ArrayList<>();
        for (int slot = 0; slot < patternInputs.size(); slot++) {
            var recipe = patternRecipes.get(slot);
            assertTrue(DysonPatternEncoder.selectRecipe(level, encoder.logic, recipe.id(), patternInputs.get(slot),
                    DysonDedicatedPatternTestSupport.dedicatedPatternItem()));
            assertEquals(recipe.id(), encoder.logic.selectedRecipe());
            assertTrue(encoder.logic.getEncodedPatternInv().isEmpty());
            ItemStack encoded = DysonPatternEncoder.encodeCurrent(level, encoder.logic,
                    DysonDedicatedPatternTestSupport.dedicatedPatternItem());
            assertFalse(encoded.isEmpty());
            assertEquals(patternInputs.size() - slot, encoder.logic.getBlankPatternInv().getStackInSlot(0).getCount());
            assertTrue(DysonPatternEncoder.commitEncoding(level, encoder.logic, encoded));
            assertEquals(patternInputs.size() - slot - 1,
                    encoder.logic.getBlankPatternInv().getStackInSlot(0).getCount());
            CompoundTag savedEncoder = new CompoundTag();
            encoder.logic.writeToNBT(savedEncoder, registries());
            encoder = new EncoderHost(level);
            encoder.logic.readFromNBT(roundTrip(savedEncoder), registries());
            assertEquals(recipe.id(), encoder.logic.selectedRecipe());
            assertEquals(patternInputs.size() - slot - 1,
                    encoder.logic.getBlankPatternInv().getStackInSlot(0).getCount());
            ItemStack pattern = encoder.logic.getEncodedPatternInv().extractItem(0, 1, false);
            assertTrue(ItemStack.matches(encoded, pattern));
            encodedPatterns.add(pattern.copy());
            assertTrue(supplier.handler().isItemValid(slot, pattern));
            assertTrue(supplier.handler().insertItem(slot, pattern, false).isEmpty());
            assertTrue(encoder.logic.getEncodedPatternInv().isEmpty());
        }
        assertTrue(encoder.logic.getBlankPatternInv().isEmpty());
        assertTrue(encoder.dirtyCalls > 0);
        assertTrue(supplier.host.dirtyCalls > 0);
        supplier = restore(level, save(supplier));
        for (int slot = 0; slot < encodedPatterns.size(); slot++) {
            assertTrue(ItemStack.matches(encodedPatterns.get(slot), supplier.logic.getPatternInv().getStackInSlot(slot)));
        }
        assertEquals(5, supplier.logic.getAvailablePatterns().size());
        var networkFixture = DysonCpuSessionTestSupport.fixture();
        networkFixture.network.service.addGlobalCraftingProvider(supplier.logic);
        var oak = AEItemKey.of(Items.OAK_LOG);
        var birch = AEItemKey.of(Items.BIRCH_LOG);
        var oakPlanks = AEItemKey.of(Items.OAK_PLANKS);
        var birchPlanks = AEItemKey.of(Items.BIRCH_PLANKS);
        var sticks = AEItemKey.of(Items.STICK);
        var ladders = AEItemKey.of(Items.LADDER);
        assertEquals(1, networkFixture.network.service.getCraftingFor(oakPlanks).size());
        assertEquals(1, networkFixture.network.service.getCraftingFor(birchPlanks).size());
        assertEquals(2, networkFixture.network.service.getCraftingFor(sticks).size());
        assertEquals(1, networkFixture.network.service.getCraftingFor(ladders).size());
        var loader = DysonWorkbenchPatterns.loader(level, networkFixture.network.grid, Map.of());
        var stickAlternatives = loader.apply(sticks);
        assertEquals(2, stickAlternatives.size());
        assertNotEquals(stickAlternatives.get(0).id(), stickAlternatives.get(1).id());
        assertEquals(Set.of(Map.of(oakPlanks, CraftingQuantity.of(2)), Map.of(birchPlanks, CraftingQuantity.of(2))),
                stickAlternatives.stream().map(recipe -> recipe.inputs()).collect(java.util.stream.Collectors.toSet()));
        assertTrue(stickAlternatives.stream().allMatch(recipe -> recipe.outputAmount().equals(CraftingQuantity.of(4))));
        var oakPlankPatterns = loader.apply(oakPlanks);
        var birchPlankPatterns = loader.apply(birchPlanks);
        assertEquals(1, oakPlankPatterns.size());
        assertEquals(1, birchPlankPatterns.size());
        assertEquals(Map.of(oak, CraftingQuantity.one()), oakPlankPatterns.getFirst().inputs());
        assertEquals(Map.of(birch, CraftingQuantity.one()), birchPlankPatterns.getFirst().inputs());
        assertEquals(CraftingQuantity.of(4), oakPlankPatterns.getFirst().outputAmount());
        assertEquals(CraftingQuantity.of(4), birchPlankPatterns.getFirst().outputAmount());
        Map<ResourceLocation, CraftingQuantity> initialInputs = new LinkedHashMap<>();
        if (oakLogs > 0) initialInputs.put(oak.getId(), CraftingQuantity.of(oakLogs));
        if (birchLogs > 0) initialInputs.put(birch.getId(), CraftingQuantity.of(birchLogs));
        bindBatchCellContentsComponent();
        ItemStack cellStack = new ItemStack(Items.STONE);
        List<ItemStack> persistedCellStates = new ArrayList<>();
        var cell = new DysonStorageCellInventory(cellStack, () -> persistedCellStates.add(cellStack.copy()),
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        for (var input : initialInputs.entrySet()) {
            assertTrue(cell.tryApplyExactTransaction(Map.of(), Map.of(input.getKey(), input.getValue().toFluxValue())));
        }
        assertEquals(initialInputs.size(), cell.exactEntries().size());
        networkFixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DriveWatcher(cell, () -> {}), 0));
        ItemStack cellBefore = cellStack.copy();
        persistedCellStates.clear();
        var journal = new DysonBatchRequestSavedData();
        CompoundTag journalBefore = journal.save(new CompoundTag(), registries());
        var quantity = CraftingQuantity.of(6);

        var preview = DysonWorkbenchBatchExecutor.preview(level, networkFixture.network.grid,
                DysonBatchTestSupport.SOURCE, ladders, quantity);

        assertEquals(craftable ? "ready" : "inputs", preview.status());
        assertTrue(ItemStack.matches(cellBefore, cellStack));
        assertTrue(persistedCellStates.isEmpty());
        assertEquals(journalBefore, journal.save(new CompoundTag(), registries()));
        assertFalse(journal.isDirty());
        assertFalse(networkFixture.logic.hasJob());
        assertEquals(0, networkFixture.network.linkAttachments);
        assertTrue(networkFixture.network.inventory.contents.isEmpty());
        var session = new BatchPreviewSession();
        String previewId = UUID.randomUUID().toString();
        session.remember(previewId, BatchItemIdentity.token(ladders).toString(), "6",
                networkFixture.network.grid, 100, preview);
        UUID request = UUID.randomUUID();

        var result = DysonAETerminalMenu.submitPreviewedBatch(level, networkFixture.network.grid,
                DysonBatchTestSupport.SOURCE, journal, UUID.randomUUID(), UUID.randomUUID(),
                request + "|" + BatchItemIdentity.token(ladders) + "|6|" + previewId, session, 101);

        if (craftable) {
            assertEquals("committed", result.status());
            assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(cell, oak.getId()));
            assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(cell, birch.getId()));
            assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(cell, oakPlanks.getId()));
            assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(cell, birchPlanks.getId()));
            assertEquals(quantity, DysonBatchTestSupport.amount(cell, ladders.getId()));
            assertEquals(CraftingQuantity.of(2), DysonBatchTestSupport.amount(cell, sticks.getId()));
            assertEquals(2, cell.exactEntries().size());
            var receipt = journal.get(request);
            assertNotNull(receipt);
            assertEquals(DysonBatchRequestSavedData.State.COMMITTED, receipt.state());
            assertEquals(initialInputs, receipt.inputs());
            assertTrue(receipt.remaining().isEmpty());
            assertNull(receipt.inFlight());
            assertEquals(initialInputs.size() + 2, receipt.operation());
            cell.persist();
            assertFalse(persistedCellStates.isEmpty());
            for (ItemStack persisted : persistedCellStates) {
                var persistedCell = DysonBatchTestSupport.cell(persisted);
                assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(persistedCell, oakPlanks.getId()));
                assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(persistedCell, birchPlanks.getId()));
                assertTrue(DysonBatchTestSupport.amount(persistedCell, sticks.getId())
                        .compareTo(CraftingQuantity.of(2)) <= 0,
                        "Only the two final spare sticks may enter storage; intermediate planks and sticks stay symbolic");
            }
            var restoredJournal = DysonBatchRequestSavedData.load(
                    roundTrip(journal.save(new CompoundTag(), registries())), registries());
            assertEquals(receipt, restoredJournal.get(request));
            ItemStack reloadedStack = ItemStack.parse(registries(),
                    roundTrip((CompoundTag) cellStack.save(registries()))).orElseThrow();
            assertTrue(ItemStack.matches(cellStack, reloadedStack));
            var reloaded = DysonBatchTestSupport.cell(reloadedStack);
            assertEquals(quantity, DysonBatchTestSupport.amount(reloaded, ladders.getId()));
            assertEquals(CraftingQuantity.of(2), DysonBatchTestSupport.amount(reloaded, sticks.getId()));
            assertEquals(2, reloaded.exactEntries().size());
            var reloadedStorage = new DriveWatcher(reloaded, () -> {});
            networkFixture.network.mounts.clear();
            networkFixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(reloadedStorage, 0));
            long extractedLadders = reloadedStorage.extract(ladders, 64L, Actionable.MODULATE,
                    DysonBatchTestSupport.SOURCE);
            assertEquals(6L, extractedLadders);
            assertTrue(ItemStack.matches(new ItemStack(Items.LADDER, 6),
                    ladders.toStack(Math.toIntExact(extractedLadders))));
            assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(reloaded, ladders.getId()));
            assertEquals(CraftingQuantity.of(2), DysonBatchTestSupport.amount(reloaded, sticks.getId()));
            long extractedSticks = reloadedStorage.extract(sticks, 64L, Actionable.MODULATE,
                    DysonBatchTestSupport.SOURCE);
            assertEquals(2L, extractedSticks);
            assertTrue(ItemStack.matches(new ItemStack(Items.STICK, 2),
                    sticks.toStack(Math.toIntExact(extractedSticks))));
            assertEquals(0L, reloadedStorage.extract(ladders, 64L, Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
            assertEquals(0L, reloadedStorage.extract(sticks, 64L, Actionable.MODULATE, DysonBatchTestSupport.SOURCE));
            assertTrue(reloaded.exactEntries().isEmpty());
            reloaded.persist();
            ItemStack emptiedStack = ItemStack.parse(registries(),
                    roundTrip((CompoundTag) reloadedStack.save(registries()))).orElseThrow();
            assertTrue(DysonBatchTestSupport.cell(emptiedStack).exactEntries().isEmpty());
        } else {
            assertEquals("stale", result.status());
            assertTrue(preview.rows().stream().anyMatch(row -> !row.missing().equals("0")));
            assertTrue(ItemStack.matches(cellBefore, cellStack));
            assertEquals(CraftingQuantity.of(oakLogs), DysonBatchTestSupport.amount(cell, oak.getId()));
            assertEquals(CraftingQuantity.of(birchLogs), DysonBatchTestSupport.amount(cell, birch.getId()));
            assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(cell, oakPlanks.getId()));
            assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(cell, birchPlanks.getId()));
            assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(cell, sticks.getId()));
            assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(cell, ladders.getId()));
            assertTrue(persistedCellStates.isEmpty());
            assertNull(journal.get(request));
            assertEquals(journalBefore, journal.save(new CompoundTag(), registries()));
            assertFalse(journal.isDirty());
        }
        assertFalse(networkFixture.logic.hasJob());
        assertNull(networkFixture.logic.getFinalJobOutput());
        assertEquals(0, networkFixture.network.linkAttachments);
        assertTrue(networkFixture.network.inventory.contents.isEmpty());
        assertTrue(supplier.logic.getReturnInv().isEmpty());
    }

    private static void bindBatchCellContentsComponent() {
        if (BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(DysonBatchTestSupport.CONTENTS) != null) return;
        GameData.unfreezeData();
        try {
            Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
                    ResourceLocation.fromNamespaceAndPath("dyson_provider_test", "batch_cell_contents"),
                    DysonBatchTestSupport.CONTENTS);
        } finally {
            BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                    .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
        }
    }

    @ParameterizedTest
    @CsvSource({"smelting, 2, none", "blasting, 2, none", "smelting, 1e30, none", "blasting, 1e30, none",
            "smelting, 1e(1e11), none", "blasting, 1e(1e11), none",
            "smelting, 2, same-output", "blasting, 2, same-output",
            "smelting, 2, different-output", "blasting, 2, different-output",
            "smelting, 1e(1e11), same-output", "blasting, 1e(1e11), same-output"})
    void encodedCookingPatternsDeliverThroughTheRealProviderAndTerminal(
            String kind, String requested, String coexistence)
            throws Exception {
        CookingProcessingMachineAdapterTest.bootstrap();
        var configuration = new CookingProcessingMachineAdapterTest();
        configuration.installMemoryConfiguration();
        try {
            var machine = new CookingProcessingMachineAdapterTest.Fixture();
            RecipeHolder<?> recipe = kind.equals("smelting")
                    ? DysonDedicatedPatternTestSupport.smelting("encoded_flow_smelting",
                    Items.IRON_ORE, Items.IRON_INGOT)
                    : DysonDedicatedPatternTestSupport.blasting("encoded_flow_blasting",
                    Items.IRON_ORE, Items.IRON_INGOT);
            RecipeHolder<?> alternative = null;
            if (!coexistence.equals("none")) {
                var output = coexistence.equals("different-output") ? Items.GOLD_INGOT : Items.IRON_INGOT;
                alternative = kind.equals("smelting")
                        ? DysonDedicatedPatternTestSupport.blasting("encoded_flow_alternative", Items.IRON_ORE, output)
                        : DysonDedicatedPatternTestSupport.smelting("encoded_flow_alternative", Items.IRON_ORE, output);
            }
            machine.level.getRecipeManager().replaceRecipes(alternative == null
                    ? List.of(recipe) : List.of(recipe, alternative));
            var quantity = BatchQuantityInput.parse(requested);
            var energy = quantity.multiply(CraftingQuantity.of(12_000));
            machine.upgrades(12_500_000_000L, 0, 0);
            machine.stock(quantity.toFluxValue());
            machine.energy(energy.toFluxValue());
            var defaultRecipe = kind.equals("smelting") || alternative == null ? recipe : alternative;
            assertEquals(defaultRecipe.id(), machine.machine.previewCookingBatch(
                    machine.player, Items.IRON_ORE).recipe().id());
            var sourceBefore = machine.source.saveWithoutMetadata(registries()).copy();
            var machineBefore = machine.machine.saveWithoutMetadata(registries()).copy();

            var encoder = new EncoderHost(machine.level);
            encoder.logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack());
            assertTrue(DysonPatternEncoder.selectRecipe(machine.level, encoder.logic, recipe.id(),
                    List.of(new ItemStack(Items.IRON_ORE)),
                    DysonDedicatedPatternTestSupport.dedicatedPatternItem()));
            ItemStack encoded = DysonPatternEncoder.encodeCurrent(machine.level, encoder.logic,
                    DysonDedicatedPatternTestSupport.dedicatedPatternItem());
            assertFalse(encoded.isEmpty());
            assertEquals(1, encoder.logic.getBlankPatternInv().getStackInSlot(0).getCount());
            assertTrue(encoder.logic.getEncodedPatternInv().isEmpty());
            assertTrue(DysonPatternEncoder.commitEncoding(machine.level, encoder.logic, encoded));
            assertTrue(encoder.logic.getBlankPatternInv().isEmpty());
            assertTrue(encoder.dirtyCalls > 0);
            CompoundTag savedEncoder = new CompoundTag();
            encoder.logic.writeToNBT(savedEncoder, registries());
            encoder = new EncoderHost(machine.level);
            encoder.logic.readFromNBT(roundTrip(savedEncoder), registries());
            assertEquals(recipe.id(), encoder.logic.selectedRecipe());
            ItemStack extracted = encoder.logic.getEncodedPatternInv().extractItem(0, 1, false);
            assertTrue(ItemStack.matches(encoded, extracted));
            assertTrue(encoder.logic.getEncodedPatternInv().isEmpty());

            var supplier = new Fixture(machine.level);
            assertTrue(supplier.handler().insertItem(0, extracted, false).isEmpty());
            supplier = restore(machine.level, save(supplier));
            supplier = restore(machine.level, save(supplier));
            var published = supplier.logic.getAvailablePatterns();
            assertEquals(1, published.size());
            assertInstanceOf(AEProcessingPattern.class, published.getFirst());
            assertEquals(DysonPatternCodec.binding(encoded),
                    DysonPatternCodec.binding(published.getFirst().getDefinition().toStack()));
            var network = DysonCpuSessionTestSupport.fixture();
            registerProvider(supplier, network.network);
            network.network.nodes.add(DysonBatchTestSupport.proxy(IGridNode.class,
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "getGrid" -> network.network.grid;
                        case "isActive", "isOnline" -> true;
                        case "getOwner" -> machine.machine;
                        case "getService" -> null;
                        default -> throw new UnsupportedOperationException(method.getName());
                    }));
            var outputKey = AEItemKey.of(Items.IRON_INGOT);
            assertEquals(published, network.network.service.getCraftingFor(outputKey));
            ItemStack destinationStack = new ItemStack(AE2Integration.DYSON_STORAGE_CELL.get());
            var destination = new DysonStorageCellInventory(destinationStack, null,
                    DysonStorageCellInventory.Kind.ITEM, true);
            var separate = DysonBatchTestSupport.cell();
            var separateGrid = new DysonCpuSessionTestSupport.Network();
            network.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                    new DriveWatcher(destination, () -> {}), 0));
            separateGrid.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                    new DriveWatcher(separate, () -> {}), 100));
            var terminal = UUID.randomUUID();
            var journal = new OreProcessingOrderJournal();
            var session = new CookingProcessingTerminalSession();
            String previewId = UUID.randomUUID().toString();
            var preview = CookingProcessingPlanPage.decode(session.preview(machine.level, network.network.grid,
                    machine.player, terminal, previewId + "|" + BatchItemIdentity.token(outputKey)
                            + "|" + requested + "|0", 100));
            assertNotNull(preview);
            assertEquals("ready", preview.status());
            assertEquals(1, preview.total());
            var choice = preview.rows().getFirst();
            assertEquals("ready", choice.status());
            assertEquals(recipe.id().toString(), choice.recipe());
            assertEquals(BatchPlanPreview.count(quantity), choice.operations());
            assertEquals(BatchPlanPreview.count(quantity), choice.outputAmount());
            assertEquals(BatchPlanPreview.count(energy), choice.energy());
            assertEquals(sourceBefore, machine.source.saveWithoutMetadata(registries()));
            assertEquals(machineBefore, machine.machine.saveWithoutMetadata(registries()));
            assertTrue(journal.pending(machine.player.getUUID(), terminal).isEmpty());
            assertTrue(destination.getExactAmount(outputKey.getId()).isZero());
            String payload = preview.id() + "|" + preview.output() + "|" + preview.amount() + "|" + choice.id();

            var result = session.submit(machine.level, network.network.grid, DysonBatchTestSupport.SOURCE,
                    journal, machine.player, terminal, payload, 101);

            assertEquals("delivered", result.status());
            var order = journal.get(result.id());
            assertEquals(OreProcessingOrderJournal.Stage.DELIVERED, order.stage());
            assertEquals(quantity, order.inputAmount());
            assertEquals(energy, order.energyAmount());
            assertEquals(quantity, order.outputAmount());
            assertEquals(1L, order.deliveryOperation());
            assertTrue(order.inputSettled() && order.energySettled() && order.parallelSettled());
            assertTrue(machine.source.getAbsoluteMiningInventory().getItemAmount(
                    AEItemKey.of(Items.IRON_ORE).getId()).isZero());
            assertTrue(machine.source.getLocalUpgradeEnergy().isZero());
            assertEquals(quantity, DysonBatchTestSupport.amount(destination, outputKey.getId()));
            assertTrue(destination.getExactAmount(AEItemKey.of(Items.GOLD_INGOT).getId()).isZero());
            assertTrue(separate.getExactAmount(outputKey.getId()).isZero());
            assertTrue(network.network.inventory.contents.isEmpty());
            assertTrue(machine.machine.getProductInventory().itemEntries().isEmpty());
            assertTrue(supplier.logic.getReturnInv().isEmpty());
            assertFalse(network.logic.hasJob());
            assertEquals(0, network.network.linkAttachments);
            assertEquals(defaultRecipe.id(), machine.machine.previewCookingBatch(
                    machine.player, Items.IRON_ORE).recipe().id());
            assertEquals("stale", session.submit(machine.level, network.network.grid, DysonBatchTestSupport.SOURCE,
                    journal, machine.player, terminal, payload, 102).status());
            journal = OreProcessingOrderJournal.load(roundTrip(journal.save(new CompoundTag(), null)), null);
            ItemStack reloadedStack = ItemStack.parse(registries(),
                    roundTrip((CompoundTag) destinationStack.save(registries()))).orElseThrow();
            var reloaded = new DysonStorageCellInventory(reloadedStack, null,
                    DysonStorageCellInventory.Kind.ITEM, true);
            network.network.mounts.clear();
            network.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                    new DriveWatcher(reloaded, () -> {}), 0));
            assertEquals("delivered", DysonCookingProcessingOrders.resume(machine.level, network.network.grid,
                    DysonBatchTestSupport.SOURCE, journal, machine.player, terminal, result.id()).status());
            assertEquals(quantity, DysonBatchTestSupport.amount(reloaded, outputKey.getId()));
        } finally {
            configuration.restoreConfiguration();
        }
    }

    @ParameterizedTest
    @CsvSource({"smelting, extract", "blasting, extract", "smelting, unplug", "blasting, unplug",
            "smelting, recipe-removed", "blasting, recipe-removed", "smelting, same-id", "blasting, same-id",
            "smelting, binding", "blasting, binding", "smelting, renamed", "blasting, renamed"})
    void realProviderChangesRejectOldCookingPreviewsWithoutDebiting(String kind, String change) throws Exception {
        CookingProcessingMachineAdapterTest.bootstrap();
        var configuration = new CookingProcessingMachineAdapterTest();
        configuration.installMemoryConfiguration();
        try {
            var machine = new CookingProcessingMachineAdapterTest.Fixture();
            machine.upgrades(1, 0, 0);
            String recipePath = "stale_encoded_" + kind;
            RecipeHolder<?> recipe = kind.equals("smelting")
                    ? DysonDedicatedPatternTestSupport.smelting(recipePath, Items.IRON_ORE, Items.IRON_INGOT)
                    : DysonDedicatedPatternTestSupport.blasting(recipePath, Items.IRON_ORE, Items.IRON_INGOT);
            machine.level.getRecipeManager().replaceRecipes(List.of(recipe));
            var encoder = new EncoderHost(machine.level);
            encoder.logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack());
            assertTrue(DysonPatternEncoder.selectRecipe(machine.level, encoder.logic, recipe.id(),
                    List.of(new ItemStack(Items.IRON_ORE)),
                    DysonDedicatedPatternTestSupport.dedicatedPatternItem()));
            ItemStack encoded = DysonPatternEncoder.encodeCurrent(machine.level, encoder.logic,
                    DysonDedicatedPatternTestSupport.dedicatedPatternItem());
            assertTrue(DysonPatternEncoder.commitEncoding(machine.level, encoder.logic, encoded));
            assertTrue(encoder.logic.getBlankPatternInv().isEmpty());
            var supplier = new Fixture(machine.level);
            assertTrue(supplier.handler().insertItem(0,
                    encoder.logic.getEncodedPatternInv().extractItem(0, 1, false), false).isEmpty());
            supplier = restore(machine.level, save(supplier));
            var network = DysonCpuSessionTestSupport.fixture();
            IGridNode providerNode = registerProvider(supplier, network.network);
            network.network.nodes.add(DysonBatchTestSupport.proxy(IGridNode.class,
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "getGrid" -> network.network.grid;
                        case "isActive", "isOnline" -> true;
                        case "getOwner" -> machine.machine;
                        case "getService" -> null;
                        default -> throw new UnsupportedOperationException(method.getName());
                    }));
            var output = AEItemKey.of(Items.IRON_INGOT);
            var destination = DysonBatchTestSupport.cell();
            network.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                    new DriveWatcher(destination, () -> {}), 0));
            var journal = new OreProcessingOrderJournal();
            var terminal = UUID.randomUUID();
            var session = new CookingProcessingTerminalSession();
            var preview = CookingProcessingPlanPage.decode(session.preview(machine.level, network.network.grid,
                    machine.player, terminal, UUID.randomUUID() + "|" + output.getId() + "|2|0", 100));
            assertNotNull(preview);
            assertEquals("ready", preview.status());
            assertEquals(1, preview.total());
            assertEquals("ready", preview.rows().getFirst().status());
            var sourceBefore = machine.source.saveWithoutMetadata(registries()).copy();
            var machineBefore = machine.machine.saveWithoutMetadata(registries()).copy();
            var journalBefore = journal.save(new CompoundTag(), null).copy();
            switch (change) {
                case "extract" -> {
                    assertTrue(ItemStack.matches(encoded, supplier.handler().extractItem(0, 1, false)));
                    assertTrue(network.network.service.getCraftingFor(output).isEmpty());
                }
                case "unplug" -> {
                    network.network.service.removeNode(providerNode);
                    network.network.nodes.remove(providerNode);
                    assertTrue(network.network.service.getCraftingFor(output).isEmpty());
                    assertTrue(ItemStack.matches(encoded, supplier.logic.getPatternInv().getStackInSlot(0)));
                }
                case "recipe-removed" -> machine.level.getRecipeManager().replaceRecipes(List.of());
                case "same-id" -> {
                    RecipeHolder<?> replacement = kind.equals("smelting")
                            ? DysonDedicatedPatternTestSupport.smelting(recipePath, Items.IRON_ORE, Items.IRON_INGOT)
                            : DysonDedicatedPatternTestSupport.blasting(recipePath, Items.IRON_ORE, Items.IRON_INGOT);
                    assertEquals(recipe.id(), replacement.id());
                    assertNotEquals(recipe.value(), replacement.value());
                    machine.level.getRecipeManager().replaceRecipes(List.of(replacement));
                }
                case "binding", "renamed" -> {
                    ItemStack changed = supplier.handler().extractItem(0, 1, false);
                    assertTrue(ItemStack.matches(encoded, changed));
                    if (change.equals("binding")) {
                        DysonDedicatedPatternTestSupport.bind(changed, kind,
                                DysonDedicatedPatternTestSupport.recipeId("missing_binding"));
                        assertTrue(supplier.handler().insertItem(0, changed, false).isEmpty());
                        assertTrue(ItemStack.matches(changed, supplier.logic.getPatternInv().getStackInSlot(0)));
                        assertTrue(network.network.service.getCraftingFor(output).isEmpty());
                    } else {
                        changed.set(DataComponents.CUSTOM_NAME, Component.literal("Renamed valid pattern"));
                        assertTrue(supplier.handler().insertItem(0, changed, false).isEmpty());
                        assertEquals(1, network.network.service.getCraftingFor(output).size());
                        assertNotEquals(DysonPatternCodec.decode(encoded, machine.level).getDefinition(),
                                network.network.service.getCraftingFor(output).iterator().next().getDefinition());
                    }
                }
                default -> throw new AssertionError(change);
            }

            var result = session.submit(machine.level, network.network.grid, DysonBatchTestSupport.SOURCE, journal,
                    machine.player, terminal, preview.id() + "|" + preview.output() + "|" + preview.amount()
                            + "|" + preview.rows().getFirst().id(), 101);

            assertEquals("stale", result.status());
            assertNull(result.id());
            assertEquals(sourceBefore, machine.source.saveWithoutMetadata(registries()));
            assertEquals(machineBefore, machine.machine.saveWithoutMetadata(registries()));
            assertEquals(journalBefore, journal.save(new CompoundTag(), null));
            assertFalse(journal.isDirty());
            assertTrue(destination.getExactAmount(output.getId()).isZero());
            assertTrue(network.network.inventory.contents.isEmpty());
            assertTrue(machine.machine.getProductInventory().itemEntries().isEmpty());
            assertFalse(network.logic.hasJob());
            assertEquals(0, network.network.linkAttachments);
        } finally {
            configuration.restoreConfiguration();
        }
    }

    private static IGridNode registerProvider(Fixture supplier, DysonCpuSessionTestSupport.Network network) {
        IGridNode provider = DysonBatchTestSupport.proxy(IGridNode.class,
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "getGrid" -> network.grid;
                    case "isActive", "isOnline" -> network.powered;
                    case "getOwner" -> supplier.host.blockEntity;
                    case "getService" -> arguments[0] == ICraftingProvider.class ? supplier.logic : null;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == arguments[0];
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        supplier.nodeProbe.gridNode = provider;
        network.nodes.add(provider);
        network.service.addNode(provider, null);
        return provider;
    }

    private static PreparedPattern prepare(
            DysonWorkbenchPatternTestSupport.RecipeLevel level, PatternKind kind, String path) {
        return switch (kind) {
            case CRAFTING -> {
                var recipe = DysonDedicatedPatternTestSupport.crafting(path, Items.IRON_INGOT, Items.GOLD_INGOT);
                level.add(recipe);
                yield new PreparedPattern(DysonPatternCodec.encodeCrafting(level, recipe,
                        DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_INGOT)),
                        false, false, DysonDedicatedPatternTestSupport.dedicatedPatternItem()),
                        recipe, AEItemKey.of(Items.IRON_INGOT), AEItemKey.of(Items.GOLD_INGOT));
            }
            case SMELTING -> {
                var recipe = DysonDedicatedPatternTestSupport.smelting(path, Items.IRON_ORE, Items.GOLD_INGOT);
                level.add(recipe);
                yield new PreparedPattern(DysonPatternCodec.encodeCooking(level, recipe,
                        new ItemStack(Items.IRON_ORE), DysonDedicatedPatternTestSupport.dedicatedPatternItem()),
                        recipe, AEItemKey.of(Items.IRON_ORE), AEItemKey.of(Items.GOLD_INGOT));
            }
            case BLASTING -> {
                var recipe = DysonDedicatedPatternTestSupport.blasting(path, Items.RAW_IRON, Items.GOLD_INGOT);
                level.add(recipe);
                yield new PreparedPattern(DysonPatternCodec.encodeCooking(level, recipe,
                        new ItemStack(Items.RAW_IRON), DysonDedicatedPatternTestSupport.dedicatedPatternItem()),
                        recipe, AEItemKey.of(Items.RAW_IRON), AEItemKey.of(Items.GOLD_INGOT));
            }
        };
    }

    private static ItemStack backend(ItemStack dedicated, PatternKind kind) {
        ItemStack backend = (kind == PatternKind.CRAFTING
                ? AEItems.CRAFTING_PATTERN : AEItems.PROCESSING_PATTERN).stack();
        backend.applyComponents(dedicated.getComponentsPatch());
        return backend;
    }

    private static void assertStalePatternRejected(
            Fixture fixture, PreparedPattern prepared, IPatternDetails previouslyPublished) {
        assertEquals(1, fixture.logic.dcpAddon$getPatterns().size());
        assertTrue(fixture.logic.getAvailablePatterns().isEmpty());
        KeyCounter inputs = new KeyCounter();
        inputs.add(prepared.input(), 1);
        int activeChecks = fixture.nodeProbe.activeChecks;
        int savesBefore = fixture.host.dirtyCalls;
        assertFalse(fixture.logic.pushPattern(previouslyPublished, new KeyCounter[]{inputs}));
        assertEquals(activeChecks, fixture.nodeProbe.activeChecks, "Stale patterns must be rejected before AE2 grid checks");
        assertEquals(1, inputs.get(prepared.input()));
        assertEquals(savesBefore, fixture.host.dirtyCalls);
        assertTrue(fixture.logic.getReturnInv().isEmpty());
        assertTrue(fixture.logic.getAvailablePatterns().isEmpty());
        assertTrue(ItemStack.matches(prepared.stack(), fixture.logic.getPatternInv().getStackInSlot(0)));
    }

    private static CompoundTag save(Fixture fixture) throws java.io.IOException {
        CompoundTag saved = new CompoundTag();
        fixture.logic.writeToNBT(saved, registries());
        return roundTrip(saved);
    }

    private static CompoundTag roundTrip(CompoundTag saved) throws java.io.IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(saved, bytes);
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()), NbtAccounter.unlimitedHeap());
    }

    private static Fixture restore(ServerLevel level, CompoundTag saved) {
        Fixture fixture = new Fixture(level);
        fixture.logic.readFromNBT(saved, registries());
        fixture.logic.updatePatterns();
        return fixture;
    }

    private static HolderLookup.Provider registries() {
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    private static Map<AEItemKey, Integer> itemCounts(List<ItemStack> stacks) {
        Map<AEItemKey, Integer> result = new LinkedHashMap<>();
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty()) result.merge(AEItemKey.of(stack), stack.getCount(), Integer::sum);
        }
        return result;
    }

    private static final class NodeProbe {
        private int activeChecks;
        private IGridNode gridNode;
        private final IManagedGridNode node = DysonBatchTestSupport.proxy(
                IManagedGridNode.class, (proxy, method, arguments) -> {
                    if (method.getReturnType() == IManagedGridNode.class) return proxy;
                    if (method.getName().equals("getNode")) return gridNode;
                    if (method.getName().equals("isActive")) activeChecks++;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
    }

    private enum PatternKind {
        CRAFTING,
        SMELTING,
        BLASTING
    }

    private enum Damage {
        MISSING_BINDING,
        MISSING_PAYLOAD,
        MISSING_RECIPE,
        FORGED_OUTPUT
    }

    private enum LegacyContents {
        NATIVE_CRAFTING,
        NATIVE_PROCESSING,
        ORDINARY_ITEM,
        DAMAGED_DEDICATED
    }

    private record PreparedPattern(ItemStack stack, RecipeHolder<?> recipe, AEItemKey input, AEItemKey output) {
        PreparedPattern {
            assertFalse(stack.isEmpty(), "Fixture must encode a valid dedicated pattern");
            assertNotNull(DysonPatternCodec.binding(stack));
        }
    }

    private static final class EncoderHost implements IPatternTerminalLogicHost {
        private final ServerLevel level;
        private final DysonPatternEncodingLogic logic;
        private int dirtyCalls;

        EncoderHost(ServerLevel level) {
            this.level = level;
            logic = new DysonPatternEncodingLogic(this);
        }

        @Override
        public DysonPatternEncodingLogic getLogic() { return logic; }

        @Override
        public Level getLevel() { return level; }

        @Override
        public void markForSave() { dirtyCalls++; }
    }

    private static final class Fixture {
        final Host host;
        final TestLogic logic;
        final NodeProbe nodeProbe = new NodeProbe();

        Fixture(ServerLevel level) {
            host = new Host(new FixtureBlockEntity(level));
            logic = new TestLogic(nodeProbe.node, host);
            host.logic = logic;
        }

        IItemHandler handler() {
            return new DysonPatternProviderItemHandler(logic);
        }
    }

    private static final class ImportPlayer extends Player {
        private Level testLevel;
        private Inventory testInventory;
        private Abilities testAbilities;
        private List<Component> messages;

        private ImportPlayer(Level level) {
            super(level, BlockPos.ZERO, 0.0F, new com.mojang.authlib.GameProfile(UUID.randomUUID(), "dyson_test"));
        }

        static ImportPlayer create(Level level, boolean creative) throws ReflectiveOperationException {
            var unsafeType = Class.forName("sun.misc.Unsafe");
            var singleton = unsafeType.getDeclaredField("theUnsafe");
            singleton.setAccessible(true);
            var player = (ImportPlayer) unsafeType.getMethod("allocateInstance", Class.class)
                    .invoke(singleton.get(null), ImportPlayer.class);
            player.testLevel = level;
            player.testAbilities = new Abilities();
            player.testAbilities.instabuild = creative;
            player.testInventory = new Inventory(player);
            player.messages = new ArrayList<>();
            return player;
        }

        @Override public Level level() { return testLevel; }
        @Override public Inventory getInventory() { return testInventory; }
        @Override public Abilities getAbilities() { return testAbilities; }
        @Override public boolean isCreative() { return testAbilities.instabuild; }
        @Override public boolean isSpectator() { return false; }
        @Override public void sendSystemMessage(Component message) { messages.add(message); }
    }

    private static final class Host implements PatternProviderLogicHost {
        private final BlockEntity blockEntity;
        private PatternProviderLogic logic;
        private int dirtyCalls;

        Host(BlockEntity blockEntity) {
            this.blockEntity = blockEntity;
        }

        @Override
        public PatternProviderLogic getLogic() {
            return logic;
        }

        @Override
        public BlockEntity getBlockEntity() {
            return blockEntity;
        }

        @Override
        public EnumSet<Direction> getTargets() {
            return EnumSet.noneOf(Direction.class);
        }

        @Override
        public void saveChanges() {
            dirtyCalls++;
        }

        @Override
        public AEItemKey getTerminalIcon() {
            return AEItemKey.of(Items.CRAFTING_TABLE);
        }

        @Override
        public ItemStack getMainMenuIcon() {
            return new ItemStack(Items.CRAFTING_TABLE);
        }
    }

    private static final class FixtureBlockEntity extends BlockEntity {
        FixtureBlockEntity(Level level) {
            super(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
            setLevel(level);
        }
    }

    private static final class TestLogic extends DysonPatternProviderLogic implements DysonPatternProviderAccessor {
        TestLogic(IManagedGridNode node, PatternProviderLogicHost host) {
            super(node, host);
        }

        @Override
        @SuppressWarnings("unchecked")
        public List<IPatternDetails> dcpAddon$getPatterns() {
            return (List<IPatternDetails>) getParentField("patterns");
        }

        @Override
        @SuppressWarnings("unchecked")
        public Set<AEKey> dcpAddon$getPatternInputs() {
            return (Set<AEKey>) getParentField("patternInputs");
        }

        private Object getParentField(String name) {
            try {
                Field field = PatternProviderLogic.class.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(this);
            } catch (ReflectiveOperationException exception) {
                throw new AssertionError("AE2 test accessor could not read " + name, exception);
            }
        }
    }
}
