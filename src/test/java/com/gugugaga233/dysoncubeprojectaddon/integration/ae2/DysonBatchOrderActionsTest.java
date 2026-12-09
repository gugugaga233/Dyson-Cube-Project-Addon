package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.amount;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.networking.IGrid;
import appeng.api.stacks.AEItemKey;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.testsupport.TestRuntimeRegistrationContext;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.Request;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.State;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.Transfer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@Isolated("Uses registered Dyson cells, real workbench patterns and binary persistence codecs")
class DysonBatchOrderActionsTest {
    private static final ResourceLocation NUGGET = ResourceLocation.parse("minecraft:iron_nugget");
    private static final ResourceLocation INGOT = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation BLOCK = ResourceLocation.parse("minecraft:iron_block");
    private static final ResourceLocation DIAMOND = ResourceLocation.parse("minecraft:diamond");

    @BeforeAll
    static void initializeRegisteredCellFixture() {
        TestRuntimeRegistrationContext.ensureInitializedFor(DysonWorkbenchBatchPersistenceIntegrationTest.class);
    }

    @ParameterizedTest
    @CsvSource({"false, 2", "true, 2", "false, 2E30", "true, 2E30",
            "false, 2E(1E11)", "true, 2E(1E11)"})
    void resumeDeliversOnlyTheSelectedRealOrderAndConsumesTheWholeSnapshot(boolean bulk, String count)
            throws Exception {
        var fixture = new Fixture(bulk);
        CraftingQuantity requested = BatchQuantityInput.parse(count);
        CraftingQuantity otherAmount = requested.multiply(CraftingQuantity.of(3));
        List<Request> orders = fixture.blockedOutputOrders(requested, otherAmount);
        Request selected = orders.getFirst();
        Request other = orders.getLast();
        var page = fixture.page(0, 100);
        assertEquals(2, page.rows().size());
        String payload = payload(page, selected.id(), "resume");

        var result = fixture.action(payload, 101);

        assertEquals("committed", result.status());
        assertEquals(selected.id(), result.requestId());
        assertEquals(State.COMMITTED, fixture.journal.get(selected.id()).state());
        assertTrue(fixture.journal.get(selected.id()).remaining().isEmpty());
        assertEquals(other, fixture.journal.get(other.id()));
        fixture.assertBalances(CraftingQuantity.zero(), requested);
        fixture.assertNoAssemblerWork();
        CompoundTag after = fixture.journal.save(new CompoundTag(), null);
        CompoundTag contents = fixture.contents();

        assertEquals("stale_order", fixture.action(payload, 102).status());
        assertEquals("stale_order", fixture.action(payload(page, other.id(), "resume"), 102).status());
        assertEquals(after, fixture.journal.save(new CompoundTag(), null));
        assertEquals(contents, fixture.contents());

        fixture.reload();
        assertEquals(other, fixture.journal.get(other.id()));
        fixture.assertBalances(CraftingQuantity.zero(), requested);
        var refreshed = fixture.page(0, 103);
        assertEquals(1, refreshed.total());
        assertEquals("committed", fixture.action(payload(refreshed, other.id(), "resume"), 104).status());
        fixture.assertBalances(CraftingQuantity.zero(), requested.add(otherAmount));
        assertEquals(State.COMMITTED, fixture.journal.get(other.id()).state());
        fixture.assertNoAssemblerWork();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void cancellingAnOutputPendingOrderDoesNotRefundOrDeliverEitherOrder(boolean bulk) throws Exception {
        var fixture = new Fixture(bulk);
        List<Request> orders = fixture.blockedOutputOrders(CraftingQuantity.of(2), CraftingQuantity.of(3));
        Request selected = orders.getFirst();
        Request other = orders.getLast();
        assertEquals(Map.of(NUGGET, CraftingQuantity.of(162)), selected.escrow());
        var page = fixture.page(0, 100);
        CompoundTag before = fixture.journal.save(new CompoundTag(), null);
        CompoundTag contents = fixture.contents();
        int saves = fixture.saves.get();

        var result = fixture.action(payload(page, selected.id(), "cancel"), 101);

        assertEquals("pending", result.status());
        assertEquals(selected.id(), result.requestId());
        assertEquals(before, fixture.journal.save(new CompoundTag(), null));
        assertEquals(contents, fixture.contents());
        assertEquals(saves, fixture.saves.get());
        assertEquals(other, fixture.journal.get(other.id()));
        fixture.assertBalances(CraftingQuantity.zero(), CraftingQuantity.zero());
        assertEquals("stale_order", fixture.action(payload(page, selected.id(), "resume"), 102).status());

        fixture.reload();
        assertEquals(selected, fixture.journal.get(selected.id()));
        assertEquals(other, fixture.journal.get(other.id()));
        fixture.assertBalances(CraftingQuantity.zero(), CraftingQuantity.zero());
        var refreshed = fixture.page(0, 103);
        assertEquals("committed", fixture.action(payload(refreshed, selected.id(), "resume"), 104).status());
        fixture.assertBalances(CraftingQuantity.zero(), CraftingQuantity.of(2));
        assertEquals(other, fixture.journal.get(other.id()));
        fixture.assertNoAssemblerWork();
    }

    @ParameterizedTest
    @CsvSource({"false, 81", "true, 81", "false, 2E30", "true, 2E30",
            "false, 2E(1E11)", "true, 2E(1E11)"})
    void refundResumeReturnsOnlySelectedEscrowWithoutUnitsAndSurvivesRealCellBinaryReload(
            boolean bulk, String count) throws Exception {
        var fixture = new Fixture(bulk);
        CraftingQuantity refund = BatchQuantityInput.parse(count);
        CraftingQuantity otherRefund = refund.multiply(CraftingQuantity.of(3));
        Request selected = fixture.extractedOrder(refund, State.REFUND_PENDING);
        Request other = fixture.extractedOrder(otherRefund, State.REFUND_PENDING);
        fixture.cpu.network.cpus().clear();
        fixture.cpu.removeBatchUnits();
        assertTrue(fixture.cpu.network.cpus().isEmpty());
        assertFalse(DysonWorkbenchBatchExecutor.hasBatchUnits(fixture.cpu.network.grid));
        fixture.assertBalances(CraftingQuantity.zero(), CraftingQuantity.zero());
        var page = fixture.page(0, 100);
        String oldPayload = payload(page, selected.id(), "resume");

        var result = fixture.action(oldPayload, 101);

        assertEquals("refunded", result.status());
        assertEquals(selected.id(), result.requestId());
        assertEquals(State.ROLLED_BACK, fixture.journal.get(selected.id()).state());
        assertTrue(fixture.journal.get(selected.id()).escrow().isEmpty());
        assertEquals(selected.remaining(), fixture.journal.get(selected.id()).remaining());
        assertEquals(other, fixture.journal.get(other.id()));
        fixture.assertBalances(refund, CraftingQuantity.zero());
        assertTrue(fixture.saves.get() > 0);
        UUID cellIdentity = fixture.inventory.batchIdentity();

        fixture.reload();

        assertEquals(cellIdentity, fixture.inventory.batchIdentity());
        assertEquals(State.ROLLED_BACK, fixture.journal.get(selected.id()).state());
        assertEquals(other, fixture.journal.get(other.id()));
        fixture.assertBalances(refund, CraftingQuantity.zero());
        CompoundTag beforeReplay = fixture.journal.save(new CompoundTag(), null);
        CompoundTag contents = fixture.contents();
        assertEquals("stale_order", fixture.action(oldPayload, 102).status());
        assertEquals(beforeReplay, fixture.journal.save(new CompoundTag(), null));
        assertEquals(contents, fixture.contents());

        var refreshed = fixture.page(0, 103);
        assertEquals(1, refreshed.total());
        assertEquals("refunded", fixture.action(payload(refreshed, other.id(), "resume"), 104).status());
        fixture.assertBalances(refund.add(otherRefund), CraftingQuantity.zero());
        fixture.reload();
        fixture.assertBalances(refund.add(otherRefund), CraftingQuantity.zero());
        assertEquals(State.ROLLED_BACK, fixture.journal.get(other.id()).state());
        fixture.assertNoAssemblerWork();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void cancellingOnePartiallyExtractedOrderRefundsOnlyItsActualEscrow(boolean bulk) throws Exception {
        var fixture = new Fixture(bulk);
        Request selected = fixture.extractedOrder(CraftingQuantity.of(81), State.EXTRACTING);
        Request other = fixture.extractedOrder(CraftingQuantity.of(243), State.EXTRACTING);
        var page = fixture.page(0, 100);

        var result = fixture.action(payload(page, selected.id(), "cancel"), 101);

        assertEquals("refunded", result.status());
        assertEquals(selected.id(), result.requestId());
        assertEquals(State.ROLLED_BACK, fixture.journal.get(selected.id()).state());
        assertTrue(fixture.journal.get(selected.id()).escrow().isEmpty());
        assertEquals(other, fixture.journal.get(other.id()));
        fixture.assertBalances(CraftingQuantity.of(81), CraftingQuantity.zero());
        fixture.reload();
        fixture.assertBalances(CraftingQuantity.of(81), CraftingQuantity.zero());
        assertEquals(other, fixture.journal.get(other.id()));
        fixture.assertNoAssemblerWork();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void reviewingOneAmbiguousOrderPreservesEveryQuantityWithoutAnyCellTransaction(boolean bulk)
            throws Exception {
        var fixture = new Fixture(bulk);
        CraftingQuantity huge = BatchQuantityInput.parse("2E(1E11)");
        Request selected = fixture.reviewOrder(huge);
        Request other = fixture.reviewOrder(CraftingQuantity.of(3));
        var page = fixture.page(0, 100);
        CompoundTag contents = fixture.contents();
        int saves = fixture.saves.get();

        var result = fixture.action(payload(page, selected.id(), "review"), 101);

        assertEquals("review_resolved", result.status());
        assertEquals(selected.id(), result.requestId());
        Request acknowledged = fixture.journal.get(selected.id());
        assertEquals(State.MANUALLY_RESOLVED, acknowledged.state());
        assertEquals(selected.id(), acknowledged.id());
        assertEquals(selected.owner(), acknowledged.owner());
        assertEquals(selected.terminal(), acknowledged.terminal());
        assertEquals(selected.output(), acknowledged.output());
        assertEquals(selected.requested(), acknowledged.requested());
        assertEquals(selected.inputs(), acknowledged.inputs());
        assertEquals(selected.remaining(), acknowledged.remaining());
        assertEquals(selected.escrow(), acknowledged.escrow());
        assertEquals(selected.operation(), acknowledged.operation());
        assertNull(acknowledged.inFlight());
        assertEquals(other, fixture.journal.get(other.id()));
        assertEquals(contents, fixture.contents());
        assertEquals(saves, fixture.saves.get());
        fixture.assertBalances(CraftingQuantity.zero(), CraftingQuantity.zero());
        assertEquals("stale_order", fixture.action(payload(page, other.id(), "review"), 102).status());

        fixture.reload();
        assertEquals(acknowledged, fixture.journal.get(selected.id()));
        assertEquals(other, fixture.journal.get(other.id()));
        fixture.assertBalances(CraftingQuantity.zero(), CraftingQuantity.zero());
        assertEquals(1, fixture.page(0, 103).total());
        fixture.assertNoAssemblerWork();
    }

    @Test
    void preciseReviewAcknowledgementRejectsWrongScopeWrongStateAndRepeatedConfirmation() {
        var journal = new DysonBatchRequestSavedData();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        Request selected = pending(journal, owner, terminal, State.NEEDS_REVIEW);
        Request other = pending(journal, owner, terminal, State.NEEDS_REVIEW);
        Request output = pending(journal, owner, terminal, State.OUTPUT_PENDING);
        CompoundTag before = journal.save(new CompoundTag(), null);

        assertFalse(journal.acknowledgeNeedsReview(UUID.randomUUID(), terminal, selected.id()));
        assertFalse(journal.acknowledgeNeedsReview(owner, UUID.randomUUID(), selected.id()));
        assertFalse(journal.acknowledgeNeedsReview(owner, terminal, UUID.randomUUID()));
        assertFalse(journal.acknowledgeNeedsReview(owner, terminal, output.id()));
        assertEquals(before, journal.save(new CompoundTag(), null));

        assertTrue(journal.acknowledgeNeedsReview(owner, terminal, selected.id()));
        assertEquals(selected.acknowledgeReview(), journal.get(selected.id()));
        assertEquals(other, journal.get(other.id()));
        assertEquals(output, journal.get(output.id()));
        CompoundTag resolved = journal.save(new CompoundTag(), null);
        assertFalse(journal.acknowledgeNeedsReview(owner, terminal, selected.id()));
        assertEquals(resolved, journal.save(new CompoundTag(), null));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "{}", "snapshot|request|resume", "x"})
    void malformedPayloadsDoNotChangeTheJournalOrRealCell(String payload) throws Exception {
        var fixture = new Fixture(true);
        pending(fixture.journal, fixture.owner, fixture.terminal, State.OUTPUT_PENDING);
        fixture.page(0, 100);
        fixture.assertRejectedUnchanged("invalid", payload, fixture.journal, fixture.owner,
                fixture.terminal, fixture.cpu.network.grid, 101);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing_field", "extra_field", "bad_snapshot", "bad_request",
            "bad_action", "empty_action", "oversized"})
    void invalidActionFieldsAreRejectedBeforeTouchingBalances(String scenario) throws Exception {
        var fixture = new Fixture(true);
        Request selected = pending(fixture.journal, fixture.owner, fixture.terminal, State.OUTPUT_PENDING);
        var page = fixture.page(0, 100);
        String valid = payload(page, selected.id(), "resume");
        String malformed = switch (scenario) {
            case "missing_field" -> page.id() + "|" + selected.id();
            case "extra_field" -> valid + "|extra";
            case "bad_snapshot" -> "g".repeat(36) + "|" + selected.id() + "|resume";
            case "bad_request" -> page.id() + "|" + "g".repeat(36) + "|resume";
            case "bad_action" -> payload(page, selected.id(), "resume_all");
            case "empty_action" -> payload(page, selected.id(), "");
            case "oversized" -> valid + " ".repeat(1000);
            default -> throw new AssertionError(scenario);
        };

        fixture.assertRejectedUnchanged("invalid", malformed, fixture.journal, fixture.owner,
                fixture.terminal, fixture.cpu.network.grid, 101);
    }

    @ParameterizedTest
    @ValueSource(strings = {"owner", "terminal", "network", "journal", "expired", "backward",
            "snapshot", "request", "foreign_owner_request", "foreign_terminal_request",
            "state", "remaining", "escrow", "operation", "page", "hidden_order", "cleared"})
    void staleOrUnauthorizedActionsNeverMutateAnyOrderOrBalance(String scenario) throws Exception {
        var fixture = new Fixture(true);
        Request selected = pending(fixture.journal, fixture.owner, fixture.terminal, State.OUTPUT_PENDING);
        Request other = pending(fixture.journal, fixture.owner, fixture.terminal, State.REFUND_PENDING);
        Request foreignOwner = pending(fixture.journal, UUID.randomUUID(), fixture.terminal, State.OUTPUT_PENDING);
        Request foreignTerminal = pending(fixture.journal, fixture.owner, UUID.randomUUID(), State.OUTPUT_PENDING);
        for (int index = 0; index < 5; index++) {
            pending(fixture.journal, fixture.owner, fixture.terminal, State.OUTPUT_PENDING);
        }
        var page = fixture.page(0, 100);
        UUID hidden = fixture.journal.pending(fixture.owner, fixture.terminal).stream().map(Request::id)
                .filter(id -> page.rows().stream().noneMatch(row -> row.id().equals(id.toString())))
                .findFirst().orElseThrow();
        UUID target = switch (scenario) {
            case "request" -> UUID.randomUUID();
            case "foreign_owner_request" -> foreignOwner.id();
            case "foreign_terminal_request" -> foreignTerminal.id();
            case "hidden_order" -> hidden;
            default -> selected.id();
        };
        if (List.of("state", "remaining", "escrow", "operation").contains(scenario)) {
            fixture.journal.put(new Request(selected.id(), selected.owner(), selected.terminal(),
                    selected.output(), selected.requested(),
                    scenario.equals("state") ? State.REFUND_PENDING : selected.state(), selected.inputs(),
                    scenario.equals("remaining") ? Map.of(BLOCK, CraftingQuantity.one()) : selected.remaining(),
                    scenario.equals("escrow") ? Map.of(NUGGET, CraftingQuantity.one()) : selected.escrow(),
                    scenario.equals("operation") ? selected.operation() + 1 : selected.operation(), null));
        }
        if (scenario.equals("page")) fixture.page(1, 100);
        if (scenario.equals("cleared")) fixture.session.clear();
        var journal = scenario.equals("journal") ? reload(fixture.journal) : fixture.journal;
        String action = scenario.equals("snapshot") ? UUID.randomUUID() + "|" + target + "|resume"
                : payload(page, target, "resume");

        fixture.assertRejectedUnchanged("stale_order", action, journal,
                scenario.equals("owner") ? UUID.randomUUID() : fixture.owner,
                scenario.equals("terminal") ? UUID.randomUUID() : fixture.terminal,
                scenario.equals("network") ? new DysonBatchTestSupport.Grid().grid : fixture.cpu.network.grid,
                scenario.equals("expired") ? 201 : scenario.equals("backward") ? 99 : 101);

        assertEquals(other, fixture.journal.get(other.id()));
        assertEquals(foreignOwner, fixture.journal.get(foreignOwner.id()));
        assertEquals(foreignTerminal, fixture.journal.get(foreignTerminal.id()));
    }

    @Test
    void selectingAValidOrderConsumesItsSnapshotEvenWhenPowerPreventsDelivery() throws Exception {
        var fixture = new Fixture(true);
        Request selected = pending(fixture.journal, fixture.owner, fixture.terminal, State.OUTPUT_PENDING);
        var page = fixture.page(0, 100);
        String payload = payload(page, selected.id(), "resume");
        fixture.cpu.network.powered = false;
        CompoundTag before = fixture.journal.save(new CompoundTag(), null);
        CompoundTag contents = fixture.contents();

        assertEquals("power", fixture.action(payload, 101).status());
        assertEquals(before, fixture.journal.save(new CompoundTag(), null));
        assertEquals(contents, fixture.contents());
        fixture.cpu.network.powered = true;
        assertEquals("stale_order", fixture.action(payload, 102).status());
        assertEquals(before, fixture.journal.save(new CompoundTag(), null));
        var refreshed = fixture.page(0, 103);
        assertEquals("committed", fixture.action(payload(refreshed, selected.id(), "resume"), 104).status());
        fixture.assertBalances(CraftingQuantity.zero(), CraftingQuantity.of(2));
        fixture.assertNoAssemblerWork();
    }

    private static String payload(BatchOrderPage.Response page, UUID requestId, String action) {
        return page.id() + "|" + requestId + "|" + action;
    }

    private static Request pending(DysonBatchRequestSavedData journal, UUID owner, UUID terminal, State state) {
        Request request = journal.prepare(UUID.randomUUID(), owner, terminal, BLOCK, CraftingQuantity.of(2),
                Map.of(NUGGET, CraftingQuantity.of(162)), Map.of(BLOCK, CraftingQuantity.of(2)));
        journal.put(request.withState(state));
        return journal.get(request.id());
    }

    private static DysonBatchRequestSavedData reload(DysonBatchRequestSavedData journal) {
        return DysonBatchRequestSavedData.load(binary(journal.save(new CompoundTag(), null)), null);
    }

    private static ItemStack reload(ItemStack stack) {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        return ItemStack.parse(provider, binary((CompoundTag) stack.save(provider))).orElseThrow();
    }

    private static CompoundTag binary(CompoundTag tag) {
        try {
            var bytes = new ByteArrayOutputStream();
            NbtIo.write(tag, new DataOutputStream(bytes));
            return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        } catch (IOException failure) {
            throw new AssertionError("Unable to reload the selected order and real Dyson cell", failure);
        }
    }

    private static final class Fixture {
        final DysonWorkbenchPatternTestSupport.RecipeLevel level;
        final DysonCpuSessionTestSupport.Fixture cpu;
        final DysonCpuSessionTestSupport.Provider provider;
        final UUID owner = UUID.randomUUID();
        final UUID terminal = UUID.randomUUID();
        final BatchOrderSession session = new BatchOrderSession();
        final AtomicInteger saves = new AtomicInteger();
        final boolean bulk;
        DysonBatchRequestSavedData journal = new DysonBatchRequestSavedData();
        ItemStack stack;
        DysonStorageCellInventory inventory;
        DriveWatcher watcher;

        Fixture(boolean bulk) throws ReflectiveOperationException {
            this.bulk = bulk;
            level = DysonWorkbenchPatternTestSupport.level();
            cpu = DysonCpuSessionTestSupport.fixture();
            var ingots = DysonWorkbenchPatternTestSupport.shaped("order_management_ingots",
                    new ItemStack(Items.IRON_INGOT), Map.of('N', Ingredient.of(Items.IRON_NUGGET)),
                    "NNN", "NNN", "NNN");
            var blocks = DysonWorkbenchPatternTestSupport.shaped("order_management_blocks",
                    new ItemStack(Items.IRON_BLOCK), Map.of('I', Ingredient.of(Items.IRON_INGOT)),
                    "III", "III", "III");
            ItemStack[] nuggets = new ItemStack[9];
            ItemStack[] iron = new ItemStack[9];
            for (int index = 0; index < 9; index++) {
                nuggets[index] = new ItemStack(Items.IRON_NUGGET);
                iron[index] = new ItemStack(Items.IRON_INGOT);
            }
            provider = new DysonCpuSessionTestSupport.Provider(
                    DysonWorkbenchPatternTestSupport.encode(level, ingots, false, nuggets),
                    DysonWorkbenchPatternTestSupport.encode(level, blocks, false, iron));
            cpu.network.service.addGlobalCraftingProvider(provider);
            stack = new ItemStack(bulk ? AE2Integration.DYSON_STORAGE_CELL.get()
                    : AE2Integration.DYSON_EXACT_STORAGE_CELL.get());
            mountCell();
            assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                    Map.of(DIAMOND, CraftingQuantity.of(17).toFluxValue())));
        }

        void mountCell() {
            inventory = new DysonStorageCellInventory(stack, saves::incrementAndGet,
                    DysonStorageCellInventory.Kind.ITEM, bulk);
            watcher = new DriveWatcher(inventory, () -> { });
            cpu.network.mounts.clear();
            cpu.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(watcher, 0));
        }

        List<Request> blockedOutputOrders(CraftingQuantity first, CraftingQuantity second) {
            CraftingQuantity totalDebit = first.add(second).multiply(CraftingQuantity.of(81));
            assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(NUGGET, totalDebit.toFluxValue())));
            watcher.setAllowInsertion(false);
            UUID firstId = UUID.randomUUID();
            UUID secondId = UUID.randomUUID();
            for (var order : List.of(Map.entry(firstId, first), Map.entry(secondId, second))) {
                var result = DysonWorkbenchBatchExecutor.execute(level, cpu.network.grid, SOURCE,
                        journal, owner, terminal, order.getKey(), AEItemKey.of(Items.IRON_BLOCK), order.getValue());
                assertEquals("pending", result.status());
                Request saved = journal.get(order.getKey());
                assertEquals(State.OUTPUT_PENDING, saved.state());
                assertEquals(Map.of(BLOCK, order.getValue()), saved.remaining());
                assertEquals(Map.of(NUGGET, order.getValue().multiply(CraftingQuantity.of(81))), saved.escrow());
            }
            watcher.setAllowInsertion(true);
            assertBalances(CraftingQuantity.zero(), CraftingQuantity.zero());
            assertNoAssemblerWork();
            return List.of(journal.get(firstId), journal.get(secondId));
        }

        Request extractedOrder(CraftingQuantity escrow, State state) {
            assertTrue(inventory.tryApplyExactTransaction(Map.of(), Map.of(NUGGET, escrow.toFluxValue())));
            Request request = journal.prepare(UUID.randomUUID(), owner, terminal, BLOCK, CraftingQuantity.of(2),
                    Map.of(NUGGET, escrow.multiply(CraftingQuantity.of(2))), Map.of(BLOCK, CraftingQuantity.of(2)));
            request = request.withState(State.EXTRACTING);
            String locator = new DysonNetworkBatchSources.Cell(inventory, watcher, 0).locator();
            Transfer transfer = new Transfer(UUID.randomUUID(), locator, NUGGET, escrow, true);
            journal.put(request.start(transfer));
            assertTrue(inventory.tryApplyExactTransaction(transfer.id(), Map.of(NUGGET, escrow.toFluxValue()), Map.of()));
            journal.put(journal.get(request.id()).finish(escrow).withState(state));
            return journal.get(request.id());
        }

        Request reviewOrder(CraftingQuantity requested) {
            Request request = new Request(UUID.randomUUID(), owner, terminal, BLOCK, requested,
                    State.NEEDS_REVIEW, Map.of(NUGGET, requested.multiply(CraftingQuantity.of(81)),
                    INGOT, CraftingQuantity.of(9)), Map.of(BLOCK, requested, DIAMOND, CraftingQuantity.of(5)),
                    Map.of(NUGGET, requested.multiply(CraftingQuantity.of(40)), INGOT, CraftingQuantity.of(7)),
                    4, new Transfer(UUID.randomUUID(), "", NUGGET, CraftingQuantity.of(3), true));
            journal.put(request);
            return request;
        }

        BatchOrderPage.Response page(int requestedPage, int tick) {
            var page = BatchOrderPage.decode(session.page(journal, owner, terminal,
                    cpu.network.grid, requestedPage, tick));
            assertNotNull(page);
            assertEquals("ready", page.status());
            return page;
        }

        DysonWorkbenchBatchExecutor.Result action(String payload, int tick) {
            return DysonAETerminalMenu.performBatchOrderAction(level, cpu.network.grid, SOURCE,
                    journal, owner, terminal, session, payload, tick);
        }

        void assertRejectedUnchanged(String status, String payload, DysonBatchRequestSavedData actionJournal,
                                     UUID actionOwner, UUID actionTerminal, IGrid grid, int tick) {
            CompoundTag before = journal.save(new CompoundTag(), null);
            CompoundTag actionBefore = actionJournal.save(new CompoundTag(), null);
            CompoundTag contents = contents();
            int savedBefore = saves.get();
            int invalidationsBefore = cpu.network.cacheInvalidations;

            var result = DysonAETerminalMenu.performBatchOrderAction(level, grid, SOURCE,
                    actionJournal, actionOwner, actionTerminal, session, payload, tick);

            assertEquals(status, result.status());
            assertNull(result.requestId());
            assertEquals(before, journal.save(new CompoundTag(), null));
            assertEquals(actionBefore, actionJournal.save(new CompoundTag(), null));
            assertEquals(contents, contents());
            assertEquals(savedBefore, saves.get());
            assertEquals(invalidationsBefore, cpu.network.cacheInvalidations);
            assertNoAssemblerWork();
        }

        CompoundTag contents() {
            return stack.get(DCPAttachments.DYSON_AE_CELL_CONTENTS).copy();
        }

        void reload() {
            journal = DysonBatchOrderActionsTest.reload(journal);
            stack = DysonBatchOrderActionsTest.reload(stack);
            assertEquals(bulk ? AE2Integration.DYSON_STORAGE_CELL.get() : AE2Integration.DYSON_EXACT_STORAGE_CELL.get(),
                    stack.getItem());
            mountCell();
        }

        void assertBalances(CraftingQuantity nuggets, CraftingQuantity blocks) {
            assertEquals(nuggets, amount(inventory, NUGGET));
            assertEquals(CraftingQuantity.zero(), amount(inventory, INGOT));
            assertEquals(blocks, amount(inventory, BLOCK));
            assertEquals(CraftingQuantity.of(17), amount(inventory, DIAMOND));
        }

        void assertNoAssemblerWork() {
            assertTrue(provider.dispatched.isEmpty());
            assertFalse(cpu.logic.hasJob());
            assertEquals(0, cpu.network.linkAttachments);
        }
    }
}
