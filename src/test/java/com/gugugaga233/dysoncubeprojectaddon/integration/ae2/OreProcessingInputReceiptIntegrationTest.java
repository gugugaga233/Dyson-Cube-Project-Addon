package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Action;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.State;
import com.gugugaga233.dysoncubeprojectaddon.testsupport.TestRuntimeRegistrationContext;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Uses registered Dyson cells and their authoritative persistent components")
class OreProcessingInputReceiptIntegrationTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ore");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ore");

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TestRuntimeRegistrationContext.ensureInitializedFor(OreProcessingInputReceiptIntegrationTest.class);
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void debitAndRefundRetryAcrossBinaryReloadPreserveUnrelatedWrites(Kind kind) {
        Fixture fixture = new Fixture(kind, BigNumber.valueOf(20));
        UUID transactionId = UUID.randomUUID();
        assertTrue(fixture.apply(transactionId, 7, Action.DEBIT));
        assertAmount(13, fixture.input.getItemAmount(IRON));
        fixture.reload();
        assertTrue(fixture.apply(transactionId, 7, Action.DEBIT));
        fixture.add(IRON, BigNumber.valueOf(5));
        fixture.add(GOLD, BigNumber.valueOf(9));
        assertTrue(fixture.apply(transactionId, 7, Action.REFUND));
        fixture.reload();
        assertTrue(fixture.apply(transactionId, 7, Action.REFUND));
        assertFalse(fixture.apply(transactionId, 7, Action.DEBIT));
        assertAmount(25, fixture.input.getItemAmount(IRON));
        assertAmount(9, fixture.input.getItemAmount(GOLD));
        assertEquals(State.REFUNDED, fixture.input.processingInputReceipt(transactionId).state());
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void completionCannotRefundAndIdentityMismatchCannotSpendAgain(Kind kind) {
        Fixture fixture = new Fixture(kind, BigNumber.valueOf(20));
        UUID transactionId = UUID.randomUUID();
        assertTrue(fixture.apply(transactionId, 20, Action.DEBIT));
        assertTrue(fixture.apply(transactionId, 20, Action.COMPLETE));
        fixture.reload();
        assertTrue(fixture.apply(transactionId, 20, Action.COMPLETE));
        assertTrue(fixture.apply(transactionId, 20, Action.DEBIT));
        assertFalse(fixture.apply(transactionId, 20, Action.REFUND));
        assertFalse(fixture.apply(transactionId, 19, Action.DEBIT));
        assertFalse(fixture.input.applyProcessingInput(transactionId, GOLD, BigNumber.valueOf(20), Action.DEBIT));
        assertAmount(0, fixture.input.getItemAmount(IRON));
        assertEquals(State.COMPLETED, fixture.input.processingInputReceipt(transactionId).state());
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void trulyMissingStockCreatesNoReceiptAndDoesNotMutateOtherResources(Kind kind) {
        Fixture fixture = new Fixture(kind, BigNumber.valueOf(20));
        UUID transactionId = UUID.randomUUID();
        fixture.add(GOLD, BigNumber.valueOf(9));
        assertFalse(fixture.apply(transactionId, 21, Action.DEBIT));
        fixture.reload();
        assertNull(fixture.input.processingInputReceipt(transactionId));
        assertAmount(20, fixture.input.getItemAmount(IRON));
        assertAmount(9, fixture.input.getItemAmount(GOLD));
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void absorbedDebitRetainsItsReceiptAndDoesNotBecomeAFalseShortage(Kind kind) {
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        Fixture fixture = new Fixture(kind, huge);
        UUID transactionId = UUID.randomUUID();
        assertTrue(fixture.apply(transactionId, 1, Action.DEBIT));
        fixture.reload();
        assertTrue(fixture.apply(transactionId, 1, Action.DEBIT));
        assertEquals(0, huge.compareTo(fixture.input.getItemAmount(IRON)));
        assertTrue(fixture.apply(transactionId, 1, Action.REFUND));
        fixture.reload();
        assertEquals(0, huge.compareTo(fixture.input.getItemAmount(IRON)));
        assertEquals(State.REFUNDED, fixture.input.processingInputReceipt(transactionId).state());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void saveNotificationFailureLeavesTheRealCellAndReceiptConsistentForRecovery(boolean refund) {
        Fixture fixture = new Fixture(Kind.EXACT, BigNumber.valueOf(20));
        UUID transactionId = UUID.randomUUID();
        if (refund) assertTrue(fixture.apply(transactionId, 7, Action.DEBIT));
        RuntimeException failure = new IllegalStateException("host notification failed");
        var failing = DysonOreProcessingCellInput.create(fixture.stack, () -> { throw failure; });
        Action action = refund ? Action.REFUND : Action.DEBIT;
        assertSame(failure, assertThrows(IllegalStateException.class, () ->
                failing.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), action)));
        fixture.reload();
        assertEquals(refund ? State.REFUNDED : State.DEBITED,
                fixture.input.processingInputReceipt(transactionId).state());
        assertTrue(fixture.apply(transactionId, 7, action));
        assertAmount(refund ? 20 : 13, fixture.input.getItemAmount(IRON));
    }

    @ParameterizedTest
    @EnumSource(value = Action.class, names = {"DEBIT", "REFUND", "COMPLETE"})
    void retryAfterSaveNotificationFailureCompletesTheDirtyNotification(Action action) {
        Fixture fixture = new Fixture(Kind.EXACT, BigNumber.valueOf(20));
        AtomicInteger notifications = new AtomicInteger();
        var input = DysonOreProcessingCellInput.create(fixture.stack, () -> {
            if (notifications.incrementAndGet() == 1) throw new IllegalStateException("first notification failed");
        });
        UUID transactionId = UUID.randomUUID();
        if (action != Action.DEBIT) assertTrue(fixture.apply(transactionId, 7, Action.DEBIT));
        assertThrows(IllegalStateException.class, () -> input.applyProcessingInput(
                transactionId, IRON, BigNumber.valueOf(7), action));
        assertEquals(1, notifications.get());
        assertTrue(input.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), action));
        assertEquals(2, notifications.get());
        fixture.reload();
        assertEquals(action == Action.REFUND ? 20 : 13, fixture.input.getItemAmount(IRON).getEnergyStoredLong());
        assertEquals(action == Action.REFUND ? State.REFUNDED
                : action == Action.COMPLETE ? State.COMPLETED : State.DEBITED,
                fixture.input.processingInputReceipt(transactionId).state());
    }

    @Test
    void repeatedNotificationErrorsRemainPendingUntilOneSucceedsWithoutRepeatedDebit() {
        Fixture fixture = new Fixture(Kind.BULK, BigNumber.valueOf(20));
        AtomicInteger notifications = new AtomicInteger();
        AssertionError failure = new AssertionError("host dirty notification failed");
        var input = DysonOreProcessingCellInput.create(fixture.stack, () -> {
            if (notifications.incrementAndGet() <= 2) throw failure;
        });
        UUID transactionId = UUID.randomUUID();
        for (int attempt = 0; attempt < 2; attempt++) {
            assertSame(failure, assertThrows(AssertionError.class, () -> input.applyProcessingInput(
                    transactionId, IRON, BigNumber.valueOf(7), Action.DEBIT)));
            assertAmount(13, input.getItemAmount(IRON));
        }
        assertTrue(input.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), Action.DEBIT));
        assertEquals(3, notifications.get());
        assertTrue(input.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), Action.DEBIT));
        assertEquals(3, notifications.get());
        fixture.reload();
        assertAmount(13, fixture.input.getItemAmount(IRON));
        assertEquals(State.DEBITED, fixture.input.processingInputReceipt(transactionId).state());
    }

    @ParameterizedTest
    @EnumSource(value = Action.class, names = {"DEBIT", "REFUND", "COMPLETE"})
    void recreatingTheCellViewStillConfirmsARecoveredReceiptToItsHost(Action action) {
        Fixture fixture = new Fixture(Kind.EXACT, BigNumber.valueOf(20));
        UUID transactionId = UUID.randomUUID();
        if (action != Action.DEBIT) assertTrue(fixture.apply(transactionId, 7, Action.DEBIT));
        var failing = DysonOreProcessingCellInput.create(fixture.stack, () -> {
            throw new IllegalStateException("host did not mark the stack dirty");
        });
        assertThrows(IllegalStateException.class, () -> failing.applyProcessingInput(
                transactionId, IRON, BigNumber.valueOf(7), action));
        fixture.reload();
        AtomicInteger recoveredNotifications = new AtomicInteger();
        var recovered = DysonOreProcessingCellInput.create(fixture.stack, recoveredNotifications::incrementAndGet);
        assertTrue(recovered.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), action));
        assertEquals(1, recoveredNotifications.get());
        assertTrue(recovered.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), action));
        assertEquals(1, recoveredNotifications.get());
        assertFalse(fixture.stack.get(DCPAttachments.DYSON_AE_CELL_CONTENTS.get())
                .contains("processingInputNotificationPending"));
        fixture.reload();
        assertAmount(action == Action.REFUND ? 20 : 13, fixture.input.getItemAmount(IRON));
    }

    @Test
    void aSecondCellViewAndAnOlderOrdinaryBatchCannotOverwriteReceiptOrBalances() {
        Fixture fixture = new Fixture(Kind.BULK, BigNumber.valueOf(20));
        var ordinary = new DysonStorageCellInventory(fixture.stack, null);
        ordinary.beginBatch();
        ordinary.insertExact(IRON, BigNumber.valueOf(5), false);
        UUID transactionId = UUID.randomUUID();
        assertTrue(fixture.apply(transactionId, 7, Action.DEBIT));
        ordinary.endBatch();
        fixture.reload();
        assertAmount(18, fixture.input.getItemAmount(IRON));
        assertEquals(State.DEBITED, fixture.input.processingInputReceipt(transactionId).state());
        assertTrue(fixture.apply(transactionId, 7, Action.REFUND));
        fixture.reload();
        assertAmount(25, fixture.input.getItemAmount(IRON));
    }

    @Test
    void anOlderOrdinaryBatchPreservesThePendingHostNotificationForAReceipt() {
        Fixture fixture = new Fixture(Kind.BULK, BigNumber.valueOf(20));
        var ordinary = new DysonStorageCellInventory(fixture.stack, null);
        ordinary.beginBatch();
        ordinary.insertExact(IRON, BigNumber.valueOf(5), false);
        UUID transactionId = UUID.randomUUID();
        var failing = DysonOreProcessingCellInput.create(fixture.stack, () -> {
            throw new IllegalStateException("host notification failed");
        });
        assertThrows(IllegalStateException.class, () -> failing.applyProcessingInput(
                transactionId, IRON, BigNumber.valueOf(7), Action.DEBIT));
        ordinary.endBatch();
        fixture.reload();
        assertAmount(18, fixture.input.getItemAmount(IRON));
        AtomicInteger notifications = new AtomicInteger();
        var recovered = DysonOreProcessingCellInput.create(fixture.stack, notifications::incrementAndGet);
        assertTrue(recovered.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), Action.DEBIT));
        assertEquals(1, notifications.get());
        assertTrue(recovered.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), Action.REFUND));
        fixture.reload();
        assertAmount(25, fixture.input.getItemAmount(IRON));
        assertEquals(State.REFUNDED, fixture.input.processingInputReceipt(transactionId).state());
    }

    @Test
    void processingCannotReturnAnUnpersistedReceiptFromInsideAnOuterCellBatch() {
        Fixture fixture = new Fixture(Kind.EXACT, BigNumber.valueOf(20));
        var inventory = new DysonStorageCellInventory(fixture.stack, null);
        var input = new DysonOreProcessingCellInput(inventory);
        UUID transactionId = UUID.randomUUID();
        input.beginBatch();
        assertThrows(IllegalStateException.class, () ->
                input.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), Action.DEBIT));
        input.endBatch();
        fixture.reload();
        assertNull(fixture.input.processingInputReceipt(transactionId));
        assertAmount(20, fixture.input.getItemAmount(IRON));
    }

    @Test
    void rejectedAndReplayedCellActionsDoNotNotifyTheHost() {
        Fixture fixture = new Fixture(Kind.EXACT, BigNumber.valueOf(20));
        AtomicInteger notifications = new AtomicInteger();
        var input = DysonOreProcessingCellInput.create(fixture.stack, notifications::incrementAndGet);
        UUID transactionId = UUID.randomUUID();
        assertFalse(input.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(21), Action.DEBIT));
        assertEquals(0, notifications.get());
        assertTrue(input.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), Action.DEBIT));
        assertEquals(1, notifications.get());
        assertTrue(input.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), Action.DEBIT));
        assertEquals(1, notifications.get());
        assertFalse(input.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(8), Action.DEBIT));
        assertEquals(1, notifications.get());
    }

    @Test
    void corruptReceiptQuarantinesTheCellWithoutOverwritingItsAuthoritativeData() {
        Fixture fixture = new Fixture(Kind.EXACT, BigNumber.valueOf(20));
        UUID transactionId = UUID.randomUUID();
        assertTrue(fixture.apply(transactionId, 7, Action.DEBIT));
        var type = DCPAttachments.DYSON_AE_CELL_CONTENTS.get();
        CompoundTag contents = fixture.stack.get(type).copy();
        contents.getCompound("processingInputTransactions").getList("receipts", Tag.TAG_COMPOUND)
                .getCompound(0).putString("state", "UNKNOWN");
        fixture.stack.set(type, contents);
        var inventory = new DysonStorageCellInventory(fixture.stack, null);
        var input = new DysonOreProcessingCellInput(inventory);
        assertTrue(inventory.isQuarantined());
        assertFalse(input.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), Action.REFUND));
        assertNull(input.processingInputReceipt(transactionId));
        assertEquals(contents, fixture.stack.get(type));
    }

    @Test
    void corruptReceiptLoadPreservesStockAndDisablesAnExistingMiningInventoryJournal() {
        Fixture fixture = new Fixture(Kind.CACHE, BigNumber.valueOf(20));
        UUID transactionId = UUID.randomUUID();
        assertTrue(fixture.apply(transactionId, 7, Action.DEBIT));
        AbsoluteMiningInventory inventory = (AbsoluteMiningInventory) fixture.input;
        CompoundTag contents = inventory.save();
        contents.getCompound("processingInputTransactions").putInt("version", 2);
        inventory.load(roundTrip(contents));
        assertAmount(13, inventory.getItemAmount(IRON));
        assertEquals(contents, inventory.save());
        assertNull(inventory.processingInputReceipt(transactionId));
        assertFalse(fixture.apply(transactionId, 7, Action.REFUND));
        assertFalse(fixture.apply(UUID.randomUUID(), 1, Action.DEBIT));
    }

    @Test
    void aNewMiningInventoryPreservesBothStockAndUnreadableReceiptsForItsHostSave() {
        Fixture fixture = new Fixture(Kind.CACHE, BigNumber.valueOf(20));
        UUID transactionId = UUID.randomUUID();
        assertTrue(fixture.apply(transactionId, 7, Action.DEBIT));
        CompoundTag contents = ((AbsoluteMiningInventory) fixture.input).save();
        contents.getCompound("processingInputTransactions").putInt("version", 2);
        AbsoluteMiningInventory restored = new AbsoluteMiningInventory();
        try {
            restored.load(roundTrip(contents));
        } catch (RuntimeException ignored) {
        }
        assertEquals(contents, restored.save());
        assertAmount(13, restored.getItemAmount(IRON));
        assertFalse(restored.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), Action.REFUND));
        assertNull(restored.processingInputReceipt(transactionId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"empty", "type", "version", "state"})
    void unreadableMiningJournalSurvivesOrdinaryWritesAndTwoBinaryReloads(String fault) {
        Fixture fixture = new Fixture(Kind.CACHE, BigNumber.valueOf(20));
        UUID transactionId = UUID.randomUUID();
        assertTrue(fixture.apply(transactionId, 7, Action.DEBIT));
        CompoundTag saved = ((AbsoluteMiningInventory) fixture.input).save();
        corruptJournal(saved, fault);
        Tag original = saved.get("processingInputTransactions").copy();
        for (boolean legacy : new boolean[]{false, true}) {
            AbsoluteMiningInventory restored = new AbsoluteMiningInventory();
            if (legacy) restored.loadLegacyBigNumber(roundTrip(saved));
            else restored.load(roundTrip(saved));
            assertAmount(13, restored.getItemAmount(IRON));
            assertNull(restored.processingInputReceipt(transactionId));
            assertFalse(restored.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), Action.REFUND));
            assertFalse(restored.applyProcessingInput(UUID.randomUUID(), IRON, BigNumber.valueOf(1), Action.DEBIT));
            restored.addItem(new ItemStack(Items.GOLD_ORE), BigNumber.valueOf(9));
            assertAmount(4, restored.extractItemExact(IRON, BigNumber.valueOf(4), false));
            CompoundTag resaved = roundTrip(restored.save());
            assertEquals(original, resaved.get("processingInputTransactions"));
            AbsoluteMiningInventory reloaded = new AbsoluteMiningInventory();
            reloaded.load(resaved);
            assertAmount(9, reloaded.getItemAmount(IRON));
            assertAmount(9, reloaded.getItemAmount(GOLD));
            assertEquals(original, reloaded.save().get("processingInputTransactions"));
            assertFalse(reloaded.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(7), Action.REFUND));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"empty", "type", "version", "notification_type", "notification_zero", "notification_only"})
    void unreadableCellJournalCannotBeResetByAnOrdinaryWrite(String fault) {
        Fixture fixture = new Fixture(Kind.EXACT, BigNumber.valueOf(20));
        UUID transactionId = UUID.randomUUID();
        assertTrue(fixture.apply(transactionId, 7, Action.DEBIT));
        var type = DCPAttachments.DYSON_AE_CELL_CONTENTS.get();
        CompoundTag saved = fixture.stack.get(type).copy();
        corruptJournal(saved, fault);
        fixture.stack.set(type, roundTrip(saved));
        var inventory = new DysonStorageCellInventory(fixture.stack, null);
        assertTrue(inventory.isQuarantined());
        assertAmount(0, inventory.insertExact(GOLD, BigNumber.valueOf(9), false));
        inventory.persist();
        assertEquals(saved, fixture.stack.get(type));
    }

    private static void corruptJournal(CompoundTag root, String fault) {
        switch (fault) {
            case "empty" -> root.put("processingInputTransactions", new CompoundTag());
            case "type" -> root.put("processingInputTransactions", StringTag.valueOf("unreadable"));
            case "version" -> root.getCompound("processingInputTransactions").putInt("version", 2);
            case "state" -> root.getCompound("processingInputTransactions")
                    .getList("receipts", Tag.TAG_COMPOUND).getCompound(0).putString("state", "UNKNOWN");
            case "notification_type" -> root.putString("processingInputNotificationPending", "invalid");
            case "notification_zero" -> root.putBoolean("processingInputNotificationPending", false);
            case "notification_only" -> {
                root.remove("processingInputTransactions");
                root.putBoolean("processingInputNotificationPending", true);
            }
            default -> throw new AssertionError(fault);
        }
    }

    private enum Kind { CACHE, EXACT, BULK }

    private static final class Fixture {
        private final Kind kind;
        private ItemStack stack;
        private OreProcessingInputInventory input;

        private Fixture(Kind kind, BigNumber amount) {
            this.kind = kind;
            if (kind == Kind.CACHE) input = new AbsoluteMiningInventory();
            else {
                stack = new ItemStack(kind == Kind.BULK ? AE2Integration.DYSON_STORAGE_CELL.get()
                        : AE2Integration.DYSON_EXACT_STORAGE_CELL.get());
                input = DysonOreProcessingCellInput.create(stack, null);
            }
            add(IRON, amount);
        }

        private void add(ResourceLocation id, BigNumber amount) {
            if (kind == Kind.CACHE) ((AbsoluteMiningInventory) input).addItem(
                    new ItemStack(BuiltInRegistries.ITEM.get(id)), amount);
            else new DysonStorageCellInventory(stack, null).insertExact(id, amount, false);
        }

        private boolean apply(UUID transactionId, long amount, Action action) {
            return input.applyProcessingInput(transactionId, IRON, BigNumber.valueOf(amount), action);
        }

        private void reload() {
            var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
            if (kind == Kind.CACHE) {
                CompoundTag saved = roundTrip(((AbsoluteMiningInventory) input).save());
                AbsoluteMiningInventory restored = new AbsoluteMiningInventory();
                restored.load(saved);
                input = restored;
            } else {
                stack = ItemStack.parse(provider, roundTrip((CompoundTag) stack.save(provider))).orElseThrow();
                input = DysonOreProcessingCellInput.create(stack, null);
            }
        }
    }

    private static CompoundTag roundTrip(CompoundTag tag) {
        try {
            var bytes = new ByteArrayOutputStream();
            NbtIo.write(tag, new DataOutputStream(bytes));
            return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
    }

    private static void assertAmount(long expected, BigNumber actual) {
        assertEquals(0, BigNumber.valueOf(expected).compareTo(actual));
    }
}
