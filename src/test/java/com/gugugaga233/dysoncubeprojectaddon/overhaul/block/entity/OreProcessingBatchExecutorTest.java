package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputInventory;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingBatchExecutorTest {
    private static final ResourceLocation IRON = BuiltInRegistries.ITEM.getKey(Items.IRON_ORE);
    private static final ResourceLocation DIAMOND = BuiltInRegistries.ITEM.getKey(Items.DIAMOND);

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void energyExceptionRestoresAllInputsBeforePersistingTheFailedBatch(boolean calculationFails) {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        BigNumber original = BigNumber.scientific("1.23456789", "10000");
        inventory.addItem(new ItemStack(Items.IRON_ORE), original);
        inventory.addItem(new ItemStack(Items.DIAMOND), BigNumber.valueOf(3));
        RuntimeException failure = new IllegalStateException("energy callback failed");
        AtomicBoolean charged = new AtomicBoolean();

        assertSame(failure, assertThrows(IllegalStateException.class, () ->
                OreProcessingBatchExecutor.execute(inventory,
                        List.of(new OreProcessingHubBlockEntity.PlanEntry(IRON, original.deepCopy(),
                                        new ItemStack(Items.IRON_INGOT)),
                                new OreProcessingHubBlockEntity.PlanEntry(DIAMOND, BigNumber.valueOf(2),
                                        new ItemStack(Items.DIAMOND))),
                        ignored -> {
                            if (calculationFails) throw failure;
                            return BigNumber.valueOf(64);
                        },
                        ignored -> {
                            charged.set(true);
                            throw failure;
                        })));

        assertEquals(!calculationFails, charged.get());
        assertEquals(0, original.compareTo(inventory.getItemAmount(IRON)));
        assertEquals(0, BigNumber.valueOf(3).compareTo(inventory.getItemAmount(DIAMOND)));
        AbsoluteMiningInventory reloaded = new AbsoluteMiningInventory();
        reloaded.load(inventory.save());
        assertEquals(0, original.compareTo(reloaded.getItemAmount(IRON)));
        assertEquals(0, BigNumber.valueOf(3).compareTo(reloaded.getItemAmount(DIAMOND)));
    }

    @Test
    void partialExtractionRollsBackEarlierEntries() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        inventory.addItem(new ItemStack(Items.IRON_ORE), BigNumber.valueOf(8));
        inventory.addItem(new ItemStack(Items.DIAMOND), BigNumber.valueOf(1));
        AtomicBoolean charged = new AtomicBoolean();

        OreProcessingBatchExecutor.Result result = OreProcessingBatchExecutor.execute(
                inventory,
                List.of(new OreProcessingHubBlockEntity.PlanEntry(IRON, BigNumber.valueOf(8),
                                new ItemStack(Items.IRON_INGOT)),
                        new OreProcessingHubBlockEntity.PlanEntry(DIAMOND, BigNumber.valueOf(2),
                                new ItemStack(Items.DIAMOND))),
                ignored -> BigNumber.valueOf(10),
                ignored -> {
                    charged.set(true);
                    return true;
                });

        assertFalse(result.committed());
        assertTrue(result.rolledBack());
        assertTrue(result.inputUnavailable());
        assertFalse(charged.get());
        assertEquals(0, BigNumber.valueOf(8).compareTo(inventory.getItemAmount(IRON)));
        assertEquals(0, BigNumber.valueOf(1).compareTo(inventory.getItemAmount(DIAMOND)));
    }

    @Test
    void absorbedDebitCommitsWhenStockAndEnergyAreSufficient() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        BigNumber original = BigNumber.scientific("1", "100000000000");
        inventory.addItem(new ItemStack(Items.IRON_ORE), original);
        AtomicBoolean charged = new AtomicBoolean();

        OreProcessingBatchExecutor.Result result = OreProcessingBatchExecutor.execute(
                inventory,
                List.of(new OreProcessingHubBlockEntity.PlanEntry(IRON, BigNumber.valueOf(1),
                        new ItemStack(Items.IRON_INGOT))),
                ignored -> BigNumber.valueOf(64),
                amount -> {
                    assertEquals(0, BigNumber.valueOf(64).compareTo(amount));
                    charged.set(true);
                    return true;
                });

        assertTrue(result.committed());
        assertFalse(result.rolledBack());
        assertFalse(result.inputUnavailable());
        assertTrue(charged.get());
        assertEquals(1, result.entries().size());
        assertEquals(0, BigNumber.valueOf(1).compareTo(result.entries().getFirst().inputAmount()));
        assertEquals(0, original.compareTo(inventory.getItemAmount(IRON)));
    }

    @Test
    void energyFailureRollsBackTheWholeBatch() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        BigNumber original = BigNumber.scientific("1.23456789", "10000");
        inventory.addItem(new ItemStack(Items.IRON_ORE), original);

        OreProcessingBatchExecutor.Result result = OreProcessingBatchExecutor.execute(
                inventory,
                List.of(new OreProcessingHubBlockEntity.PlanEntry(IRON, original.deepCopy(),
                        new ItemStack(Items.IRON_INGOT))),
                ignored -> BigNumber.valueOf(64),
                ignored -> false);

        assertFalse(result.committed());
        assertTrue(result.rolledBack());
        assertFalse(result.inputUnavailable());
        assertEquals(0, original.compareTo(inventory.getItemAmount(IRON)));
        assertEquals(0, BigNumber.valueOf(64).compareTo(result.energyCost()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void extractionFailureRestoresEarlierAndCurrentInputsBeforeEndingTheBatch(boolean debitBeforeFailure) {
        FaultingInventory inventory = populatedInventory();
        RuntimeException failure = new IllegalStateException("extraction failed");
        inventory.extractionFailure = failure;
        inventory.debitBeforeFailure = debitBeforeFailure;

        assertSame(failure, assertThrows(IllegalStateException.class, () ->
                OreProcessingBatchExecutor.execute(inventory, finiteEntries(),
                        ignored -> BigNumber.valueOf(64), ignored -> true)));

        assertTrue(inventory.batchEnded);
        assertEquals(0, BigNumber.valueOf(8).compareTo(inventory.getItemAmount(IRON)));
        assertEquals(0, BigNumber.valueOf(3).compareTo(inventory.getItemAmount(DIAMOND)));
        AbsoluteMiningInventory reloaded = new AbsoluteMiningInventory();
        reloaded.load(inventory.delegate.save());
        assertEquals(0, BigNumber.valueOf(8).compareTo(reloaded.getItemAmount(IRON)));
        assertEquals(0, BigNumber.valueOf(3).compareTo(reloaded.getItemAmount(DIAMOND)));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void failedRollbackPreservesTheOriginalFailureAndStillEndsTheBatch(boolean sameFailure) {
        FaultingInventory inventory = populatedInventory();
        RuntimeException failure = new IllegalArgumentException("energy failed");
        inventory.restoreFailure = sameFailure ? failure : new IllegalStateException("restore failed");

        assertSame(failure, assertThrows(IllegalArgumentException.class, () ->
                OreProcessingBatchExecutor.execute(inventory, finiteEntries(),
                        ignored -> BigNumber.valueOf(64), ignored -> { throw failure; })));

        assertTrue(inventory.batchEnded);
        assertEquals(sameFailure ? 0 : 1, failure.getSuppressed().length);
        if (!sameFailure) assertSame(inventory.restoreFailure, failure.getSuppressed()[0]);
    }

    @Test
    void energyErrorRestoresTheInputsWithoutMaskingTheFatalFailure() {
        FaultingInventory inventory = populatedInventory();
        AssertionError failure = new AssertionError("energy calculation failed");

        assertSame(failure, assertThrows(AssertionError.class, () ->
                OreProcessingBatchExecutor.execute(inventory, finiteEntries(),
                        ignored -> { throw failure; }, ignored -> true)));

        assertTrue(inventory.batchEnded);
        assertEquals(0, BigNumber.valueOf(8).compareTo(inventory.getItemAmount(IRON)));
        assertEquals(0, BigNumber.valueOf(3).compareTo(inventory.getItemAmount(DIAMOND)));
    }

    private static FaultingInventory populatedInventory() {
        AbsoluteMiningInventory delegate = new AbsoluteMiningInventory();
        delegate.addItem(new ItemStack(Items.IRON_ORE), BigNumber.valueOf(8));
        delegate.addItem(new ItemStack(Items.DIAMOND), BigNumber.valueOf(3));
        return new FaultingInventory(delegate);
    }

    private static List<OreProcessingHubBlockEntity.PlanEntry> finiteEntries() {
        return List.of(new OreProcessingHubBlockEntity.PlanEntry(IRON, BigNumber.valueOf(8),
                        new ItemStack(Items.IRON_INGOT)),
                new OreProcessingHubBlockEntity.PlanEntry(DIAMOND, BigNumber.valueOf(2),
                        new ItemStack(Items.DIAMOND)));
    }

    private static final class FaultingInventory implements OreProcessingInputInventory {
        private final AbsoluteMiningInventory delegate;
        private RuntimeException extractionFailure;
        private RuntimeException restoreFailure;
        private boolean debitBeforeFailure;
        private boolean batchEnded;

        private FaultingInventory(AbsoluteMiningInventory delegate) {
            this.delegate = delegate;
        }

        @Override
        public List<AbsoluteMiningInventory.ExactEntry> itemEntries() {
            return delegate.itemEntries();
        }

        @Override
        public BigNumber getItemAmount(ResourceLocation id) {
            return delegate.getItemAmount(id);
        }

        @Override
        public BigNumber extractItemExact(ResourceLocation id, BigNumber maximum, boolean simulate) {
            if (DIAMOND.equals(id) && extractionFailure != null) {
                if (debitBeforeFailure) delegate.extractItemExact(id, maximum, simulate);
                throw extractionFailure;
            }
            return delegate.extractItemExact(id, maximum, simulate);
        }

        @Override
        public boolean restoreItems(Map<ResourceLocation, BigNumber> amounts) {
            if (restoreFailure != null) throw restoreFailure;
            return delegate.restoreItems(amounts);
        }

        @Override
        public void endBatch() {
            batchEnded = true;
        }
    }
}
