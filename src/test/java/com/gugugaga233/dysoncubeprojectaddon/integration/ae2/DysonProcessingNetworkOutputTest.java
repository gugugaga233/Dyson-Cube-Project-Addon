package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingOutputTransactions.State;
import com.gugugaga233.dysoncubeprojectaddon.testsupport.TestRuntimeRegistrationContext;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Uses real registered Dyson storage cells for processing-output routing")
class DysonProcessingNetworkOutputTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final AEItemKey IRON_KEY = AEItemKey.of(Items.IRON_INGOT);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TestRuntimeRegistrationContext.ensureInitializedFor(DysonProcessingNetworkOutputTest.class);
    }

    @Test
    void oversizedOutputUsesCurrentNetworkDysonCellAndReceiptMakesRetriesIdempotent() {
        var grid = new DysonBatchTestSupport.Grid();
        OrdinaryStorage ordinary = new OrdinaryStorage(Long.MAX_VALUE);
        grid.mount(ordinary, 100);
        ItemStack stack = new ItemStack(AE2Integration.DYSON_STORAGE_CELL.get());
        var cell = new DysonStorageCellInventory(stack, null,
                DysonStorageCellInventory.Kind.ITEM, true);
        grid.mount(new DriveWatcher(cell, () -> { }), 0);
        CraftingQuantity requested = CraftingQuantity.from(
                BigNumber.scientific("1", "100000000000"));

        var targets = DysonProcessingNetworkOutput.targets(grid.grid, SOURCE, IRON_KEY, requested);

        assertEquals(1, targets.size());
        var target = targets.getFirst();
        assertNotNull(target.inventory());
        assertEquals("dyson-cell/" + cell.batchIdentity(), target.locator());
        assertEquals(requested, target.amount());
        assertEquals(0, ordinary.insertCalls);

        UUID transfer = UUID.randomUUID();
        assertTrue(DysonProcessingNetworkOutput.applyExact(
                target, transfer, IRON_KEY, requested, SOURCE, false));
        assertTrue(DysonProcessingNetworkOutput.applyExact(
                target, transfer, IRON_KEY, requested, SOURCE, false));
        assertEquals(0, requested.toFluxValue().compareTo(cell.getExactAmount(IRON)));
        assertEquals(State.APPLIED, DysonProcessingNetworkOutput.receipt(target, transfer).state());
        assertTrue(DysonProcessingNetworkOutput.applyExact(
                target, transfer, IRON_KEY, requested, SOURCE, true));
        assertEquals(State.COMPLETED, DysonProcessingNetworkOutput.receipt(target, transfer).state());
        assertEquals(0, requested.toFluxValue().compareTo(cell.getExactAmount(IRON)));
    }

    @Test
    void ordinaryStorageOutputRemainsFiniteAndUsesItsAcceptedAmount() {
        var grid = new DysonBatchTestSupport.Grid();
        OrdinaryStorage ordinary = new OrdinaryStorage(7L);
        grid.mount(ordinary, 0);

        var targets = DysonProcessingNetworkOutput.targets(
                grid.grid, SOURCE, IRON_KEY, CraftingQuantity.of(20));

        assertEquals(1, targets.size());
        var target = targets.getFirst();
        assertEquals("", target.locator());
        assertEquals(CraftingQuantity.of(7), target.amount());
        assertEquals(CraftingQuantity.of(7), DysonProcessingNetworkOutput.applyOrdinary(
                grid.grid, target, IRON_KEY, SOURCE));
        assertEquals(7L, ordinary.inserted);
        assertFalse(DysonProcessingNetworkOutput.applyExact(
                target, UUID.randomUUID(), IRON_KEY, CraftingQuantity.of(7), SOURCE, false));
    }

    @Test
    void mountedInsertionRulesRejectTheExactChannelBeforeItCanCreditAReceipt() {
        var grid = new DysonBatchTestSupport.Grid();
        ItemStack stack = new ItemStack(AE2Integration.DYSON_STORAGE_CELL.get());
        var saves = new AtomicInteger();
        var cell = new DysonStorageCellInventory(stack, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true);
        var watcher = new DriveWatcher(cell, () -> { });
        watcher.setAllowInsertion(false);
        grid.mount(watcher, 0);
        var requested = CraftingQuantity.from(BigNumber.scientific("1", "100000000000"));
        var before = stack.getComponentsPatch();
        assertTrue(DysonProcessingNetworkOutput.targets(grid.grid, SOURCE, IRON_KEY, requested).isEmpty());
        assertEquals(before, stack.getComponentsPatch());
        assertEquals(0, saves.get());
        assertNull(cell.existingBatchIdentity());
        var target = DysonProcessingNetworkOutput.exactTarget(grid.grid, "dyson-cell/" + cell.batchIdentity(), requested);
        assertNotNull(target);
        UUID id = UUID.randomUUID();

        assertFalse(DysonProcessingNetworkOutput.applyExact(target, id, IRON_KEY, requested, SOURCE, false));
        assertNull(cell.processingOutputReceipt(id));
        assertTrue(cell.getExactAmount(IRON).isZero());
    }

    @Test
    void recoveryLookupDoesNotAssignIdentityToAnUnrelatedLegacyCell() {
        var grid = new DysonBatchTestSupport.Grid();
        ItemStack stack = new ItemStack(AE2Integration.DYSON_STORAGE_CELL.get());
        var saves = new AtomicInteger();
        var cell = new DysonStorageCellInventory(stack, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true);
        grid.mount(new DriveWatcher(cell, () -> { }), 0);
        var before = stack.getComponentsPatch();

        assertNull(DysonProcessingNetworkOutput.exactTarget(grid.grid,
                "dyson-cell/" + UUID.randomUUID(), CraftingQuantity.one()));
        assertNull(cell.existingBatchIdentity());
        assertEquals(before, stack.getComponentsPatch());
        assertEquals(0, saves.get());
    }

    @Test
    void duplicateMountedCellIdentityCannotReceiveOrRecoverAnExactOutput() {
        var grid = new DysonBatchTestSupport.Grid();
        ItemStack stack = new ItemStack(AE2Integration.DYSON_EXACT_STORAGE_CELL.get());
        var first = new DysonStorageCellInventory(stack, null, DysonStorageCellInventory.Kind.ITEM, false);
        UUID identity = first.batchIdentity();
        var duplicate = new DysonStorageCellInventory(stack.copy(), null, DysonStorageCellInventory.Kind.ITEM, false);
        assertEquals(identity, duplicate.batchIdentity());
        grid.mount(new DriveWatcher(first, () -> { }), 100);
        grid.mount(new DriveWatcher(duplicate, () -> { }), -100);
        var requested = CraftingQuantity.of(2);

        assertTrue(DysonProcessingNetworkOutput.targets(grid.grid, SOURCE, IRON_KEY, requested).isEmpty());
        assertNull(DysonProcessingNetworkOutput.exactTarget(grid.grid, "dyson-cell/" + identity, requested));
        assertTrue(first.getExactAmount(IRON).isZero());
        assertTrue(duplicate.getExactAmount(IRON).isZero());
    }

    private static final class OrdinaryStorage implements MEStorage {
        private final long limit;
        private long inserted;
        private int insertCalls;

        private OrdinaryStorage(long limit) {
            this.limit = limit;
        }

        @Override
        public long insert(appeng.api.stacks.AEKey key, long amount, Actionable mode, IActionSource source) {
            insertCalls++;
            if (!IRON_KEY.equals(key)) return 0L;
            long accepted = Math.min(amount, Math.max(0L, limit - inserted));
            if (mode == Actionable.MODULATE) inserted += accepted;
            return accepted;
        }

        @Override
        public void getAvailableStacks(KeyCounter out) {
        }

        @Override
        public Component getDescription() {
            return Component.literal("ordinary storage");
        }
    }
}
