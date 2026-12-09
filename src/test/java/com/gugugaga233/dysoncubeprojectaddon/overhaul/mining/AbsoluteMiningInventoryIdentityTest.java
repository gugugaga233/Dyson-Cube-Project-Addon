package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Action;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.State;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class AbsoluteMiningInventoryIdentityTest {
    private static final String IDENTITY_KEY = "processingInputIdentity";
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ore");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ore");
    private static final ResourceLocation WATER = ResourceLocation.parse("minecraft:water");

    @Test
    void unsupportedInputsHaveNoDefaultIdentity() {
        OreProcessingInputInventory input = new OreProcessingInputInventory() {
            @Override
            public List<AbsoluteMiningInventory.ExactEntry> itemEntries() { return List.of(); }

            @Override
            public BigNumber getItemAmount(ResourceLocation id) { return new BigNumber(0); }

            @Override
            public BigNumber extractItemExact(ResourceLocation id, BigNumber maximum, boolean simulate) {
                return new BigNumber(0);
            }

            @Override
            public boolean restoreItems(Map<ResourceLocation, BigNumber> amounts) { return false; }
        };

        assertNull(input.processingInputIdentity());
    }

    @Test
    void distinctInventoriesKeepTheirOwnIdentityWithoutAnyStock() {
        AbsoluteMiningInventory original = new AbsoluteMiningInventory();
        UUID identity = original.processingInputIdentity();

        assertNotNull(identity);
        assertEquals(identity, original.processingInputIdentity());
        assertEquals(identity, original.save().getUUID(IDENTITY_KEY));
        assertNotEquals(identity, new AbsoluteMiningInventory().processingInputIdentity());
        AbsoluteMiningInventory restored = new AbsoluteMiningInventory();
        restored.load(roundTrip(original.save()));
        assertEquals(identity, restored.processingInputIdentity());
    }

    @Test
    void binaryReloadKeepsIdentityAndIdempotentRefundWithoutOverwritingNewStock() {
        AbsoluteMiningInventory original = stockedInventory();
        UUID identity = original.processingInputIdentity();
        UUID transaction = UUID.randomUUID();
        assertTrue(original.applyProcessingInput(transaction, IRON, BigNumber.valueOf(7), Action.DEBIT));
        AbsoluteMiningInventory restored = new AbsoluteMiningInventory();
        restored.load(roundTrip(original.save()));

        assertEquals(identity, restored.processingInputIdentity());
        assertEquals(State.DEBITED, restored.processingInputReceipt(transaction).state());
        assertTrue(restored.applyProcessingInput(transaction, IRON, BigNumber.valueOf(7), Action.DEBIT));
        assertAmount(13, restored.getItemAmount(IRON));
        restored.addItem(new ItemStack(Items.IRON_ORE), BigNumber.valueOf(5));
        restored.addItem(new ItemStack(Items.GOLD_ORE), BigNumber.valueOf(9));
        assertTrue(restored.applyProcessingInput(transaction, IRON, BigNumber.valueOf(7), Action.REFUND));
        AbsoluteMiningInventory reloaded = new AbsoluteMiningInventory();
        reloaded.load(roundTrip(restored.save()));

        assertEquals(identity, reloaded.processingInputIdentity());
        assertTrue(reloaded.applyProcessingInput(transaction, IRON, BigNumber.valueOf(7), Action.REFUND));
        assertFalse(reloaded.applyProcessingInput(transaction, IRON, BigNumber.valueOf(7), Action.DEBIT));
        assertEquals(State.REFUNDED, reloaded.processingInputReceipt(transaction).state());
        assertAmount(25, reloaded.getItemAmount(IRON));
        assertAmount(9, reloaded.getItemAmount(GOLD));
        assertAmount(1000, reloaded.getFluidAmount(WATER));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void legacyInventoryWithoutIdentityMigratesOnceWhenSaved(boolean legacyLoader) {
        CompoundTag legacy = stockedInventory().save();
        legacy.remove(IDENTITY_KEY);
        legacy.remove("processingInputTransactions");
        AbsoluteMiningInventory migrated = new AbsoluteMiningInventory();
        if (legacyLoader) migrated.loadLegacyBigNumber(roundTrip(legacy));
        else migrated.load(roundTrip(legacy));
        UUID identity = migrated.processingInputIdentity();

        assertNotNull(identity);
        assertFalse(legacy.contains(IDENTITY_KEY));
        assertAmount(20, migrated.getItemAmount(IRON));
        assertAmount(1000, migrated.getFluidAmount(WATER));
        UUID transaction = UUID.randomUUID();
        assertTrue(migrated.applyProcessingInput(transaction, IRON, BigNumber.valueOf(7), Action.DEBIT));
        for (int reload = 0; reload < 2; reload++) {
            CompoundTag saved = roundTrip(migrated.save());
            assertEquals(identity, saved.getUUID(IDENTITY_KEY));
            migrated = new AbsoluteMiningInventory();
            migrated.load(saved);
            assertEquals(identity, migrated.processingInputIdentity());
            assertTrue(migrated.applyProcessingInput(transaction, IRON, BigNumber.valueOf(7), Action.DEBIT));
            assertAmount(13, migrated.getItemAmount(IRON));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"string", "int", "short_array", "long_array", "compound", "list"})
    void malformedIdentitySurvivesOrdinaryTransfersAndTwoBinaryReloads(String fault) {
        AbsoluteMiningInventory original = stockedInventory();
        UUID transaction = UUID.randomUUID();
        assertTrue(original.applyProcessingInput(transaction, IRON, BigNumber.valueOf(7), Action.DEBIT));
        CompoundTag saved = original.save();
        switch (fault) {
            case "string" -> saved.putString(IDENTITY_KEY, UUID.randomUUID().toString());
            case "int" -> saved.putInt(IDENTITY_KEY, 7);
            case "short_array" -> saved.putIntArray(IDENTITY_KEY, new int[]{1, 2, 3});
            case "long_array" -> saved.putLongArray(IDENTITY_KEY, new long[]{1, 2, 3, 4});
            case "compound" -> saved.put(IDENTITY_KEY, new CompoundTag());
            case "list" -> saved.put(IDENTITY_KEY, new ListTag());
            default -> throw new AssertionError(fault);
        }
        Tag unreadableIdentity = saved.get(IDENTITY_KEY).copy();
        CompoundTag receipts = saved.getCompound("processingInputTransactions").copy();
        for (int reload = 0; reload < 2; reload++) {
            AbsoluteMiningInventory restored = new AbsoluteMiningInventory();
            restored.load(roundTrip(saved));
            assertNull(restored.processingInputIdentity());
            assertNull(restored.processingInputReceipt(transaction));
            assertFalse(restored.applyProcessingInput(transaction, IRON, BigNumber.valueOf(7), Action.REFUND));
            assertFalse(restored.applyProcessingInput(transaction, IRON, BigNumber.valueOf(7), Action.COMPLETE));
            assertFalse(restored.applyProcessingInput(UUID.randomUUID(), IRON, BigNumber.valueOf(1), Action.DEBIT));
            assertAmount(13 - reload, restored.getItemAmount(IRON));
            assertAmount(1000 - 10L * reload, restored.getFluidAmount(WATER));
            restored.addItem(new ItemStack(Items.GOLD_ORE), BigNumber.valueOf(9));
            assertAmount(1, restored.extractItemExact(IRON, BigNumber.valueOf(1), false));
            assertAmount(10, restored.extractFluidExact(WATER, BigNumber.valueOf(10), false));
            saved = roundTrip(restored.save());
            assertEquals(unreadableIdentity, saved.get(IDENTITY_KEY));
            assertEquals(receipts, saved.getCompound("processingInputTransactions"));
            assertAmount(9L * (reload + 1), restored.getItemAmount(GOLD));
        }
    }

    @Test
    void malformedJournalCannotAdvertiseAnOtherwiseValidIdentity() {
        AbsoluteMiningInventory original = stockedInventory();
        UUID identity = original.processingInputIdentity();
        CompoundTag saved = original.save();
        saved.put("processingInputTransactions", new CompoundTag());
        AbsoluteMiningInventory restored = new AbsoluteMiningInventory();
        restored.load(roundTrip(saved));

        assertNull(restored.processingInputIdentity());
        assertFalse(restored.applyProcessingInput(UUID.randomUUID(), IRON, BigNumber.valueOf(1), Action.DEBIT));
        assertAmount(20, restored.getItemAmount(IRON));
        assertAmount(1000, restored.getFluidAmount(WATER));
        assertEquals(identity, restored.save().getUUID(IDENTITY_KEY));
        assertEquals(saved, restored.save());
    }

    @Test
    void loadingValidIdentityAfterInvalidDataRestoresTheAuthoritativeAccount() {
        AbsoluteMiningInventory inventory = stockedInventory();
        CompoundTag valid = inventory.save();
        UUID identity = inventory.processingInputIdentity();
        CompoundTag invalid = valid.copy();
        invalid.putString(IDENTITY_KEY, "unreadable");
        inventory.load(roundTrip(invalid));
        assertNull(inventory.processingInputIdentity());

        inventory.load(roundTrip(valid));

        assertEquals(identity, inventory.processingInputIdentity());
        assertTrue(inventory.applyProcessingInput(UUID.randomUUID(), IRON, BigNumber.valueOf(1), Action.DEBIT));
        assertAmount(19, inventory.getItemAmount(IRON));
    }

    private static AbsoluteMiningInventory stockedInventory() {
        AbsoluteMiningInventory inventory = new AbsoluteMiningInventory();
        inventory.addItem(new ItemStack(Items.IRON_ORE), BigNumber.valueOf(20));
        inventory.addFluid(new FluidStack(Fluids.WATER, 1000), BigNumber.valueOf(1000));
        return inventory;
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
