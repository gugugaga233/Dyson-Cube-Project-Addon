package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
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
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Uses registered Dyson cells and their authoritative persistent components")
class DysonOreProcessingInputIdentityTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ore");

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TestRuntimeRegistrationContext.ensureInitializedFor(DysonOreProcessingInputIdentityTest.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void identityMatchesBatchAccountAcrossItemStackBinaryReloadAndRefund(boolean bulk) {
        ItemStack stack = cellStack(bulk);
        AtomicInteger saves = new AtomicInteger();
        DysonStorageCellInventory inventory = new DysonStorageCellInventory(stack, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, bulk);
        DysonOreProcessingCellInput input = new DysonOreProcessingCellInput(inventory);
        inventory.insertExact(IRON, BigNumber.valueOf(20), false);
        int savesBeforeIdentity = saves.get();
        UUID identity = input.processingInputIdentity();

        assertNotNull(identity);
        assertEquals(inventory.batchIdentity(), identity);
        assertEquals(identity, stack.get(DCPAttachments.DYSON_AE_CELL_CONTENTS.get()).getUUID("batchIdentity"));
        assertEquals(savesBeforeIdentity + 1, saves.get());
        assertEquals(identity, input.processingInputIdentity());
        assertEquals(savesBeforeIdentity + 1, saves.get());
        assertEquals(identity, new DysonOreProcessingCellInput(inventory(stack, bulk)).processingInputIdentity());
        UUID transaction = UUID.randomUUID();
        assertTrue(input.applyProcessingInput(transaction, IRON, BigNumber.valueOf(7), Action.DEBIT));
        ItemStack restoredStack = reloadStack(stack);
        DysonOreProcessingCellInput restored = new DysonOreProcessingCellInput(inventory(restoredStack, bulk));

        assertEquals(identity, restored.processingInputIdentity());
        assertEquals(State.DEBITED, restored.processingInputReceipt(transaction).state());
        assertTrue(restored.applyProcessingInput(transaction, IRON, BigNumber.valueOf(7), Action.DEBIT));
        assertEquals(13L, restored.getItemAmount(IRON).getEnergyStoredLong());
        assertTrue(restored.applyProcessingInput(transaction, IRON, BigNumber.valueOf(7), Action.REFUND));
        DysonOreProcessingCellInput reloaded = new DysonOreProcessingCellInput(inventory(reloadStack(restoredStack), bulk));
        assertEquals(identity, reloaded.processingInputIdentity());
        assertTrue(reloaded.applyProcessingInput(transaction, IRON, BigNumber.valueOf(7), Action.REFUND));
        assertEquals(20L, reloaded.getItemAmount(IRON).getEnergyStoredLong());
        assertEquals(State.REFUNDED, reloaded.processingInputReceipt(transaction).state());
        assertNotEquals(identity, new DysonOreProcessingCellInput(inventory(cellStack(bulk), bulk))
                .processingInputIdentity());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void summaryAndQuarantinedCellsNeverAdvertiseAnIdentityOrRewriteTheStack(boolean bulk) {
        for (boolean withIdentity : new boolean[]{false, true}) {
            for (String fault : new String[]{"summary", "journal", "entries", "notification"}) {
                ItemStack stack = cellStack(bulk);
                DysonStorageCellInventory original = inventory(stack, bulk);
                original.insertExact(IRON, BigNumber.valueOf(20), false);
                if (withIdentity) original.batchIdentity();
                var contentsType = DCPAttachments.DYSON_AE_CELL_CONTENTS.get();
                CompoundTag contents = stack.get(contentsType).copy();
                switch (fault) {
                    case "summary" -> contents.putBoolean("networkSummary", true);
                    case "journal" -> contents.put("processingInputTransactions", new CompoundTag());
                    case "entries" -> contents.putString("entries", "unreadable");
                    case "notification" -> contents.putBoolean("processingInputNotificationPending", false);
                    default -> throw new AssertionError(fault);
                }
                stack.set(contentsType, contents);
                AtomicInteger saves = new AtomicInteger();
                DysonStorageCellInventory unreadable = new DysonStorageCellInventory(stack, saves::incrementAndGet,
                        DysonStorageCellInventory.Kind.ITEM, bulk);
                DysonOreProcessingCellInput input = new DysonOreProcessingCellInput(unreadable);

                assertTrue(unreadable.isNetworkSummary() || unreadable.isQuarantined());
                assertNull(input.processingInputIdentity());
                assertNull(input.processingInputIdentity());
                assertEquals(0, saves.get());
                assertEquals(contents, stack.get(contentsType));
                ItemStack restored = reloadStack(stack);
                assertNull(new DysonOreProcessingCellInput(inventory(restored, bulk)).processingInputIdentity());
                assertEquals(contents, restored.get(contentsType));
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void identityChecksRefreshWhenAnAlreadyBoundCellBecomesUnreadable(boolean bulk) {
        ItemStack stack = cellStack(bulk);
        DysonOreProcessingCellInput input = new DysonOreProcessingCellInput(inventory(stack, bulk));
        assertNotNull(input.processingInputIdentity());
        var contentsType = DCPAttachments.DYSON_AE_CELL_CONTENTS.get();
        CompoundTag contents = stack.get(contentsType).copy();
        contents.put("processingInputTransactions", new CompoundTag());
        stack.set(contentsType, contents);

        assertNull(input.processingInputIdentity());
        assertEquals(contents, stack.get(contentsType));
    }

    @ParameterizedTest
    @ValueSource(strings = {"string", "short_array", "long_array", "compound"})
    void malformedBatchIdentityCannotBecomeANewUsableProcessingAccount(String fault) {
        for (boolean bulk : new boolean[]{false, true}) {
            ItemStack stack = cellStack(bulk);
            DysonStorageCellInventory original = inventory(stack, bulk);
            original.insertExact(IRON, BigNumber.valueOf(20), false);
            var contentsType = DCPAttachments.DYSON_AE_CELL_CONTENTS.get();
            CompoundTag contents = stack.get(contentsType).copy();
            switch (fault) {
                case "string" -> contents.putString("batchIdentity", UUID.randomUUID().toString());
                case "short_array" -> contents.putIntArray("batchIdentity", new int[]{1, 2, 3});
                case "long_array" -> contents.putLongArray("batchIdentity", new long[]{1, 2, 3, 4});
                case "compound" -> contents.put("batchIdentity", new CompoundTag());
                default -> throw new AssertionError(fault);
            }
            Tag encodedIdentity = contents.get("batchIdentity").copy();
            stack.set(contentsType, contents);
            DysonOreProcessingCellInput input = new DysonOreProcessingCellInput(inventory(stack, bulk));

            assertNull(input.processingInputIdentity());
            assertEquals(encodedIdentity, stack.get(contentsType).get("batchIdentity"));
            assertEquals(contents, stack.get(contentsType));
            ItemStack restored = reloadStack(stack);
            assertNull(new DysonOreProcessingCellInput(inventory(restored, bulk)).processingInputIdentity());
            assertEquals(contents, restored.get(contentsType));
        }
    }

    private static ItemStack cellStack(boolean bulk) {
        return new ItemStack(bulk ? AE2Integration.DYSON_STORAGE_CELL.get()
                : AE2Integration.DYSON_EXACT_STORAGE_CELL.get());
    }

    private static DysonStorageCellInventory inventory(ItemStack stack, boolean bulk) {
        return new DysonStorageCellInventory(stack, null, DysonStorageCellInventory.Kind.ITEM, bulk);
    }

    private static ItemStack reloadStack(ItemStack stack) {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        try {
            var bytes = new ByteArrayOutputStream();
            NbtIo.write((CompoundTag) stack.save(provider), new DataOutputStream(bytes));
            CompoundTag saved = NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
            return ItemStack.parse(provider, saved).orElseThrow();
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
    }
}
