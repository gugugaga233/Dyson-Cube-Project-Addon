package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.math.BigInteger;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.Test;

class OreProcessingUpgradePersistenceTest {
    @Test
    void purchasedPointsAndAllocatedLevelsRoundTripBeyondLongRange() {
        String purchased = BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.ONE).toString();
        UUID owner = UUID.fromString("89c89122-6b47-4c83-8a19-3e764246393d");
        CompoundTag saved = new CompoundTag();
        saved.putUUID("ownerUuid", owner);
        saved.putString("purchasedReplacementQiPointsBig", purchased);
        saved.putString("parallelUpgradeLevelBig", "4");
        saved.putString("outputUpgradeLevelBig", "3");
        saved.putString("energyUpgradeLevelBig", "2");
        OreProcessingHubBlockEntity original = hub();
        original.loadAdditional(saved, null);
        CompoundTag serialized = new CompoundTag();
        original.saveAdditional(serialized, null);
        OreProcessingHubBlockEntity restored = hub();
        restored.loadAdditional(serialized, null);
        CompoundTag roundTrip = new CompoundTag();
        restored.saveAdditional(roundTrip, null);

        assertEquals(owner, restored.ownerUuid());
        assertEquals(purchased, roundTrip.getString("purchasedReplacementQiPointsBig"));
        assertEquals("4", roundTrip.getString("parallelUpgradeLevelBig"));
        assertEquals("3", roundTrip.getString("outputUpgradeLevelBig"));
        assertEquals("2", roundTrip.getString("energyUpgradeLevelBig"));
    }

    @Test
    void legacyNegativeAndMalformedPurchasesLoadAsZeroWithoutChangingExistingUpgrades() {
        for (String purchase : new String[]{"", "-1", "invalid"}) {
            CompoundTag saved = new CompoundTag();
            if (!purchase.isEmpty()) saved.putString("purchasedReplacementQiPointsBig", purchase);
            saved.putInt("parallelUpgradeLevel", 5);
            OreProcessingHubBlockEntity restored = hub();
            restored.loadAdditional(saved, null);
            CompoundTag serialized = new CompoundTag();
            restored.saveAdditional(serialized, null);

            assertEquals("0", serialized.getString("purchasedReplacementQiPointsBig"));
            assertEquals("5", serialized.getString("parallelUpgradeLevelBig"));
        }
    }

    @Test
    void disconnectedPurchasesCannotChangeThePersistentBudget() {
        CompoundTag saved = new CompoundTag();
        saved.putString("purchasedReplacementQiPointsBig", "7");
        OreProcessingHubBlockEntity restored = hub();
        restored.loadAdditional(saved, null);

        assertFalse(restored.buyReplacementQiPoint(null, "7"));
        assertFalse(restored.applyQiUpgrade("parallel"));
        CompoundTag serialized = new CompoundTag();
        restored.saveAdditional(serialized, null);
        assertEquals("7", serialized.getString("purchasedReplacementQiPointsBig"));
        assertEquals("0", serialized.getString("parallelUpgradeLevelBig"));
    }

    private static OreProcessingHubBlockEntity hub() {
        return new OreProcessingHubBlockEntity(BlockEntityType.FURNACE, BlockPos.ZERO,
                Blocks.FURNACE.defaultBlockState());
    }
}
