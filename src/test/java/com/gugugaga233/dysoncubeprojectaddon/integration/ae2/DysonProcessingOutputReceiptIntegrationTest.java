package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingOutputTransactions.State;
import com.gugugaga233.dysoncubeprojectaddon.testsupport.TestRuntimeRegistrationContext;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Uses real registered Dyson cells and persistent output receipts")
class DysonProcessingOutputReceiptIntegrationTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TestRuntimeRegistrationContext.ensureInitializedFor(DysonProcessingOutputReceiptIntegrationTest.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void realCellReloadDoesNotDuplicateOutputAndLegacyReceiptPruningCannotRemoveIt(boolean bulk) throws Exception {
        ItemStack stack = stack(bulk);
        UUID transaction = UUID.randomUUID();
        DysonStorageCellInventory cell = inventory(stack, bulk, null);
        BigNumber amount = BigNumber.scientific("1", "100000000000");
        assertTrue(cell.applyProcessingOutput(transaction, IRON, amount, false));
        cell.retainAppliedTransactions(Set.of());
        ItemStack restored = reload(stack);
        cell = inventory(restored, bulk, null);
        assertNotNull(cell.processingOutputReceipt(transaction));
        assertTrue(cell.applyProcessingOutput(transaction, IRON, amount, false));
        assertEquals(0, amount.compareTo(cell.getExactAmount(IRON)));
        assertTrue(cell.applyProcessingOutput(transaction, IRON, amount, true));
        cell = inventory(reload(restored), bulk, null);
        assertTrue(cell.applyProcessingOutput(transaction, IRON, amount, true));
        assertTrue(cell.applyProcessingOutput(transaction, IRON, amount, false));
        assertEquals(State.COMPLETED, cell.processingOutputReceipt(transaction).state());
        assertEquals(0, amount.compareTo(cell.getExactAmount(IRON)));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void absorbedCreditIsAcceptedAndTheIndependentReceiptStillPreventsReplay(boolean bulk) {
        DysonStorageCellInventory cell = inventory(stack(bulk), bulk, null);
        BigNumber huge = BigNumber.scientific("1", "100000000000");
        cell.insertExact(IRON, huge, false);
        UUID transaction = UUID.randomUUID();
        assertTrue(cell.applyProcessingOutput(transaction, IRON, BigNumber.valueOf(1), false));
        assertEquals(0, huge.compareTo(cell.getExactAmount(IRON)));
        assertFalse(cell.applyProcessingOutput(transaction, IRON, BigNumber.valueOf(2), false));
        assertTrue(cell.applyProcessingOutput(transaction, IRON, BigNumber.valueOf(1), true));
        assertEquals(0, huge.compareTo(cell.getExactAmount(IRON)));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void notificationFailureCanBeRetriedThroughANewViewAfterBinaryReload(boolean completing) throws Exception {
        ItemStack stack = stack(false);
        UUID transaction = UUID.randomUUID();
        if (completing) assertTrue(inventory(stack, false, null).applyProcessingOutput(
                transaction, IRON, BigNumber.valueOf(7), false));
        var broken = inventory(stack, false, () -> { throw new IllegalStateException("dirty notification failed"); });
        assertThrows(IllegalStateException.class, () -> broken.applyProcessingOutput(
                transaction, IRON, BigNumber.valueOf(7), completing));
        ItemStack restored = reload(stack);
        AtomicInteger notifications = new AtomicInteger();
        var retried = inventory(restored, false, notifications::incrementAndGet);
        assertTrue(retried.applyProcessingOutput(transaction, IRON, BigNumber.valueOf(7), completing));
        assertEquals(1, notifications.get());
        assertEquals(7L, retried.getExactAmount(IRON).getEnergyStoredLong());
        assertEquals(completing ? State.COMPLETED : State.APPLIED,
                retried.processingOutputReceipt(transaction).state());
        assertFalse(restored.get(DCPAttachments.DYSON_AE_CELL_CONTENTS.get())
                .contains("processingInputNotificationPending"));
    }

    @Test
    void malformedOutputReceiptsKeepTheOriginalComponentInsteadOfRewritingAnEmptyJournal() throws Exception {
        ItemStack stack = stack(false);
        var cell = inventory(stack, false, null);
        cell.insertExact(IRON, BigNumber.valueOf(20), false);
        var type = DCPAttachments.DYSON_AE_CELL_CONTENTS.get();
        CompoundTag corrupted = stack.get(type).copy();
        corrupted.put("processingOutputTransactions", new CompoundTag());
        stack.set(type, corrupted);
        cell = inventory(stack, false, null);
        assertTrue(cell.isQuarantined());
        assertFalse(cell.applyProcessingOutput(UUID.randomUUID(), IRON, BigNumber.valueOf(7), false));
        cell.persist();
        assertEquals(corrupted, stack.get(type));
        ItemStack restored = reload(stack);
        assertTrue(inventory(restored, false, null).isQuarantined());
        assertEquals(corrupted, restored.get(type));
    }

    private static ItemStack stack(boolean bulk) {
        return new ItemStack(bulk ? AE2Integration.DYSON_STORAGE_CELL.get()
                : AE2Integration.DYSON_EXACT_STORAGE_CELL.get());
    }

    private static DysonStorageCellInventory inventory(ItemStack stack, boolean bulk, Runnable changed) {
        return new DysonStorageCellInventory(stack, changed == null ? null : changed::run,
                DysonStorageCellInventory.Kind.ITEM, bulk);
    }

    private static ItemStack reload(ItemStack stack) throws Exception {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var bytes = new ByteArrayOutputStream();
        NbtIo.write((CompoundTag) stack.save(provider), new DataOutputStream(bytes));
        CompoundTag root = NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        return ItemStack.parse(provider, root).orElseThrow();
    }
}
