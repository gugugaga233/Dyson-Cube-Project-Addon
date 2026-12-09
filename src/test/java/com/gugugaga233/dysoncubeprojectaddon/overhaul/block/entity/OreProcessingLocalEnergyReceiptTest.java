package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyTransactions;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Action;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.State;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingLocalEnergyReceiptTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void receiptsAndBalanceReloadTogetherAndRefundPreservesUnrelatedCharging(boolean port) {
        var original = new Account(port);
        original.receive(BigNumber.valueOf(100));
        UUID identity = original.identity();
        UUID transaction = UUID.randomUUID();
        assertTrue(original.apply(identity, transaction, BigNumber.valueOf(30), Action.DEBIT));
        original.receive(BigNumber.valueOf(20));
        var restored = new Account(port);
        restored.load(original.save());
        assertEquals(identity, restored.identity());
        assertTrue(restored.apply(identity, transaction, BigNumber.valueOf(30), Action.DEBIT));
        assertAmount(BigNumber.valueOf(90), restored.balance());
        assertTrue(restored.apply(identity, transaction, BigNumber.valueOf(30), Action.REFUND));
        assertTrue(restored.apply(identity, transaction, BigNumber.valueOf(30), Action.REFUND));
        assertAmount(BigNumber.valueOf(120), restored.balance());
        assertFalse(restored.apply(identity, transaction, BigNumber.valueOf(30), Action.COMPLETE));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void replacingTheBlockAtTheSamePositionDoesNotInheritOldRefunds(boolean port) {
        var original = new Account(port);
        var replacement = new Account(port);
        original.receive(BigNumber.valueOf(100));
        replacement.receive(BigNumber.valueOf(200));
        UUID transaction = UUID.randomUUID();
        assertTrue(original.apply(original.identity(), transaction, BigNumber.valueOf(30), Action.DEBIT));
        assertNotEquals(original.identity(), replacement.identity());
        for (Action action : Action.values()) {
            assertFalse(replacement.apply(original.identity(), transaction, BigNumber.valueOf(30), action));
        }
        assertAmount(BigNumber.valueOf(200), replacement.balance());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void saveNotificationRetryAfterReloadDoesNotApplyASecondDebit(boolean port) {
        var original = new Account(port);
        original.receive(BigNumber.valueOf(100));
        UUID transaction = UUID.randomUUID();
        UUID identity = original.identity();
        original.fail(true);
        assertThrows(IllegalStateException.class, () -> original.apply(identity, transaction, BigNumber.valueOf(30), Action.DEBIT));
        assertAmount(BigNumber.valueOf(70), original.balance());
        var restored = new Account(port);
        restored.load(original.save());
        int before = restored.notifications();
        assertTrue(restored.apply(identity, transaction, BigNumber.valueOf(30), Action.DEBIT));
        assertEquals(before + 1, restored.notifications());
        assertAmount(BigNumber.valueOf(70), restored.balance());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void hugeAbsorbedPaymentsDoNotRequireAVisibleBalanceChange(boolean port) {
        var account = new Account(port);
        BigNumber huge = BigNumber.scientific("3", "100000000000");
        account.receive(huge);
        UUID transaction = UUID.randomUUID();
        UUID identity = account.identity();
        assertTrue(account.apply(identity, transaction, BigNumber.valueOf(1), Action.DEBIT));
        assertTrue(account.apply(identity, transaction, BigNumber.valueOf(1), Action.COMPLETE));
        assertFalse(account.apply(identity, transaction, BigNumber.valueOf(1), Action.REFUND));
        assertAmount(huge, account.balance());
        var restored = new Account(port);
        restored.load(account.save());
        assertEquals(State.COMPLETED, port
                ? restored.port.processingEnergyReceipt(identity, transaction).state()
                : restored.hub.localProcessingEnergyReceipt(identity, transaction).state());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void badReceiptMetadataIsRetainedWhileOrdinaryEnergyRemainsUsable(boolean port) {
        var original = new Account(port);
        original.receive(BigNumber.valueOf(100));
        CompoundTag saved = original.save();
        saved.put(OreProcessingEnergyTransactions.NBT_KEY, StringTag.valueOf("invalid account"));
        var restored = new Account(port);
        restored.load(saved);
        assertNull(restored.identity());
        assertFalse(restored.apply(original.identity(), UUID.randomUUID(), BigNumber.valueOf(30), Action.DEBIT));
        restored.receive(BigNumber.valueOf(20));
        assertAmount(BigNumber.valueOf(120), restored.balance());
        assertEquals(saved.get(OreProcessingEnergyTransactions.NBT_KEY), restored.save().get(OreProcessingEnergyTransactions.NBT_KEY));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aCorruptEnergyBalanceIsPreservedAndCannotAuthorizeSettlement(boolean port) {
        var original = new Account(port);
        original.receive(BigNumber.valueOf(100));
        UUID transaction = UUID.randomUUID();
        UUID identity = original.identity();
        assertTrue(original.apply(identity, transaction, BigNumber.valueOf(30), Action.DEBIT));
        CompoundTag saved = original.save();
        saved.getCompound("energy").putString("coefficient", "broken");
        var restored = new Account(port);
        restored.load(saved);
        assertNull(restored.identity());
        for (Action action : Action.values()) assertFalse(restored.apply(identity, transaction, BigNumber.valueOf(30), action));
        assertEquals(saved.get("energy"), restored.save().get("energy"));
        assertEquals(saved.get(OreProcessingEnergyTransactions.NBT_KEY), restored.save().get(OreProcessingEnergyTransactions.NBT_KEY));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void missingEnergyWithExistingReceiptsRemainsUnavailableAndAbsentOnSave(boolean port) {
        var original = new Account(port);
        original.receive(BigNumber.valueOf(100));
        UUID transaction = UUID.randomUUID();
        UUID identity = original.identity();
        assertTrue(original.apply(identity, transaction, BigNumber.valueOf(30), Action.DEBIT));
        CompoundTag saved = original.save();
        saved.remove("energy");

        var restored = new Account(port);
        restored.load(saved);

        assertNull(restored.identity());
        for (Action action : Action.values()) assertFalse(restored.apply(identity, transaction, BigNumber.valueOf(30), action));
        assertFalse(port ? restored.port.getBigEnergyStorage().canReceive() : restored.hub.getBigEnergyStorage().canReceive());
        CompoundTag roundTrip = restored.save();
        assertFalse(roundTrip.contains("energy"));
        assertEquals(saved.get(OreProcessingEnergyTransactions.NBT_KEY), roundTrip.get(OreProcessingEnergyTransactions.NBT_KEY));
        roundTrip.put("energy", BigNumber.valueOf(1).toTag());
        if (port) restored.port.saveAdditional(roundTrip, null);
        else restored.hub.saveAdditional(roundTrip, null);
        assertFalse(roundTrip.contains("energy"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void missingEnergyWithoutTransactionStateRetainsLegacyZeroDefault(boolean port) {
        var restored = new Account(port);
        CompoundTag legacy = new CompoundTag();
        restored.load(legacy);
        assertNotNull(restored.identity());
        assertTrue(port ? restored.port.getBigEnergyStorage().canReceive() : restored.hub.getBigEnergyStorage().canReceive());
        assertFalse(restored.apply(restored.identity(), UUID.randomUUID(), BigNumber.valueOf(1), Action.DEBIT));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aRemovedSourceCannotAcceptARefundThroughAnOldReference(boolean port) {
        var original = new Account(port);
        original.receive(BigNumber.valueOf(100));
        UUID transaction = UUID.randomUUID();
        UUID identity = original.identity();
        assertTrue(original.apply(identity, transaction, BigNumber.valueOf(30), Action.DEBIT));
        if (port) original.port.setRemoved();
        else original.hub.setRemoved();
        assertFalse(original.apply(identity, transaction, BigNumber.valueOf(30), Action.REFUND));
        assertAmount(BigNumber.valueOf(70), original.balance());
    }

    private static void assertAmount(BigNumber expected, BigNumber actual) {
        assertEquals(0, expected.compareTo(actual));
    }

    private static final class Account {
        private final TestHub hub;
        private final TestPort port;

        private Account(boolean usePort) {
            hub = usePort ? null : new TestHub();
            port = usePort ? new TestPort() : null;
        }

        private UUID identity() { return port == null ? hub.localProcessingEnergyAccountId() : port.processingEnergyAccountId(); }
        private BigNumber balance() { return port == null ? hub.getLocalUpgradeEnergy() : port.getStoredEnergy(); }
        private void receive(BigNumber amount) {
            if (port == null) hub.getBigEnergyStorage().receiveEnergy(amount, false);
            else port.getBigEnergyStorage().receiveEnergy(amount, false);
        }
        private boolean apply(UUID identity, UUID transaction, BigNumber amount, Action action) {
            return port == null ? hub.applyLocalProcessingEnergy(identity, transaction, amount, action)
                    : port.applyProcessingEnergy(identity, transaction, amount, action);
        }
        private CompoundTag save() {
            var saved = new CompoundTag();
            if (port == null) hub.saveAdditional(saved, null);
            else port.saveAdditional(saved, null);
            return saved;
        }
        private void load(CompoundTag saved) {
            if (port == null) hub.loadAdditional(saved, null);
            else port.loadAdditional(saved, null);
        }
        private void fail(boolean value) {
            if (port == null) hub.fail = value;
            else port.fail = value;
        }
        private int notifications() { return port == null ? hub.notifications : port.notifications; }
    }

    private static final class TestHub extends CosmicMiningHubBlockEntity {
        private boolean fail;
        private int notifications;

        private TestHub() { super(BlockEntityType.FURNACE, BlockPos.ZERO, Blocks.FURNACE.defaultBlockState()); }
        @Override public boolean isActiveHub() { return true; }
        @Override public void setChanged() {
            if (fail) throw new IllegalStateException("injected notification failure");
            notifications++;
        }
    }

    private static final class TestPort extends LaserEnergyInputPortBlockEntity {
        private boolean fail;
        private int notifications;

        private TestPort() { super(BlockEntityType.FURNACE, BlockPos.ZERO, Blocks.FURNACE.defaultBlockState()); }
        @Override public void setChanged() {
            if (fail) throw new IllegalStateException("injected notification failure");
            notifications++;
        }
    }
}
