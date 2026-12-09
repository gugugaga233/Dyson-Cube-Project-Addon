package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.AE2Integration;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonOreProcessingCellInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonStorageCellInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputInventory;
import com.gugugaga233.dysoncubeprojectaddon.testsupport.TestRuntimeRegistrationContext;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Uses registered Dyson cell items and their persistent component codecs")
class OreProcessingCellBatchIntegrationTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ore");
    private static final ResourceLocation DIAMOND = ResourceLocation.parse("minecraft:diamond");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ore");

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TestRuntimeRegistrationContext.ensureInitializedFor(OreProcessingCellBatchIntegrationTest.class);
    }

    @ParameterizedTest
    @CsvSource({"false, false", "false, true", "true, false", "true, true"})
    void energyExceptionRestoresTheRealCellBeforeItsOnlyHostSave(boolean bulk, boolean calculationFails) {
        for (String exponent : List.of("3", "100", "100000000000")) {
            BigNumber original = BigNumber.scientific("1.23456789", exponent);
            ItemStack stack = cell(bulk, original);
            AtomicInteger saves = new AtomicInteger();
            AtomicReference<ItemStack> persisted = new AtomicReference<>();
            OreProcessingInputInventory inventory = DysonOreProcessingCellInput.create(stack, () -> {
                saves.incrementAndGet();
                persisted.set(roundTrip(stack));
            });
            assertNotNull(inventory);
            RuntimeException failure = new IllegalStateException("energy callback failed");

            assertSame(failure, assertThrows(IllegalStateException.class, () ->
                    OreProcessingBatchExecutor.execute(inventory, entries(original),
                            ignored -> {
                                assertEquals(0, saves.get());
                                if (calculationFails) throw failure;
                                return BigNumber.valueOf(64);
                            },
                            ignored -> {
                                assertEquals(0, saves.get());
                                throw failure;
                            })));

            assertEquals(1, saves.get());
            assertNotNull(persisted.get());
            assertBalances(inventory, original, 3);
            assertBalances(DysonOreProcessingCellInput.create(roundTrip(stack), null), original, 3);
            assertBalances(DysonOreProcessingCellInput.create(persisted.get(), null), original, 3);
            assertEquals(0, failure.getSuppressed().length);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void refundHostSaveFailureDoesNotHideTheEnergyFailure(boolean bulk) {
        BigNumber original = BigNumber.scientific("3.5", "100");
        ItemStack stack = cell(bulk, original);
        AtomicInteger saves = new AtomicInteger();
        RuntimeException energyFailure = new IllegalArgumentException("energy callback failed");
        RuntimeException saveFailure = new IllegalStateException("host save failed");
        OreProcessingInputInventory inventory = DysonOreProcessingCellInput.create(stack, () -> {
            saves.incrementAndGet();
            throw saveFailure;
        });
        assertNotNull(inventory);

        assertSame(energyFailure, assertThrows(IllegalArgumentException.class, () ->
                OreProcessingBatchExecutor.execute(inventory, entries(original),
                        ignored -> BigNumber.valueOf(64), ignored -> { throw energyFailure; })));

        assertEquals(1, saves.get());
        assertEquals(1, energyFailure.getSuppressed().length);
        assertSame(saveFailure, energyFailure.getSuppressed()[0]);
        assertBalances(DysonOreProcessingCellInput.create(roundTrip(stack), null), original, 3);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void rejectedEnergyAndSuccessfulBatchPersistDifferentBalancesWithoutLosingOtherItems(boolean bulk) {
        for (boolean charged : List.of(false, true)) {
            BigNumber original = BigNumber.scientific("3.5", "100");
            ItemStack stack = cell(bulk, original);
            AtomicInteger saves = new AtomicInteger();
            OreProcessingInputInventory inventory = DysonOreProcessingCellInput.create(stack,
                    saves::incrementAndGet);
            assertNotNull(inventory);

            OreProcessingBatchExecutor.Result result = OreProcessingBatchExecutor.execute(
                    inventory, entries(original), ignored -> BigNumber.valueOf(64), ignored -> charged);

            assertEquals(charged, result.committed());
            assertEquals(!charged, result.rolledBack());
            assertFalse(result.inputUnavailable());
            assertEquals(charged ? 2 : 0, result.entries().size());
            assertEquals(1, saves.get());
            assertBalances(DysonOreProcessingCellInput.create(roundTrip(stack), null),
                    charged ? BigNumber.valueOf(0) : original, charged ? 1 : 3);
        }
    }

    @ParameterizedTest
    @CsvSource({"false, false", "false, true", "true, false", "true, true"})
    void failedCommitNotificationRestoresInputsBeforeTheCallerCanProduceAnything(
            boolean bulk, boolean refundSaveAlsoFails) {
        for (String exponent : List.of("3", "100", "100000000000")) {
            BigNumber original = BigNumber.scientific("1.23456789", exponent);
            ItemStack stack = cell(bulk, original);
            AtomicInteger saves = new AtomicInteger();
            AtomicInteger charges = new AtomicInteger();
            AtomicReference<ItemStack> persisted = new AtomicReference<>();
            RuntimeException commitFailure = new IllegalStateException("commit host save failed");
            RuntimeException refundFailure = new IllegalArgumentException("refund host save failed");
            OreProcessingInputInventory inventory = DysonOreProcessingCellInput.create(stack, () -> {
                int attempts = saves.incrementAndGet();
                persisted.set(roundTrip(stack));
                if (attempts == 1) throw commitFailure;
                if (refundSaveAlsoFails) throw refundFailure;
            });
            assertNotNull(inventory);

            assertSame(commitFailure, assertThrows(IllegalStateException.class, () ->
                    OreProcessingBatchExecutor.execute(inventory, entries(original),
                            ignored -> BigNumber.valueOf(64), ignored -> {
                                charges.incrementAndGet();
                                return true;
                            })));

            assertBalances(inventory, original, 3);
            assertBalances(DysonOreProcessingCellInput.create(roundTrip(stack), null), original, 3);
            assertBalances(DysonOreProcessingCellInput.create(persisted.get(), null), original, 3);
            assertEquals(2, saves.get());
            assertEquals(1, charges.get());
            assertEquals(refundSaveAlsoFails ? 1 : 0, commitFailure.getSuppressed().length);
            if (refundSaveAlsoFails) assertSame(refundFailure, commitFailure.getSuppressed()[0]);
        }
    }

    private static ItemStack cell(boolean bulk, BigNumber original) {
        ItemStack stack = new ItemStack(bulk ? AE2Integration.DYSON_STORAGE_CELL.get()
                : AE2Integration.DYSON_EXACT_STORAGE_CELL.get());
        DysonStorageCellInventory inventory = new DysonStorageCellInventory(stack, null,
                DysonStorageCellInventory.Kind.ITEM, bulk);
        assertEquals(0, original.compareTo(inventory.insertExact(IRON, original, false)));
        inventory.insertExact(DIAMOND, BigNumber.valueOf(3), false);
        inventory.insertExact(GOLD, BigNumber.valueOf(17), false);
        return stack;
    }

    private static List<OreProcessingHubBlockEntity.PlanEntry> entries(BigNumber original) {
        return List.of(new OreProcessingHubBlockEntity.PlanEntry(IRON, original.deepCopy(),
                        new ItemStack(Items.IRON_INGOT)),
                new OreProcessingHubBlockEntity.PlanEntry(DIAMOND, BigNumber.valueOf(2),
                        new ItemStack(Items.DIAMOND)));
    }

    private static void assertBalances(OreProcessingInputInventory inventory, BigNumber iron, int diamonds) {
        assertNotNull(inventory);
        assertEquals(0, iron.compareTo(inventory.getItemAmount(IRON)));
        assertEquals(0, BigNumber.valueOf(diamonds).compareTo(inventory.getItemAmount(DIAMOND)));
        assertEquals(0, BigNumber.valueOf(17).compareTo(inventory.getItemAmount(GOLD)));
        assertEquals(iron.signum() > 0 ? 3 : 2, inventory.itemEntries().size());
    }

    private static ItemStack roundTrip(ItemStack stack) {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            NbtIo.write((CompoundTag) stack.save(provider), new DataOutputStream(bytes));
            CompoundTag saved = NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
            return ItemStack.parse(provider, saved).orElseThrow();
        } catch (IOException exception) {
            throw new AssertionError("Unable to reload ore processing cell", exception);
        }
    }
}
