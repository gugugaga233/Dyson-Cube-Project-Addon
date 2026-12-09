package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.amount;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.stacks.AEItemKey;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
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
import java.util.function.Predicate;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Isolated("Exercises registered Dyson cell codecs and real encoded workbench patterns")
class DysonWorkbenchBatchPersistenceIntegrationTest {
    private static final ResourceLocation NUGGET = ResourceLocation.parse("minecraft:iron_nugget");
    private static final ResourceLocation INGOT = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation BLOCK = ResourceLocation.parse("minecraft:iron_block");
    private static final ResourceLocation DIAMOND = ResourceLocation.parse("minecraft:diamond");

    @ParameterizedTest
    @CsvSource({"false, false, false", "false, false, true", "false, true, false", "false, true, true",
            "true, false, false", "true, false, true", "true, true, false", "true, true, true"})
    void debitOrCreditNotificationFailureResumesOnceAfterCellAndRequestBinaryReload(
            boolean bulk, boolean debitFailure, boolean receiptApplied) throws Exception {
        for (String requestedText : List.of("2", "2E30", "2E(1E11)")) {
            Order order = new Order();
            CraftingQuantity requested = BatchQuantityInput.parse(requestedText);
            CraftingQuantity debit = requested.multiply(CraftingQuantity.of(81));
            MountedCell original = order.cell(bulk, debit);
            original.failWhen = transfer -> transfer.debit() == debitFailure;
            original.failAfterReceipt = receiptApplied;
            order.mount(original, 10, true);

            var interrupted = order.submit(requestedText);

            assertEquals("pending", interrupted.status());
            assertEquals(1, original.failures);
            var request = order.journal.get(order.requestId);
            assertEquals(debitFailure ? State.EXTRACTING : State.OUTPUT_PENDING, request.state());
            assertNotNull(request.inFlight());
            assertEquals(debitFailure, request.inFlight().debit());
            assertEquals(debitFailure ? debit : requested, request.inFlight().amount());
            UUID transferId = request.inFlight().id();
            assertEquals(receiptApplied, original.inventory.hasAppliedTransaction(transferId));
            assertEquals(debitFailure && !receiptApplied ? debit : CraftingQuantity.zero(),
                    amount(original.inventory, NUGGET));
            assertEquals(!debitFailure && receiptApplied ? requested : CraftingQuantity.zero(),
                    amount(original.inventory, BLOCK));
            assertEquals(request, original.savedJournal.get(order.requestId));

            order.journal = reload(original.savedJournal);
            MountedCell reloaded = order.reloaded(original.savedStack, bulk);
            assertEquals(original.inventory.batchIdentity(), reloaded.inventory.batchIdentity());
            assertEquals(receiptApplied, reloaded.inventory.hasAppliedTransaction(transferId));
            order.cpu.network.mounts.clear();
            order.mount(reloaded, -10, true);

            assertEquals("committed", order.resume(requested).status());
            assertEquals("committed", order.resume(requested).status());
            assertEquals(State.COMMITTED, order.journal.get(order.requestId).state());
            assertNull(order.journal.get(order.requestId).inFlight());
            assertTrue(order.journal.get(order.requestId).remaining().isEmpty());
            assertEquals(2, order.journal.get(order.requestId).operation());
            assertBalances(reloaded.inventory, CraftingQuantity.zero(), requested);
            assertBalances(order.reloaded(reloaded.stack, bulk).inventory,
                    CraftingQuantity.zero(), requested);
            order.assertNoCpuJob();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void interruptedPartialExtractionRefundsSavedEscrowWithoutProducingAnOutput(boolean bulk)
            throws Exception {
        Order order = new Order();
        MountedCell first = order.cell(bulk, CraftingQuantity.of(81));
        MountedCell second = order.cell(bulk, CraftingQuantity.of(81));
        first.failWhen = Transfer::debit;
        order.mount(first, -10, true);
        order.mount(second, 0, true);

        assertEquals("pending", order.submit("2").status());
        assertEquals(1, first.failures);
        assertEquals(CraftingQuantity.zero(), amount(first.inventory, NUGGET));
        assertEquals(CraftingQuantity.of(81), amount(second.inventory, NUGGET));
        assertNotNull(order.journal.get(order.requestId).inFlight());

        order.journal = reload(first.savedJournal);
        MountedCell restoredFirst = order.reloaded(first.savedStack, bulk);
        MountedCell restoredSecond = order.reloaded(second.stack, bulk);
        order.cpu.network.mounts.clear();
        order.mount(restoredFirst, -10, true);
        order.mount(restoredSecond, 0, true);

        assertEquals("refunded", order.resume(CraftingQuantity.of(2)).status());
        assertEquals("refunded", order.resume(CraftingQuantity.of(2)).status());
        assertEquals(State.ROLLED_BACK, order.journal.get(order.requestId).state());
        assertTrue(order.journal.get(order.requestId).escrow().isEmpty());
        assertNull(order.journal.get(order.requestId).inFlight());
        assertEquals(CraftingQuantity.of(162), amount(restoredFirst.inventory, NUGGET)
                .add(amount(restoredSecond.inventory, NUGGET)));
        for (MountedCell restored : List.of(restoredFirst, restoredSecond)) {
            var inventory = order.reloaded(restored.stack, bulk).inventory;
            assertEquals(CraftingQuantity.zero(), amount(inventory, BLOCK));
            assertEquals(CraftingQuantity.zero(), amount(inventory, INGOT));
            assertEquals(CraftingQuantity.of(17), amount(inventory, DIAMOND));
        }
        order.assertNoCpuJob();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void blockedOutputStaysPendingAcrossReloadAndUsesANewCurrentNetworkCell(boolean bulk)
            throws Exception {
        Order order = new Order();
        MountedCell original = order.cell(bulk, CraftingQuantity.of(162));
        order.mount(original, 10, false);

        assertEquals("pending", order.submit("2").status());
        assertEquals(State.OUTPUT_PENDING, order.journal.get(order.requestId).state());
        assertEquals(Map.of(BLOCK, CraftingQuantity.of(2)),
                order.journal.get(order.requestId).remaining());
        assertNull(order.journal.get(order.requestId).inFlight());
        assertBalances(original.inventory, CraftingQuantity.zero(), CraftingQuantity.zero());

        order.journal = reload(order.journal);
        MountedCell source = order.reloaded(original.stack, bulk);
        MountedCell destination = order.cell(bulk, CraftingQuantity.zero());
        MountedCell disconnected = order.cell(bulk, CraftingQuantity.of(81));
        var otherNetwork = new DysonBatchTestSupport.Grid();
        otherNetwork.mount(new DriveWatcher(disconnected.inventory, () -> {}), 100);
        order.cpu.network.mounts.clear();
        order.mount(source, 10, false);
        order.mount(destination, -10, true);

        assertEquals("committed", order.resume(CraftingQuantity.of(2)).status());
        assertEquals("committed", order.resume(CraftingQuantity.of(2)).status());
        assertBalances(source.inventory, CraftingQuantity.zero(), CraftingQuantity.zero());
        assertBalances(destination.inventory, CraftingQuantity.zero(), CraftingQuantity.of(2));
        assertBalances(disconnected.inventory, CraftingQuantity.of(81), CraftingQuantity.zero());
        assertBalances(order.reloaded(destination.stack, bulk).inventory,
                CraftingQuantity.zero(), CraftingQuantity.of(2));
        assertEquals(State.COMMITTED, reload(order.journal).get(order.requestId).state());
        order.assertNoCpuJob();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void partialOutputSurvivesOfflineCancellationAndRepeatedProductionRecovery(boolean bulk)
            throws Exception {
        Order order = new Order();
        MountedCell original = order.cell(bulk, CraftingQuantity.of(162));
        var firstDestination = new DysonBatchTestSupport.Ordinary(AEItemKey.of(Items.IRON_BLOCK), 1, 0);
        order.mount(original, 10, false);
        order.mount(firstDestination, 0);

        assertEquals("pending", order.submit("2").status());
        assertEquals(1, firstDestination.inserted);
        assertEquals(State.OUTPUT_PENDING, order.journal.get(order.requestId).state());
        assertEquals(Map.of(BLOCK, CraftingQuantity.one()), order.journal.get(order.requestId).remaining());
        assertNull(order.journal.get(order.requestId).inFlight());
        assertBalances(original.inventory, CraftingQuantity.zero(), CraftingQuantity.zero());

        order.cpu.network.powered = false;
        order.cpu.network.mounts.clear();
        order.journal = reload(order.journal);
        MountedCell restored = order.reloaded(original.stack, bulk);
        var pending = order.journal.get(order.requestId);

        assertEquals("pending", order.cancel().status());
        assertEquals("pending", order.cancel().status());
        assertEquals("power", order.resume().status());
        assertEquals(pending, order.journal.get(order.requestId));
        assertEquals(1, firstDestination.inserted);
        assertBalances(restored.inventory, CraftingQuantity.zero(), CraftingQuantity.zero());

        order.cpu.network.powered = true;
        order.mount(restored, 10, false);
        order.mount(firstDestination, 0);
        assertEquals("pending", order.resume().status());
        assertEquals("pending", order.cancel().status());
        assertEquals(pending, order.journal.get(order.requestId));

        var secondDestination = new DysonBatchTestSupport.Ordinary(AEItemKey.of(Items.IRON_BLOCK), 1, 0);
        order.mount(secondDestination, -10);
        assertEquals("committed", order.resume().status());
        order.journal = reload(order.journal);
        assertEquals("committed", order.cancel().status());
        assertEquals("committed", order.resume().status());
        assertEquals("committed", order.resume().status());
        assertEquals(1, firstDestination.inserted);
        assertEquals(1, secondDestination.inserted);
        assertEquals(State.COMMITTED, order.journal.get(order.requestId).state());
        assertTrue(order.journal.get(order.requestId).remaining().isEmpty());
        assertNull(order.journal.get(order.requestId).inFlight());
        assertBalances(order.reloaded(restored.stack, bulk).inventory,
                CraftingQuantity.zero(), CraftingQuantity.zero());
        order.assertNoCpuJob();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void partialRefundSurvivesOfflineCancellationAndRepeatedProductionRecovery(boolean bulk)
            throws Exception {
        Order order = new Order();
        MountedCell first = order.cell(bulk, CraftingQuantity.of(81));
        MountedCell second = order.cell(bulk, CraftingQuantity.of(81));
        first.failWhen = Transfer::debit;
        order.mount(first, -10, false);
        order.mount(second, 0, false);

        assertEquals("pending", order.submit("2").status());
        assertEquals(1, first.failures);
        assertEquals(State.EXTRACTING, order.journal.get(order.requestId).state());
        assertNotNull(order.journal.get(order.requestId).inFlight());
        assertEquals(CraftingQuantity.zero(), amount(first.inventory, NUGGET));
        assertEquals(CraftingQuantity.of(81), amount(second.inventory, NUGGET));

        order.journal = reload(first.savedJournal);
        MountedCell restoredFirst = order.reloaded(first.savedStack, bulk);
        MountedCell restoredSecond = order.reloaded(second.stack, bulk);
        var firstRefund = new DysonBatchTestSupport.Ordinary(AEItemKey.of(Items.IRON_NUGGET), 27, 0);
        order.cpu.network.mounts.clear();
        order.mount(restoredFirst, -10, false);
        order.mount(restoredSecond, 0, false);
        order.mount(firstRefund, -20);

        assertEquals("refund_pending", order.cancel().status());
        assertEquals(27, firstRefund.inserted);
        assertEquals(State.REFUND_PENDING, order.journal.get(order.requestId).state());
        assertEquals(Map.of(NUGGET, CraftingQuantity.of(54)), order.journal.get(order.requestId).escrow());
        assertNull(order.journal.get(order.requestId).inFlight());

        order.cpu.network.powered = false;
        order.cpu.network.mounts.clear();
        order.journal = reload(order.journal);
        restoredFirst = order.reloaded(restoredFirst.stack, bulk);
        restoredSecond = order.reloaded(restoredSecond.stack, bulk);
        var pending = order.journal.get(order.requestId);
        assertEquals("refund_pending", order.cancel().status());
        assertEquals("refund_pending", order.cancel().status());
        assertEquals("power", order.resume().status());
        assertEquals(pending, order.journal.get(order.requestId));
        assertEquals(27, firstRefund.inserted);

        order.cpu.network.powered = true;
        order.mount(restoredFirst, -10, false);
        order.mount(restoredSecond, 0, false);
        order.mount(firstRefund, -20);
        assertEquals("refund_pending", order.resume().status());
        assertEquals(pending, order.journal.get(order.requestId));
        var secondRefund = new DysonBatchTestSupport.Ordinary(AEItemKey.of(Items.IRON_NUGGET), 54, 0);
        order.mount(secondRefund, -30);
        assertEquals("refunded", order.resume().status());
        order.journal = reload(order.journal);
        assertEquals("refunded", order.cancel().status());
        assertEquals("refunded", order.resume().status());
        assertEquals("refunded", order.resume().status());
        assertEquals(27, firstRefund.inserted);
        assertEquals(54, secondRefund.inserted);
        assertEquals(State.ROLLED_BACK, order.journal.get(order.requestId).state());
        assertTrue(order.journal.get(order.requestId).escrow().isEmpty());
        assertNull(order.journal.get(order.requestId).inFlight());
        assertEquals(CraftingQuantity.of(162), amount(restoredFirst.inventory, NUGGET)
                .add(amount(restoredSecond.inventory, NUGGET))
                .add(CraftingQuantity.of(firstRefund.inserted + secondRefund.inserted)));
        assertBalances(order.reloaded(restoredFirst.stack, bulk).inventory,
                CraftingQuantity.zero(), CraftingQuantity.zero());
        assertBalances(order.reloaded(restoredSecond.stack, bulk).inventory,
                CraftingQuantity.of(81), CraftingQuantity.zero());
        order.assertNoCpuJob();
    }

    private static void assertBalances(DysonStorageCellInventory inventory,
                                       CraftingQuantity nuggets, CraftingQuantity blocks) {
        assertEquals(nuggets, amount(inventory, NUGGET));
        assertEquals(blocks, amount(inventory, BLOCK));
        assertEquals(CraftingQuantity.zero(), amount(inventory, INGOT));
        assertEquals(CraftingQuantity.of(17), amount(inventory, DIAMOND));
    }

    private static ItemStack reload(ItemStack stack) {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        return ItemStack.parse(provider, binary((CompoundTag) stack.save(provider))).orElseThrow();
    }

    private static DysonBatchRequestSavedData reload(DysonBatchRequestSavedData journal) {
        return DysonBatchRequestSavedData.load(binary(journal.save(new CompoundTag(), null)), null);
    }

    private static CompoundTag binary(CompoundTag tag) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            NbtIo.write(tag, new DataOutputStream(bytes));
            return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        } catch (IOException exception) {
            throw new AssertionError("Unable to reload the cell or independent batch request", exception);
        }
    }

    private static final class Order {
        final DysonWorkbenchPatternTestSupport.RecipeLevel level;
        final DysonCpuSessionTestSupport.Fixture cpu;
        final DysonCpuSessionTestSupport.Provider provider;
        final UUID owner = UUID.randomUUID();
        final UUID terminal = UUID.randomUUID();
        final UUID requestId = UUID.randomUUID();
        DysonBatchRequestSavedData journal = new DysonBatchRequestSavedData();

        Order() throws ReflectiveOperationException {
            level = DysonWorkbenchPatternTestSupport.level();
            cpu = DysonCpuSessionTestSupport.fixture();
            var ingots = DysonWorkbenchPatternTestSupport.shaped("persistent_ingots",
                    new ItemStack(Items.IRON_INGOT), Map.of('N', Ingredient.of(Items.IRON_NUGGET)),
                    "NNN", "NNN", "NNN");
            var blocks = DysonWorkbenchPatternTestSupport.shaped("persistent_blocks",
                    new ItemStack(Items.IRON_BLOCK), Map.of('I', Ingredient.of(Items.IRON_INGOT)),
                    "III", "III", "III");
            ItemStack[] nuggetInputs = new ItemStack[9];
            ItemStack[] ingotInputs = new ItemStack[9];
            for (int index = 0; index < 9; index++) {
                nuggetInputs[index] = new ItemStack(Items.IRON_NUGGET);
                ingotInputs[index] = new ItemStack(Items.IRON_INGOT);
            }
            provider = new DysonCpuSessionTestSupport.Provider(
                    DysonWorkbenchPatternTestSupport.encode(level, ingots, false, nuggetInputs),
                    DysonWorkbenchPatternTestSupport.encode(level, blocks, false, ingotInputs));
            cpu.network.service.addGlobalCraftingProvider(provider);
        }

        MountedCell cell(boolean bulk, CraftingQuantity nuggets) {
            MountedCell cell = new MountedCell(new ItemStack(bulk
                    ? AE2Integration.DYSON_STORAGE_CELL.get() : AE2Integration.DYSON_EXACT_STORAGE_CELL.get()),
                    bulk, this);
            assertTrue(cell.inventory.tryApplyExactTransaction(Map.of(), Map.of(
                    NUGGET, nuggets.toFluxValue(), DIAMOND, CraftingQuantity.of(17).toFluxValue())));
            return cell;
        }

        MountedCell reloaded(ItemStack stack, boolean bulk) {
            return new MountedCell(reload(stack), bulk, this);
        }

        void mount(MountedCell cell, int priority, boolean insertion) {
            DriveWatcher watcher = new DriveWatcher(cell.inventory, () -> {});
            watcher.setAllowInsertion(insertion);
            cpu.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(watcher, priority));
        }

        void mount(DysonBatchTestSupport.Ordinary storage, int priority) {
            cpu.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(storage, priority));
        }

        DysonWorkbenchBatchExecutor.Result submit(String amount) {
            var output = AEItemKey.of(Items.IRON_BLOCK);
            var preview = DysonWorkbenchBatchExecutor.preview(level, cpu.network.grid, SOURCE,
                    output, BatchQuantityInput.parse(amount));
            assertEquals("ready", preview.status());
            String previewId = UUID.randomUUID().toString();
            BatchPreviewSession session = new BatchPreviewSession();
            session.remember(previewId, BLOCK.toString(), amount, cpu.network.grid, 100, preview);
            return DysonAETerminalMenu.submitPreviewedBatch(level, cpu.network.grid, SOURCE,
                    journal, owner, terminal, requestId + "|" + BLOCK + "|" + amount + "|" + previewId,
                    session, 101);
        }

        DysonWorkbenchBatchExecutor.Result resume(CraftingQuantity requested) {
            return DysonWorkbenchBatchExecutor.execute(level, cpu.network.grid, SOURCE,
                    journal, owner, terminal, requestId, AEItemKey.of(Items.IRON_BLOCK), requested);
        }

        DysonWorkbenchBatchExecutor.Result resume() {
            return DysonWorkbenchBatchExecutor.resume(level, cpu.network.grid, SOURCE,
                    journal, owner, terminal, requestId);
        }

        DysonWorkbenchBatchExecutor.Result cancel() {
            return DysonWorkbenchBatchExecutor.cancel(level, cpu.network.grid, SOURCE,
                    journal, owner, terminal, requestId);
        }

        void assertNoCpuJob() {
            assertTrue(provider.dispatched.isEmpty());
            assertFalse(cpu.logic.hasJob());
            assertEquals(0, cpu.network.linkAttachments);
        }
    }

    private static final class MountedCell {
        final ItemStack stack;
        final DysonStorageCellInventory inventory;
        final Order order;
        Predicate<Transfer> failWhen = ignored -> false;
        boolean failAfterReceipt = true;
        int failures;
        ItemStack savedStack;
        DysonBatchRequestSavedData savedJournal;

        MountedCell(ItemStack stack, boolean bulk, Order order) {
            this.stack = stack;
            this.order = order;
            inventory = new DysonStorageCellInventory(stack, this::save,
                    DysonStorageCellInventory.Kind.ITEM, bulk);
        }

        void save() {
            var request = order.journal.get(order.requestId);
            if (failures > 0 || request == null || request.inFlight() == null
                    || !failWhen.test(request.inFlight())
                    || DysonStorageCellInventory.loadTransactions(stack.getOrDefault(
                    DCPAttachments.DYSON_AE_CELL_CONTENTS, new CompoundTag()))
                    .contains(request.inFlight().id()) != failAfterReceipt) return;
            failures++;
            savedStack = reload(stack);
            savedJournal = reload(order.journal);
            throw new IllegalStateException("Injected host save notification failure at the cell receipt boundary");
        }
    }
}
