package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Action;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.State;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingEnergyTransactionsTest {
    @Test
    void refundAddsOnlyThisDebitToTheCurrentBalanceAndCannotRunAfterCompletion() {
        var account = new OreProcessingEnergyTransactions();
        UUID accountId = account.identity();
        UUID transaction = UUID.randomUUID();
        BigNumber original = new BigNumber(20.5);
        var debited = account.apply(original, accountId, transaction, BigNumber.valueOf(7), Action.DEBIT);
        assertTrue(debited.accepted());
        assertTrue(debited.changed());
        assertAmount(new BigNumber(13.5), debited.remaining());
        assertAmount(new BigNumber(20.5), original);
        BigNumber current = debited.remaining().add(BigNumber.valueOf(5));
        var retry = account.apply(current, accountId, transaction, BigNumber.valueOf(7), Action.DEBIT);
        assertTrue(retry.accepted());
        assertFalse(retry.changed());
        assertAmount(current, retry.remaining());
        var refunded = account.apply(current, accountId, transaction, BigNumber.valueOf(7), Action.REFUND);
        assertTrue(refunded.accepted());
        assertTrue(refunded.changed());
        assertAmount(new BigNumber(25.5), refunded.remaining());
        var repeated = account.apply(refunded.remaining(), accountId, transaction, BigNumber.valueOf(7), Action.REFUND);
        assertTrue(repeated.accepted());
        assertFalse(repeated.changed());
        assertFalse(account.apply(repeated.remaining(), accountId, transaction, BigNumber.valueOf(7), Action.COMPLETE).accepted());
        assertFalse(account.apply(repeated.remaining(), accountId, transaction, BigNumber.valueOf(7), Action.DEBIT).accepted());
    }

    @Test
    void changingTheAccountOrPayloadCannotConsumeOrRefundAnotherSource() {
        var original = new OreProcessingEnergyTransactions();
        var replacement = new OreProcessingEnergyTransactions();
        UUID transaction = UUID.randomUUID();
        BigNumber available = BigNumber.valueOf(20);
        assertNotEquals(original.identity(), replacement.identity());
        assertTrue(original.apply(available, original.identity(), transaction, BigNumber.valueOf(7), Action.DEBIT).accepted());
        for (Action action : Action.values()) {
            assertFalse(replacement.apply(available, original.identity(), transaction, BigNumber.valueOf(7), action).accepted());
            assertFalse(original.apply(available, replacement.identity(), transaction, BigNumber.valueOf(7), action).accepted());
            assertFalse(original.apply(available, original.identity(), transaction, BigNumber.valueOf(8), action).accepted());
        }
        assertNull(replacement.receipt(transaction));
        assertAmount(BigNumber.valueOf(20), available);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "1e100000000000"})
    void hugeEnergyAndAbsorptionSurviveBinaryReloadAndKeepTheOriginalAccount(String encoded) throws Exception {
        var original = new OreProcessingEnergyTransactions();
        BigNumber available = BigNumber.scientific("3", "100000000000");
        BigNumber amount = encoded.equals("1") ? BigNumber.valueOf(1)
                : BigNumber.scientific("1", "100000000000");
        UUID transaction = UUID.randomUUID();
        var debited = original.apply(available, original.identity(), transaction, amount, Action.DEBIT);
        assertTrue(debited.accepted());
        var restored = roundTrip(original);
        assertEquals(original.identity(), restored.identity());
        assertEquals(original.receipt(transaction), restored.receipt(transaction));
        var repeated = restored.apply(debited.remaining(), original.identity(), transaction, amount, Action.DEBIT);
        assertTrue(repeated.accepted());
        assertFalse(repeated.changed());
        assertAmount(debited.remaining(), repeated.remaining());
        var completed = restored.apply(repeated.remaining(), original.identity(), transaction, amount, Action.COMPLETE);
        assertTrue(completed.accepted());
        assertTrue(completed.changed());
        assertEquals(State.COMPLETED, restored.receipt(transaction).state());
        assertFalse(restored.apply(completed.remaining(), original.identity(), transaction, amount, Action.REFUND).accepted());
    }

    @ParameterizedTest
    @ValueSource(strings = {"version", "account", "journal", "empty", "extra", "type", "resource", "amount"})
    void malformedAccountsRemainUnchangedOnSaveAndRejectAllTransactions(String fault) throws Exception {
        var original = new OreProcessingEnergyTransactions();
        UUID transaction = UUID.randomUUID();
        original.apply(BigNumber.valueOf(20), original.identity(), transaction, BigNumber.valueOf(7), Action.DEBIT);
        CompoundTag owner = new CompoundTag();
        original.write(owner);
        CompoundTag account = owner.getCompound(OreProcessingEnergyTransactions.NBT_KEY);
        switch (fault) {
            case "version" -> account.putInt("version", 2);
            case "account" -> account.putString("account", original.identity().toString());
            case "journal" -> account.put("journal", new CompoundTag());
            case "empty" -> owner.put(OreProcessingEnergyTransactions.NBT_KEY, new CompoundTag());
            case "extra" -> account.putBoolean("unknown", true);
            case "type" -> owner.put(OreProcessingEnergyTransactions.NBT_KEY, StringTag.valueOf("unknown format"));
            case "resource" -> account.getCompound("journal").getList("receipts", Tag.TAG_COMPOUND)
                    .getCompound(0).putString("input", "minecraft:iron_ore");
            case "amount" -> account.getCompound("journal").getList("receipts", Tag.TAG_COMPOUND)
                    .getCompound(0).getCompound("amount").putBoolean("unexpected", true);
            default -> throw new AssertionError(fault);
        }
        var restored = OreProcessingEnergyTransactions.read(binary(owner));
        assertNull(restored.identity());
        assertNull(restored.receipt(transaction));
        for (Action action : Action.values()) {
            var rejected = restored.apply(BigNumber.valueOf(13), original.identity(), transaction, BigNumber.valueOf(7), action);
            assertFalse(rejected.accepted());
            assertFalse(rejected.changed());
            assertAmount(BigNumber.valueOf(13), rejected.remaining());
        }
        CompoundTag saved = new CompoundTag();
        restored.write(saved);
        assertEquals(owner, saved);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "21"})
    void invalidOrUnaffordableAmountsCreateNoReceipt(String encoded) {
        var account = new OreProcessingEnergyTransactions();
        UUID transaction = UUID.randomUUID();
        var result = account.apply(BigNumber.valueOf(20), account.identity(), transaction, new BigNumber(encoded), Action.DEBIT);
        assertFalse(result.accepted());
        assertFalse(result.changed());
        assertNull(account.receipt(transaction));
        assertAmount(BigNumber.valueOf(20), result.remaining());
    }

    @Test
    void emptyLegacyDataCreatesADurableAccountAndReturnedBalancesCannotMutateIt() throws Exception {
        var account = OreProcessingEnergyTransactions.read(new CompoundTag());
        var restored = roundTrip(account);
        assertEquals(account.identity(), restored.identity());
        UUID transaction = UUID.randomUUID();
        var debited = restored.apply(BigNumber.valueOf(20), restored.identity(), transaction, BigNumber.valueOf(7), Action.DEBIT);
        debited.remaining().add(BigNumber.valueOf(999));
        assertAmount(BigNumber.valueOf(13), debited.remaining());
        assertFalse(restored.apply(null, restored.identity(), transaction, BigNumber.valueOf(7), Action.DEBIT).accepted());
        assertFalse(restored.apply(BigNumber.valueOf(-1), restored.identity(), transaction, BigNumber.valueOf(7), Action.DEBIT).accepted());
        assertFalse(restored.apply(BigNumber.valueOf(20), null, transaction, BigNumber.valueOf(7), Action.DEBIT).accepted());
    }

    @Test
    void fractionalEnergyCanBeSplitAcrossSourcesAndRefundedAfterReload() throws Exception {
        var account = new OreProcessingEnergyTransactions();
        UUID identity = account.identity();
        UUID transaction = UUID.randomUUID();
        BigNumber half = new BigNumber(0.5);
        var debited = account.apply(half, identity, transaction, half, Action.DEBIT);
        assertTrue(debited.accepted());
        assertAmount(BigNumber.valueOf(0), debited.remaining());
        var restored = roundTrip(account);
        assertEquals(account.receipt(transaction), restored.receipt(transaction));
        var refunded = restored.apply(debited.remaining(), identity, transaction, half, Action.REFUND);
        assertTrue(refunded.accepted());
        assertAmount(half, refunded.remaining());
    }

    private static OreProcessingEnergyTransactions roundTrip(OreProcessingEnergyTransactions account) throws Exception {
        CompoundTag saved = new CompoundTag();
        account.write(saved);
        return OreProcessingEnergyTransactions.read(binary(saved));
    }

    private static CompoundTag binary(CompoundTag tag) throws Exception {
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(tag, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    private static void assertAmount(BigNumber expected, BigNumber actual) {
        assertEquals(0, expected.compareTo(actual));
    }
}
