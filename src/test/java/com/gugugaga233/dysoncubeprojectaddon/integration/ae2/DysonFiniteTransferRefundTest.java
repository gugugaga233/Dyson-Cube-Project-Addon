package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.storage.IStorageService;
import appeng.api.storage.MEStorage;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonFiniteTransferRefundTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");

    @ParameterizedTest
    @ValueSource(longs = {0L, 4L, 20L})
    void finiteFallbackRefundsTheUnacceptedAmountAndBothCellsReloadConservatively(long accepted) {
        Fixture fixture = new Fixture(accepted);

        boolean changed = fixture.transfer();

        assertEquals(accepted > 0, changed);
        fixture.assertReloaded(20L - accepted, accepted);
    }

    @Test
    void rejectedCommitExceptionRefundsTheSourceBeforePropagating() {
        Fixture fixture = new Fixture(20L);
        fixture.destination.beforeCommit = () -> {
            throw new IllegalStateException("test destination rejected commit");
        };

        assertThrows(IllegalStateException.class, fixture::transfer);

        fixture.assertReloaded(20L, 0L);
    }

    @Test
    void aSummaryAppearingBeforeAcceptanceCannotConsumeTheFiniteSource() {
        Fixture fixture = new Fixture(20L);
        CompoundTag summary = new CompoundTag();
        summary.putBoolean("networkSummary", true);
        summary.putInt("typeCount", 130);
        summary.putString("totalDisplay", "1E100");
        fixture.destination.beforeCommit = () -> fixture.targetStack.set(
                DysonBatchTestSupport.CONTENTS, summary.copy());

        assertFalse(fixture.transfer());

        assertEquals(20L, DysonBatchTestSupport.cell(fixture.sourceStack).getExactAmount(IRON).quoteChunk(100L));
        assertTrue(DysonBatchTestSupport.cell(fixture.targetStack).isNetworkSummary());
        assertEquals(summary, fixture.targetStack.get(DysonBatchTestSupport.CONTENTS));
    }

    @Test
    void exactTransferAlsoRefundsARejectedCommitBeforePropagating() {
        Fixture fixture = new Fixture(20L);
        fixture.destination.beforeCommit = () -> {
            throw new IllegalStateException("test destination rejected exact commit");
        };

        assertThrows(IllegalStateException.class, () -> DysonExactNetworkTransfer.transferExact(
                fixture.source, fixture.destination, IRON, BigNumber.valueOf(20L)));

        fixture.assertReloaded(20L, 0L);
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, 4L, 20L})
    void finiteNetworkOutputRefundsPartialAndRejectedCommitsBeforeBothCellsReload(long accepted) {
        Fixture fixture = new Fixture(accepted, true);

        assertEquals(accepted > 0, fixture.transferOut());

        fixture.assertReloaded(20L - accepted, accepted);
    }

    @Test
    void finiteNetworkOutputExceptionRestoresTheOriginalCellBeforePropagating() {
        Fixture fixture = new Fixture(20L, true);
        fixture.destination.beforeCommit = () -> {
            throw new IllegalStateException("test ordinary network rejected commit");
        };

        assertThrows(IllegalStateException.class, fixture::transferOut);

        fixture.assertReloaded(20L, 0L);
    }

    private static final class Fixture {
        private final ItemStack sourceStack = new ItemStack(Items.STONE);
        private final ItemStack targetStack = new ItemStack(Items.CHEST);
        private final DysonStorageCellInventory source = DysonBatchTestSupport.cell(sourceStack);
        private final ChangingDestination destination;
        private final IGrid grid;

        private Fixture(long accepted) {
            this(accepted, false);
        }

        private Fixture(long accepted, boolean outbound) {
            source.insertExact(IRON, BigNumber.valueOf(20L), false);
            destination = new ChangingDestination(DysonBatchTestSupport.cell(targetStack), accepted);
            MEStorage network = outbound ? DysonBatchTestSupport.proxy(MEStorage.class,
                    (ignored, method, arguments) -> switch (method.getName()) {
                        case "insert" -> destination.insertExact(IRON, BigNumber.valueOf((long) arguments[1]),
                                arguments[2] == Actionable.SIMULATE).quoteChunk((long) arguments[1]);
                        default -> throw new UnsupportedOperationException(method.getName());
                    }) : source;
            IEnergyService energy = DysonBatchTestSupport.proxy(IEnergyService.class,
                    (ignored, method, arguments) -> switch (method.getName()) {
                        case "extractAEPower" -> arguments[0];
                        case "isNetworkPowered" -> true;
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
            IStorageService storage = DysonBatchTestSupport.proxy(IStorageService.class,
                    (ignored, method, arguments) -> switch (method.getName()) {
                        case "getInventory" -> network;
                        case "getCachedInventory" -> source.getAvailableStacks();
                        case "invalidateCache" -> null;
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
            grid = DysonBatchTestSupport.proxy(IGrid.class,
                    (ignored, method, arguments) -> switch (method.getName()) {
                        case "getNodes" -> List.of();
                        case "getActiveMachines" -> java.util.Set.of();
                        case "getEnergyService" -> energy;
                        case "getStorageService" -> storage;
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }

        private boolean transfer() {
            return DysonExactNetworkTransfer.fillCellFromNetwork(new DysonExactNetworkTransfer.TickContext(grid),
                    destination, grid.getEnergyService(), DysonBatchTestSupport.SOURCE);
        }

        private boolean transferOut() {
            return DysonExactNetworkTransfer.emptyCellToNetwork(new DysonExactNetworkTransfer.TickContext(grid),
                    source, grid.getEnergyService(), DysonBatchTestSupport.SOURCE);
        }

        private void assertReloaded(long sourceAmount, long targetAmount) {
            assertEquals(sourceAmount,
                    DysonBatchTestSupport.cell(sourceStack).getExactAmount(IRON).quoteChunk(100L));
            assertEquals(targetAmount,
                    DysonBatchTestSupport.cell(targetStack).getExactAmount(IRON).quoteChunk(100L));
        }
    }

    private static final class ChangingDestination implements DysonCellStorage {
        private final DysonStorageCellInventory delegate;
        private final long acceptance;
        private Runnable beforeCommit = () -> {};

        private ChangingDestination(DysonStorageCellInventory delegate, long acceptance) {
            this.delegate = delegate;
            this.acceptance = acceptance;
        }

        @Override
        public void rebindStack(ItemStack stack, boolean contentsChanged) {
            delegate.rebindStack(stack, contentsChanged);
        }

        @Override
        public DysonStorageCellInventory.Kind kind() {
            return delegate.kind();
        }

        @Override
        public List<DysonStorageCellInventory.ExactEntry> exactEntries() {
            return delegate.exactEntries();
        }

        @Override
        public BigNumber insertExact(ResourceLocation id, BigNumber amount, boolean simulate) {
            if (simulate) return delegate.insertExact(id, amount, true);
            beforeCommit.run();
            return delegate.insertExact(id, amount.quote(BigNumber.valueOf(acceptance)), false);
        }

        @Override
        public BigNumber extractExact(ResourceLocation id, BigNumber maximum, boolean simulate) {
            return delegate.extractExact(id, maximum, simulate);
        }

        @Override
        public void beginBatch() {
            delegate.beginBatch();
        }

        @Override
        public void endBatch() {
            delegate.endBatch();
        }

        @Override
        public boolean isBulk() {
            return delegate.isBulk();
        }
    }
}
