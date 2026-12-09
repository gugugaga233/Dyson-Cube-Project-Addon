package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.amount;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.cell;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DysonWorkbenchBatchReplayIntegrationTest {
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID TERMINAL = UUID.randomUUID();

    @Test
    void readyPreviewCannotBeSubmittedOnAnotherReadyNetwork() throws Exception {
        var origin = fixture(DysonWorkbenchPatternTestSupport.level());
        var destination = fixture(origin.level);
        var journal = new DysonBatchRequestSavedData();
        UUID requestId = UUID.randomUUID();
        var originPreview = preview(origin, 100);
        preview(destination, 100);
        assertNotEquals(origin.cpu.network.grid, destination.cpu.network.grid);
        var originBefore = snapshot(origin, journal);
        var destinationBefore = snapshot(destination, journal);

        var result = submit(destination, journal, requestId, originPreview, 101);

        assertRejected(result);
        assertEquals(originBefore, snapshot(origin, journal));
        assertEquals(destinationBefore, snapshot(destination, journal));
        assertNull(journal.get(requestId));
        assertNoCpuDispatch(origin);
        assertNoCpuDispatch(destination);
    }

    @Test
    void readyPreviewOnItsOwnNetworkCommitsOnceAndProducesWithdrawableItems() throws Exception {
        var fixture = fixture(DysonWorkbenchPatternTestSupport.level());
        var journal = new DysonBatchRequestSavedData();
        UUID requestId = UUID.randomUUID();
        var before = snapshot(fixture, journal);
        var preview = preview(fixture, 100);
        assertEquals(before, snapshot(fixture, journal));

        var result = submit(fixture, journal, requestId, preview, 101);

        assertCommitted(fixture, journal, requestId, result);
        assertFalse(preview.session.ready(preview.id, preview.output, preview.amount,
                fixture.cpu.network.grid, 102));
        assertEquals(9, withdrawAllOutput(fixture));
        assertEquals(CraftingQuantity.of(9), amount(fixture.inventory, fixture.input.getId()));
        assertNoCpuDispatch(fixture);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void consecutiveOldPreviewReplaysCannotDebitOrDeliverAgain(boolean reuseRequestId) throws Exception {
        var fixture = fixture(DysonWorkbenchPatternTestSupport.level());
        var journal = new DysonBatchRequestSavedData();
        UUID requestId = UUID.randomUUID();
        var preview = preview(fixture, 100);
        var committed = submit(fixture, journal, requestId, preview, 101);
        assertCommitted(fixture, journal, requestId, committed);
        var afterCommit = snapshot(fixture, journal);

        for (int attempt = 0; attempt < 3; attempt++) {
            UUID replayId = reuseRequestId ? requestId : UUID.randomUUID();
            var replayed = submit(fixture, journal, replayId, preview, 102 + attempt);

            assertRejected(replayed);
            assertEquals(afterCommit, snapshot(fixture, journal));
            if (!reuseRequestId) assertNull(journal.get(replayId));
            assertNoCpuDispatch(fixture);
        }

        assertEquals(9, withdrawAllOutput(fixture));
        assertEquals(CraftingQuantity.of(9), amount(fixture.inventory, fixture.input.getId()));
        assertEquals(afterCommit.journal, journal.save(new CompoundTag(), null));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void freshReadyPreviewsReuseRetainedFinishedRequestWithoutSettlingAgain(boolean withdrawFirst)
            throws Exception {
        var fixture = fixture(DysonWorkbenchPatternTestSupport.level());
        var journal = new DysonBatchRequestSavedData();
        UUID requestId = UUID.randomUUID();
        var originalPreview = preview(fixture, 100);
        var committed = submit(fixture, journal, requestId, originalPreview, 101);
        assertCommitted(fixture, journal, requestId, committed);
        long collected = withdrawFirst ? withdrawAllOutput(fixture) : 0;
        var afterCommit = snapshot(fixture, journal);

        for (int attempt = 0; attempt < 2; attempt++) {
            int tick = 110 + attempt * 10;
            var freshPreview = preview(fixture, tick);
            assertNotEquals(originalPreview.id, freshPreview.id);
            assertEquals(afterCommit, snapshot(fixture, journal));

            var repeated = submit(fixture, journal, requestId, freshPreview, tick + 1);

            assertEquals(committed, repeated);
            assertEquals(afterCommit, snapshot(fixture, journal));
            assertFalse(freshPreview.session.ready(freshPreview.id, freshPreview.output,
                    freshPreview.amount, fixture.cpu.network.grid, tick + 2));
            assertNoCpuDispatch(fixture);
        }

        collected += withdrawAllOutput(fixture);
        assertEquals(9, collected);
        assertEquals(CraftingQuantity.of(9), amount(fixture.inventory, fixture.input.getId()));
        assertEquals(afterCommit.journal, journal.save(new CompoundTag(), null));
        assertEquals(1, afterCommit.journal.getList("requests", net.minecraft.nbt.Tag.TAG_COMPOUND).size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"output", "amount"})
    void readyPreviewRejectsChangedOutputOrAmountTokensWithoutSideEffects(String changedField)
            throws Exception {
        var fixture = fixture(DysonWorkbenchPatternTestSupport.level());
        var journal = new DysonBatchRequestSavedData();
        UUID requestId = UUID.randomUUID();
        var original = preview(fixture, 100);
        var changed = new Preview(original.id,
                changedField.equals("output") ? BatchItemIdentity.token(AEItemKey.of(Items.DIAMOND)).toString()
                        : original.output,
                changedField.equals("amount") ? "18" : original.amount, original.session);
        var before = snapshot(fixture, journal);

        var result = submit(fixture, journal, requestId, changed, 101);

        assertRejected(result);
        assertEquals(before, snapshot(fixture, journal));
        assertNull(journal.get(requestId));
        assertNoCpuDispatch(fixture);
    }

    private static Fixture fixture(DysonWorkbenchPatternTestSupport.RecipeLevel level)
            throws ReflectiveOperationException {
        var cpu = DysonCpuSessionTestSupport.fixture();
        var input = AEItemKey.of(Items.IRON_INGOT);
        var output = AEItemKey.of(Items.IRON_NUGGET);
        NonNullList<Ingredient> ingredients = NonNullList.create();
        ingredients.add(Ingredient.of(Items.IRON_INGOT));
        RecipeHolder<CraftingRecipe> recipe = new RecipeHolder<>(
                ResourceLocation.fromNamespaceAndPath("dyson_batch_replay_test", "ingot_to_nuggets"),
                new ShapelessRecipe("", CraftingBookCategory.MISC, new ItemStack(Items.IRON_NUGGET, 9),
                        ingredients));
        var pattern = DysonWorkbenchPatternTestSupport.encode(level, recipe, false,
                DysonWorkbenchPatternTestSupport.grid(new ItemStack(Items.IRON_INGOT)));
        var provider = new DysonCpuSessionTestSupport.Provider(pattern);
        cpu.network.service.addGlobalCraftingProvider(provider);
        assertTrue(cpu.network.service.getCraftingFor(output).contains(pattern));
        assertNotNull(DysonWorkbenchPatterns.describe(pattern, level));
        var inventory = cell();
        assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                Map.of(input.getId(), CraftingQuantity.of(10).toFluxValue())));
        MEStorage storage = new DriveWatcher(inventory, () -> {});
        cpu.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(storage, 0));
        assertTrue(DysonWorkbenchBatchExecutor.hasBatchUnits(cpu.network.grid));
        assertTrue(cpu.network.grid.getEnergyService().isNetworkPowered());
        return new Fixture(level, cpu, provider, inventory, storage, input, output);
    }

    private static Preview preview(Fixture fixture, int tick) {
        var plan = DysonWorkbenchBatchExecutor.preview(fixture.level, fixture.cpu.network.grid, SOURCE,
                fixture.output, CraftingQuantity.of(9));
        assertEquals("ready", plan.status());
        String id = UUID.randomUUID().toString();
        String output = BatchItemIdentity.token(fixture.output).toString();
        var session = new BatchPreviewSession();
        session.remember(id, output, "9", fixture.cpu.network.grid, tick, plan);
        assertTrue(session.ready(id, output, "9", fixture.cpu.network.grid, tick + 1));
        return new Preview(id, output, "9", session);
    }

    private static DysonWorkbenchBatchExecutor.Result submit(
            Fixture fixture, DysonBatchRequestSavedData journal, UUID requestId, Preview preview, int tick) {
        String payload = requestId + "|" + preview.output + "|" + preview.amount + "|" + preview.id;
        return DysonAETerminalMenu.submitPreviewedBatch(fixture.level, fixture.cpu.network.grid, SOURCE,
                journal, OWNER, TERMINAL, payload, preview.session, tick);
    }

    private static void assertRejected(DysonWorkbenchBatchExecutor.Result result) {
        assertEquals("stale", result.status());
        assertNull(result.requestId());
        assertEquals("", result.remaining());
    }

    private static void assertCommitted(Fixture fixture, DysonBatchRequestSavedData journal,
                                        UUID requestId, DysonWorkbenchBatchExecutor.Result result) {
        assertEquals("committed", result.status());
        assertEquals(requestId, result.requestId());
        assertEquals(CraftingQuantity.zero().toString(), result.remaining());
        var request = journal.get(requestId);
        assertNotNull(request);
        assertEquals(OWNER, request.owner());
        assertEquals(TERMINAL, request.terminal());
        assertEquals(BatchItemIdentity.token(fixture.output), request.output());
        assertEquals(CraftingQuantity.of(9), request.requested());
        assertEquals(Map.of(fixture.input.getId(), CraftingQuantity.one()), request.inputs());
        assertEquals(DysonBatchRequestSavedData.State.COMMITTED, request.state());
        assertEquals(2, request.operation());
        assertTrue(request.remaining().isEmpty());
        assertEquals(request.inputs(), request.escrow());
        assertNull(request.inFlight());
        assertTrue(journal.pending(OWNER, TERMINAL).isEmpty());
        assertEquals(CraftingQuantity.of(9), amount(fixture.inventory, fixture.input.getId()));
        assertEquals(CraftingQuantity.of(9), amount(fixture.inventory, fixture.output.getId()));
        assertEquals(0, fixture.cpu.network.modulatedPowerCalls);
        assertTrue(fixture.cpu.network.inventory.contents.isEmpty());
        assertNoCpuDispatch(fixture);
    }

    private static long withdrawAllOutput(Fixture fixture) {
        long available = fixture.storage.extract(fixture.output, 64, Actionable.SIMULATE, SOURCE);
        long extracted = fixture.storage.extract(fixture.output, 64, Actionable.MODULATE, SOURCE);
        assertEquals(available, extracted);
        assertEquals(0, fixture.storage.extract(fixture.output, 64, Actionable.MODULATE, SOURCE));
        assertEquals(CraftingQuantity.zero(), amount(fixture.inventory, fixture.output.getId()));
        return extracted;
    }

    private static NetworkState snapshot(Fixture fixture, DysonBatchRequestSavedData journal) {
        Map<ResourceLocation, CraftingQuantity> exactInventory = new LinkedHashMap<>();
        fixture.inventory.exactEntries().forEach(entry ->
                exactInventory.put(entry.id(), CraftingQuantity.from(entry.amount())));
        Map<AEKey, Long> ordinaryInventory = new LinkedHashMap<>();
        for (var entry : fixture.cpu.network.inventory.contents) {
            ordinaryInventory.put(entry.getKey(), entry.getLongValue());
        }
        return new NetworkState(Map.copyOf(exactInventory), Map.copyOf(ordinaryInventory),
                fixture.cpu.network.modulatedPowerCalls, fixture.cpu.network.cacheInvalidations,
                fixture.cpu.network.linkAttachments, journal.save(new CompoundTag(), null));
    }

    private static void assertNoCpuDispatch(Fixture fixture) {
        assertTrue(fixture.provider.dispatched.isEmpty());
        assertFalse(fixture.cpu.logic.hasJob());
        assertEquals(0, fixture.cpu.network.linkAttachments);
    }

    private record Fixture(DysonWorkbenchPatternTestSupport.RecipeLevel level,
                           DysonCpuSessionTestSupport.Fixture cpu,
                           DysonCpuSessionTestSupport.Provider provider,
                           DysonStorageCellInventory inventory, MEStorage storage,
                           AEItemKey input, AEItemKey output) {
    }

    private record Preview(String id, String output, String amount, BatchPreviewSession session) {
    }

    private record NetworkState(Map<ResourceLocation, CraftingQuantity> exactInventory,
                                Map<AEKey, Long> ordinaryInventory, int modulatedPowerCalls,
                                int cacheInvalidations, int linkAttachments, CompoundTag journal) {
    }
}
