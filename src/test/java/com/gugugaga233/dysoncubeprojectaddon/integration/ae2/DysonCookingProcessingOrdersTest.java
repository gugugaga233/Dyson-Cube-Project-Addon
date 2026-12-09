package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingParallelQuota;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Action;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.State;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Phase;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingOutputTransactions;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal.Stage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Executes processing orders against real hubs, energy accounts and registered Dyson cells")
class DysonCookingProcessingOrdersTest {
    private static final ResourceLocation ORE = ResourceLocation.parse("minecraft:iron_ore");
    private static final ResourceLocation INGOT = ResourceLocation.parse("minecraft:iron_ingot");
    private final CookingProcessingMachineAdapterTest configuration = new CookingProcessingMachineAdapterTest();

    @BeforeAll
    static void bootstrap() {
        CookingProcessingMachineAdapterTest.bootstrap();
    }

    @BeforeEach
    void configure() throws Exception {
        configuration.installMemoryConfiguration();
    }

    @AfterEach
    void restore() {
        configuration.restoreConfiguration();
    }

    @Test
    void completeOrderDebitsInputsEnergyAndParallelOnceAndProducesTheFinalOutput() throws Exception {
        var fixture = new Fixture();
        var receiver = fixture.cell(false);
        fixture.grid.mount(new DriveWatcher(receiver.inventory, () -> { }), 0);

        var result = fixture.submit(CraftingQuantity.of(2));

        assertEquals("delivered", result.status());
        assertEquals(1L, fixture.machine.source.getAbsoluteMiningInventory().getItemAmount(ORE).getEnergyStoredLong());
        assertEquals(0L, fixture.machine.source.getLocalUpgradeEnergy().getEnergyStoredLong());
        assertEquals(2L, receiver.inventory.getExactAmount(INGOT).getEnergyStoredLong());
        var order = fixture.journal.get(result.id());
        assertTrue(order.inputSettled() && order.energySettled() && order.parallelSettled());
        assertEquals(OreProcessingParallelQuota.Phase.COMPLETED,
                fixture.machine.machine.cookingParallelReceipt(order.parallelAccount(), order.parallelReservation()).phase());
        assertEquals("delivered", fixture.resume(result.id()).status());
        assertEquals("delivered", fixture.cancel(result.id()).status());
        assertEquals(2L, receiver.inventory.getExactAmount(INGOT).getEnergyStoredLong());
        assertEquals(1L, fixture.machine.source.getAbsoluteMiningInventory().getItemAmount(ORE).getEnergyStoredLong());
    }

    @Test
    void hugeOrderUsesBigNumberWithoutFiniteInsertionOrPerItemTasks() throws Exception {
        var fixture = new Fixture();
        var receiver = fixture.cell(true);
        fixture.grid.mount(new DriveWatcher(receiver.inventory, () -> { }), 0);
        CraftingQuantity huge = CraftingQuantity.from(BigNumber.scientific("1", "100000000000"));
        fixture.machine.upgrades(12_500_000_000L, 0, 0);
        fixture.machine.stock(huge.toFluxValue());
        fixture.machine.energy(huge.multiply(CraftingQuantity.of(12_000)).toFluxValue());

        var result = fixture.submit(huge);

        assertEquals("delivered", result.status());
        assertEquals(huge, CraftingQuantity.from(receiver.inventory.getExactAmount(INGOT)));
        assertTrue(fixture.machine.source.getAbsoluteMiningInventory().getItemAmount(ORE).isZero());
        assertTrue(fixture.machine.source.getLocalUpgradeEnergy().isZero());
        assertEquals(1L, fixture.journal.get(result.id()).deliveryOperation());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void outputHostFailureRecoversFromBinaryReloadWithoutRecrediting(boolean failOnCompletion) throws Exception {
        var fixture = new Fixture();
        var receiver = fixture.cell(false);
        receiver.failOnCompletion = failOnCompletion;
        receiver.injectFailure = true;
        fixture.grid.mount(new DriveWatcher(receiver.inventory, () -> { }), 0);

        var result = fixture.submit(CraftingQuantity.of(2));

        assertEquals("output_pending", result.status());
        assertEquals(1, receiver.failures);
        assertNotNull(fixture.journal.get(result.id()).inFlight());
        assertEquals(failOnCompletion, fixture.journal.get(result.id()).inFlight().settled());
        fixture.journal = OreProcessingOrderJournal.load(binary(receiver.savedJournal), null);
        fixture.grid.mounts.clear();
        fixture.grid.nodes.removeIf(node -> node.getOwner() == fixture.machine.machine);
        var restored = fixture.cell(receiver.savedStack, false);
        fixture.grid.mount(new DriveWatcher(restored.inventory, () -> { }), -100);

        assertEquals("delivered", fixture.resume(result.id()).status());
        assertEquals("delivered", fixture.resume(result.id()).status());
        assertNull(fixture.journal.get(result.id()).inFlight());
        assertEquals(2L, restored.inventory.getExactAmount(INGOT).getEnergyStoredLong());
        assertEquals(1L, fixture.machine.source.getAbsoluteMiningInventory().getItemAmount(ORE).getEnergyStoredLong());
        assertEquals(0L, fixture.machine.source.getLocalUpgradeEnergy().getEnergyStoredLong());
    }

    @Test
    void disconnectedOutputRemainsAnObligationAndNewCurrentNetworkStorageCanReceiveIt() throws Exception {
        var fixture = new Fixture();
        var result = fixture.submit(CraftingQuantity.of(2));
        assertEquals("output_pending", result.status());
        fixture.journal = OreProcessingOrderJournal.load(binary(fixture.journal.save(new CompoundTag(), null)), null);
        var disconnected = fixture.cell(false);
        var otherNetwork = new DysonBatchTestSupport.Grid();
        otherNetwork.mount(disconnected.inventory, 100);
        var connected = fixture.cell(false);
        fixture.grid.mount(connected.inventory, -100);

        assertEquals("delivered", fixture.resume(result.id()).status());
        assertEquals(2L, connected.inventory.getExactAmount(INGOT).getEnergyStoredLong());
        assertTrue(disconnected.inventory.getExactAmount(INGOT).isZero());
    }

    @Test
    void interruptedParallelReservationCanBeCancelledAfterMachineAndHubReload() throws Exception {
        var fixture = new Fixture();
        boolean[] failed = {false};
        fixture.machine.level.failNotification = position -> {
            var pending = fixture.journal.pending(fixture.machine.player.getUUID(), fixture.terminal);
            if (failed[0] || pending.size() != 1) return false;
            var order = pending.getFirst();
            var receipt = fixture.machine.machine.cookingParallelReceipt(order.parallelAccount(), order.parallelReservation());
            if (receipt == null || receipt.phase() != OreProcessingParallelQuota.Phase.PENDING) return false;
            failed[0] = true;
            return true;
        };
        var result = fixture.submit(CraftingQuantity.of(2));
        assertEquals("pending", result.status());
        assertEquals(Stage.ACQUIRING, fixture.journal.get(result.id()).stage());
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        CompoundTag machineTag = binary(fixture.machine.machine.saveWithoutMetadata(registries));
        CompoundTag hubTag = binary(fixture.machine.source.saveWithoutMetadata(registries));
        fixture.journal = OreProcessingOrderJournal.load(binary(fixture.journal.save(new CompoundTag(), null)), null);
        fixture.machine.machine.loadWithComponents(machineTag, registries);
        fixture.machine.source.loadWithComponents(hubTag, registries);

        assertEquals("refunded", fixture.cancel(result.id()).status());
        assertEquals("refunded", fixture.cancel(result.id()).status());
        assertEquals(3L, fixture.machine.source.getAbsoluteMiningInventory().getItemAmount(ORE).getEnergyStoredLong());
        assertEquals(24_000L, fixture.machine.source.getLocalUpgradeEnergy().getEnergyStoredLong());
        var order = fixture.journal.get(result.id());
        assertEquals(OreProcessingParallelQuota.Phase.REFUNDED,
                fixture.machine.machine.cookingParallelReceipt(order.parallelAccount(), order.parallelReservation()).phase());
    }

    @ParameterizedTest
    @ValueSource(strings = {"input", "energy", "parallel"})
    void unconfirmedCompletedSourceReceiptSurvivesPruningAndBinaryReload(String account) throws Exception {
        var fixture = new Fixture();
        boolean[] failed = {false};
        fixture.machine.level.failNotification = position -> {
            var pending = fixture.journal.pending(fixture.machine.player.getUUID(), fixture.terminal);
            if (failed[0] || pending.size() != 1) return false;
            var order = pending.getFirst();
            if (order.stage() != Stage.COMMITTING) return false;
            var input = fixture.machine.source.getAbsoluteMiningInventory().processingInputReceipt(order.inputTransaction());
            var energy = fixture.machine.source.processingEnergyReservation(order.energyReservation());
            var parallel = fixture.machine.machine.cookingParallelReceipt(order.parallelAccount(), order.parallelReservation());
            boolean complete = switch (account) {
                case "input" -> !order.inputSettled() && input != null && input.state() == State.COMPLETED;
                case "energy" -> !order.energySettled() && energy != null && energy.phase() == Phase.COMPLETED;
                case "parallel" -> !order.parallelSettled() && parallel != null
                        && parallel.phase() == OreProcessingParallelQuota.Phase.COMPLETED;
                default -> false;
            };
            if (complete) failed[0] = true;
            return complete;
        };
        var result = fixture.submit(CraftingQuantity.of(2));
        assertTrue(failed[0]);
        assertEquals(Stage.COMMITTING, fixture.journal.get(result.id()).stage());
        fixture.machine.energy(12_000);
        var original = fixture.journal.get(result.id());
        for (int index = 0; index <= 1024; index++) {
            UUID extra = UUID.randomUUID();
            switch (account) {
                case "input" -> {
                    var inventory = fixture.machine.source.getAbsoluteMiningInventory();
                    assertTrue(inventory.applyProcessingInput(extra, ORE, BigNumber.valueOf(1), Action.DEBIT));
                    assertTrue(inventory.applyProcessingInput(extra, ORE, BigNumber.valueOf(1), Action.REFUND));
                }
                case "energy" -> {
                    assertTrue(fixture.machine.source.prepareOreProcessingEnergy(extra, BigNumber.valueOf(0)));
                    assertTrue(fixture.machine.source.applyOreProcessingEnergyReservation(extra, Action.DEBIT).reserved());
                    assertEquals(Phase.COMPLETED,
                            fixture.machine.source.applyOreProcessingEnergyReservation(extra, Action.COMPLETE).phase());
                }
                case "parallel" -> {
                    assertTrue(fixture.machine.machine.reserveCookingParallel(original.parallelAccount(), extra,
                            fixture.machine.player, Items.IRON_ORE, BigNumber.valueOf(1)));
                    assertTrue(fixture.machine.machine.completeCookingParallel(original.parallelAccount(), extra));
                }
                default -> throw new AssertionError(account);
            }
        }
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var machineTag = binary(fixture.machine.machine.saveWithoutMetadata(registries));
        var hubTag = binary(fixture.machine.source.saveWithoutMetadata(registries));
        fixture.journal = OreProcessingOrderJournal.load(binary(fixture.journal.save(new CompoundTag(), null)), null);
        fixture.machine.machine.loadWithComponents(machineTag, registries);
        fixture.machine.source.loadWithComponents(hubTag, registries);
        var receiver = fixture.cell(false);
        fixture.grid.mount(receiver.inventory, 0);

        assertEquals("delivered", fixture.resume(result.id()).status());
        assertEquals("delivered", fixture.resume(result.id()).status());
        assertNull(fixture.journal.protection(result.id()));
        assertEquals(2L, receiver.inventory.getExactAmount(INGOT).getEnergyStoredLong());
        assertEquals(1L, fixture.machine.source.getAbsoluteMiningInventory().getItemAmount(ORE).getEnergyStoredLong());
    }

    @Test
    void completedOutputReceiptSurvivesPruningBeforeOrderConfirmationAndReload() throws Exception {
        var fixture = new Fixture();
        var receiver = fixture.cell(false);
        receiver.injectFailure = true;
        receiver.failOnCompletion = true;
        fixture.grid.mount(receiver.inventory, 0);
        var result = fixture.submit(CraftingQuantity.of(2));
        assertEquals("output_pending", result.status());
        UUID transfer = fixture.journal.get(result.id()).inFlight().id();

        for (int index = 0; index <= OreProcessingOutputTransactions.MAX_FINISHED; index++) {
            UUID extra = UUID.randomUUID();
            assertTrue(receiver.inventory.applyProcessingOutput(extra, INGOT, BigNumber.valueOf(1), false));
            assertTrue(receiver.inventory.applyProcessingOutput(extra, INGOT, BigNumber.valueOf(1), true));
        }
        assertNotNull(receiver.inventory.processingOutputReceipt(transfer));
        fixture.journal = OreProcessingOrderJournal.load(binary(fixture.journal.save(new CompoundTag(), null)), null);
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        ItemStack restoredStack = ItemStack.parseOptional(registries,
                binary((CompoundTag) receiver.stack.save(registries)));
        fixture.grid.mounts.clear();
        var restored = fixture.cell(restoredStack, false);
        fixture.grid.mount(restored.inventory, 0);

        assertEquals("delivered", fixture.resume(result.id()).status());
        assertEquals("delivered", fixture.resume(result.id()).status());
        assertEquals(2L + OreProcessingOutputTransactions.MAX_FINISHED + 1L,
                restored.inventory.getExactAmount(INGOT).getEnergyStoredLong());
        assertNull(fixture.journal.protection(result.id()));
    }

    @Test
    void failedOutputProtectionReleaseKeepsItsReferenceAfterAcknowledgementAndReload() throws Exception {
        var fixture = new Fixture();
        var receiver = fixture.cell(false);
        receiver.injectFailure = true;
        receiver.failOnRelease = true;
        fixture.grid.mount(receiver.inventory, 0);

        var result = fixture.submit(CraftingQuantity.of(2));

        assertEquals("delivered", result.status());
        assertEquals(1, receiver.failures);
        assertNotNull(fixture.journal.protection(result.id()).output());
        fixture.journal = OreProcessingOrderJournal.load(binary(receiver.savedJournal), null);
        fixture.grid.mounts.clear();
        var restored = fixture.cell(receiver.savedStack, false);
        fixture.grid.mount(restored.inventory, 0);

        assertEquals("delivered", fixture.resume(result.id()).status());
        assertNull(fixture.journal.protection(result.id()));
        assertEquals(2L, restored.inventory.getExactAmount(INGOT).getEnergyStoredLong());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aReplacementAtTheSamePositionCannotTakeOverOrRefundTheOriginalOrder(boolean replaceMachine) throws Exception {
        var fixture = new Fixture();
        fixture.machine.level.failNextNotification = true;
        var result = fixture.submit(CraftingQuantity.of(2));
        assertEquals(Stage.ACQUIRING, fixture.journal.get(result.id()).stage());
        var replacement = new CookingProcessingMachineAdapterTest.Fixture();
        fixture.machine.level.place(replaceMachine ? replacement.machine : replacement.source);

        assertEquals("pending", fixture.resume(result.id()).status());
        assertEquals(3L, replacement.source.getAbsoluteMiningInventory().getItemAmount(ORE).getEnergyStoredLong());
        assertEquals(24_000L, replacement.source.getLocalUpgradeEnergy().getEnergyStoredLong());
        assertEquals(Stage.ACQUIRING, fixture.journal.get(result.id()).stage());

        fixture.machine.level.place(replaceMachine ? fixture.machine.machine : fixture.machine.source);
        assertEquals("refunded", fixture.cancel(result.id()).status());
        assertNull(fixture.journal.protection(result.id()));
        assertEquals(3L, fixture.machine.source.getAbsoluteMiningInventory().getItemAmount(ORE).getEnergyStoredLong());
    }

    @Test
    void confirmedInputCellCanBeRemovedWhileTheRemainingAccountsFinish() throws Exception {
        var fixture = new Fixture();
        var validator = field(OreProcessingHubBlockEntity.class, "processingCellValidator");
        var factory = field(OreProcessingHubBlockEntity.class, "processingCellFactory");
        var previousValidator = validator.get(null);
        var previousFactory = factory.get(null);
        var slot = field(OreProcessingHubBlockEntity.class, "processingCell").get(fixture.machine.machine);
        var stackField = field(slot.getClass(), "stack");
        ItemStack inputStack = new ItemStack(AE2Integration.DYSON_EXACT_STORAGE_CELL.get());
        var input = new DysonStorageCellInventory(inputStack, null, DysonStorageCellInventory.Kind.ITEM, false);
        input.insertExact(ORE, BigNumber.valueOf(2), false);
        try {
            OreProcessingHubBlockEntity.setProcessingCellAdapter(DysonOreProcessingCellInput::supports,
                    DysonOreProcessingCellInput::create);
            stackField.set(slot, inputStack);
            fixture.machine.stock(0);
            boolean[] failed = {false};
            fixture.machine.level.failNotification = position -> {
                var pending = fixture.journal.pending(fixture.machine.player.getUUID(), fixture.terminal);
                if (failed[0] || pending.size() != 1) return false;
                var order = pending.getFirst();
                var reservation = fixture.machine.source.processingEnergyReservation(order.energyReservation());
                if (!order.inputSettled() || order.energySettled() || reservation == null
                        || reservation.phase() != Phase.COMPLETED) return false;
                failed[0] = true;
                return true;
            };
            var result = fixture.submit(CraftingQuantity.of(2));
            assertTrue(failed[0]);
            assertTrue(fixture.journal.get(result.id()).inputSettled());
            stackField.set(slot, ItemStack.EMPTY);
            var receiver = fixture.cell(false);
            fixture.grid.mount(receiver.inventory, 0);

            assertEquals("delivered", fixture.resume(result.id()).status());
            assertEquals(2L, receiver.inventory.getExactAmount(INGOT).getEnergyStoredLong());
            assertTrue(input.getExactAmount(ORE).isZero());
            assertTrue(fixture.machine.source.getAbsoluteMiningInventory().getItemAmount(ORE).isZero());
        } finally {
            validator.set(null, previousValidator);
            factory.set(null, previousFactory);
        }
    }

    @Test
    void ordinaryStorageThrowingAfterAcceptingIsNotBlindlyRetried() throws Exception {
        var fixture = new Fixture();
        int[] accepted = {0};
        fixture.grid.mount(new MEStorage() {
            @Override
            public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
                if (mode == Actionable.MODULATE) {
                    accepted[0] += (int) amount;
                    throw new IllegalStateException("ordinary storage accepted before its host failed");
                }
                return amount;
            }
            @Override public void getAvailableStacks(KeyCounter out) { }
            @Override public Component getDescription() { return Component.literal("ordinary"); }
        }, 0);
        var result = fixture.submit(CraftingQuantity.of(2));

        assertEquals("review", result.status());
        assertEquals(2, accepted[0]);
        fixture.journal = OreProcessingOrderJournal.load(binary(fixture.journal.save(new CompoundTag(), null)), null);
        assertEquals("review", fixture.resume(result.id()).status());
        assertEquals(2, accepted[0]);
        assertEquals(1L, fixture.machine.source.getAbsoluteMiningInventory().getItemAmount(ORE).getEnergyStoredLong());
    }

    @Test
    void unknownOrForeignRequestDoesNotCreateAnOrderOrConsumeAnything() throws Exception {
        var fixture = new Fixture();
        assertEquals("invalid", fixture.resume(UUID.randomUUID()).status());
        assertTrue(fixture.journal.pending(fixture.machine.player.getUUID(), fixture.terminal).isEmpty());
        var result = fixture.submit(CraftingQuantity.of(2));
        assertEquals("output_pending", result.status());
        assertEquals("invalid", DysonCookingProcessingOrders.resume(fixture.machine.level, fixture.grid.grid,
                SOURCE, fixture.journal, fixture.machine.player, UUID.randomUUID(), result.id()).status());
        assertEquals(Stage.OUTPUT_PENDING, fixture.journal.get(result.id()).stage());
    }

    private static CompoundTag binary(CompoundTag tag) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.write(tag, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    private static java.lang.reflect.Field field(Class<?> owner, String name) throws NoSuchFieldException {
        var result = owner.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }

    private static final class Fixture {
        final CookingProcessingMachineAdapterTest.Fixture machine = new CookingProcessingMachineAdapterTest.Fixture();
        final DysonBatchTestSupport.Grid grid = new DysonBatchTestSupport.Grid();
        final UUID terminal = UUID.randomUUID();
        OreProcessingOrderJournal journal = new OreProcessingOrderJournal();

        Fixture() throws Exception {
            machine.upgrades(1, 0, 0);
            grid.patterns.add(machine.pattern);
            grid.nodes.add(DysonBatchTestSupport.proxy(IGridNode.class, (proxy, method, arguments) -> switch (method.getName()) {
                case "getGrid" -> grid.grid;
                case "isActive", "isOnline" -> grid.active;
                case "getOwner" -> machine.machine;
                case "getService" -> null;
                default -> throw new UnsupportedOperationException(method.getName());
            }));
        }

        DysonCookingProcessingOrders.Result submit(CraftingQuantity operations) {
            var quote = CookingProcessingMachineAdapter.quote(machine.machine, machine.player, machine.pattern, operations);
            assertNotNull(quote);
            assertTrue(quote.isReady());
            return DysonCookingProcessingOrders.submit(machine.level, grid.grid, SOURCE, journal,
                    machine.player, terminal, quote, machine.pattern);
        }

        DysonCookingProcessingOrders.Result resume(UUID id) {
            return DysonCookingProcessingOrders.resume(machine.level, grid.grid, SOURCE, journal,
                    machine.player, terminal, id);
        }

        DysonCookingProcessingOrders.Result cancel(UUID id) {
            return DysonCookingProcessingOrders.cancel(machine.level, grid.grid, SOURCE, journal,
                    machine.player, terminal, id);
        }

        Receiver cell(boolean bulk) {
            return cell(new ItemStack(bulk ? AE2Integration.DYSON_STORAGE_CELL.get()
                    : AE2Integration.DYSON_EXACT_STORAGE_CELL.get()), bulk);
        }

        Receiver cell(ItemStack stack, boolean bulk) {
            return new Receiver(stack, bulk, this);
        }
    }

    private static final class Receiver {
        final ItemStack stack;
        final DysonStorageCellInventory inventory;
        final Fixture fixture;
        boolean injectFailure;
        boolean failOnCompletion;
        boolean failOnRelease;
        int failures;
        ItemStack savedStack;
        CompoundTag savedJournal;

        Receiver(ItemStack stack, boolean bulk, Fixture fixture) {
            this.stack = stack;
            this.fixture = fixture;
            this.inventory = new DysonStorageCellInventory(stack, this::changed,
                    DysonStorageCellInventory.Kind.ITEM, bulk);
        }

        void changed() {
            if (!injectFailure || failures > 0) return;
            if (failOnRelease) {
                var protectedOrders = fixture.journal.protectedOrders(fixture.machine.player.getUUID(), fixture.terminal);
                if (protectedOrders.size() != 1 || protectedOrders.getFirst().stage() != Stage.DELIVERED
                        || protectedOrders.getFirst().inFlight() != null) return;
                fail();
                return;
            }
            var pending = fixture.journal.pending(fixture.machine.player.getUUID(), fixture.terminal);
            if (pending.size() != 1 || pending.getFirst().inFlight() == null
                    || pending.getFirst().inFlight().settled() != failOnCompletion) return;
            var receipt = inventory.processingOutputReceipt(pending.getFirst().inFlight().id());
            if (receipt == null || (receipt.state() == OreProcessingOutputTransactions.State.COMPLETED)
                    != failOnCompletion) return;
            fail();
        }

        private void fail() {
            failures++;
            savedStack = stack.copy();
            savedJournal = fixture.journal.save(new CompoundTag(), null).copy();
            throw new IllegalStateException("injected output cell host notification failure");
        }
    }
}
