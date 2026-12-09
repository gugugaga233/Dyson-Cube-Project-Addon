package com.gugugaga233.dysoncubeprojectaddon.world;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class HubOwnershipSavedDataTest {
    private static final UUID OWNER = UUID.fromString("cd366942-727b-4a93-b763-c3cf9ac7076f");
    private static final BlockPos POSITION = new BlockPos(11, -60, -22);
    private static final String TYPE = "mining";

    @Test
    void sameCoordinatesInAnotherDimensionCannotActivateASecondHub() {
        HubOwnershipSavedData data = new HubOwnershipSavedData();

        assertTrue(data.claim(TYPE, OWNER, Level.OVERWORLD, POSITION));
        assertFalse(data.claim(TYPE, OWNER, Level.NETHER, POSITION));
        assertTrue(data.isActive(TYPE, OWNER, Level.OVERWORLD, POSITION));
        assertFalse(data.isActive(TYPE, OWNER, Level.NETHER, POSITION));
    }

    @Test
    void playersAndHubTypesHaveIndependentActiveInstances() {
        HubOwnershipSavedData data = new HubOwnershipSavedData();
        UUID other = UUID.fromString("4b5fdd4c-566e-4fd5-aab7-b6ec88ed3803");

        assertTrue(data.claim(TYPE, OWNER, Level.OVERWORLD, POSITION));
        assertTrue(data.claim(TYPE, other, Level.NETHER, POSITION));
        assertTrue(data.claim("processing", OWNER, Level.NETHER, POSITION));
    }

    @Test
    void removingSameCoordinatesInAnotherDimensionCannotReleaseActiveHub() {
        HubOwnershipSavedData data = new HubOwnershipSavedData();
        assertTrue(data.claim(TYPE, OWNER, Level.OVERWORLD, POSITION));

        data.release(TYPE, OWNER, Level.NETHER, POSITION);

        assertTrue(data.isActive(TYPE, OWNER, Level.OVERWORLD, POSITION));
        assertFalse(data.claim(TYPE, OWNER, Level.NETHER, POSITION));
    }

    @Test
    void removingActiveHubAllowsBackupInAnotherDimensionToTakeOver() {
        HubOwnershipSavedData data = new HubOwnershipSavedData();
        assertTrue(data.claim(TYPE, OWNER, Level.OVERWORLD, POSITION));

        data.release(TYPE, OWNER, Level.OVERWORLD, POSITION);

        assertTrue(data.claim(TYPE, OWNER, Level.NETHER, POSITION));
        assertFalse(data.claim(TYPE, OWNER, Level.OVERWORLD, POSITION));
    }

    @Test
    void repeatedRemovalDoesNotLeaveTheOldPositionClaimed() {
        HubOwnershipSavedData data = new HubOwnershipSavedData();
        BlockPos replacement = POSITION.east();
        assertTrue(data.claim(TYPE, OWNER, Level.OVERWORLD, POSITION));

        data.release(TYPE, OWNER, Level.OVERWORLD, POSITION);
        data.release(TYPE, OWNER, Level.OVERWORLD, POSITION);

        assertTrue(data.claim(TYPE, OWNER, Level.OVERWORLD, replacement));
        assertFalse(data.isActive(TYPE, OWNER, Level.OVERWORLD, POSITION));
    }

    @Test
    void savedLocationPreservesDimensionAndOwner() {
        HubOwnershipSavedData data = new HubOwnershipSavedData();
        assertTrue(data.claim(TYPE, OWNER, Level.END, POSITION));

        HubOwnershipSavedData restored = HubOwnershipSavedData.load(
                null, data.save(new CompoundTag(), null));

        assertTrue(restored.isActive(TYPE, OWNER, Level.END, POSITION));
        assertFalse(restored.claim(TYPE, OWNER, Level.OVERWORLD, POSITION));
        restored.release(TYPE, OWNER, Level.NETHER, POSITION);
        assertTrue(restored.isActive(TYPE, OWNER, Level.END, POSITION));
    }

    @Test
    void legacyPositionMigratesOnceToTheFirstMatchingLoadedDimension() {
        HubOwnershipSavedData data = HubOwnershipSavedData.load(null, legacyTag());

        assertFalse(data.claim(TYPE, OWNER, Level.OVERWORLD, POSITION.above()));
        assertTrue(data.claim(TYPE, OWNER, Level.NETHER, POSITION));
        assertFalse(data.claim(TYPE, OWNER, Level.OVERWORLD, POSITION));

        CompoundTag saved = data.save(new CompoundTag(), null);
        assertTrue(saved.getCompound("activeHubs").isEmpty());
        HubOwnershipSavedData restored = HubOwnershipSavedData.load(null, saved);
        assertTrue(restored.isActive(TYPE, OWNER, Level.NETHER, POSITION));
        assertFalse(restored.claim(TYPE, OWNER, Level.OVERWORLD, POSITION));
    }

    @Test
    void unmigratedLegacyPositionSurvivesSaveAndDoesNotChangeCoordinates() {
        HubOwnershipSavedData data = HubOwnershipSavedData.load(null, legacyTag());
        HubOwnershipSavedData restored = HubOwnershipSavedData.load(
                null, data.save(new CompoundTag(), null));

        assertFalse(restored.claim(TYPE, OWNER, Level.OVERWORLD, POSITION.above()));
        assertTrue(restored.claim(TYPE, OWNER, Level.OVERWORLD, POSITION));
    }

    @Test
    void removingUnmigratedLegacyHubReleasesItsPosition() {
        HubOwnershipSavedData data = HubOwnershipSavedData.load(null, legacyTag());

        data.release(TYPE, OWNER, Level.OVERWORLD, POSITION);

        assertTrue(data.claim(TYPE, OWNER, Level.NETHER, POSITION.above()));
    }

    @Test
    void malformedLocationDoesNotCreateAnActiveZeroPosition() {
        CompoundTag root = new CompoundTag();
        CompoundTag locations = new CompoundTag();
        CompoundTag malformed = new CompoundTag();
        malformed.putString("dimension", "invalid dimension");
        malformed.putLong("position", POSITION.asLong());
        locations.put(TYPE + "|" + OWNER, malformed);
        root.put("activeHubLocations", locations);
        HubOwnershipSavedData data = HubOwnershipSavedData.load(null, root);

        assertFalse(data.isActive(TYPE, OWNER, Level.OVERWORLD, BlockPos.ZERO));
        assertTrue(data.claim(TYPE, OWNER, Level.OVERWORLD, POSITION));
    }

    @Test
    void confirmedMissingLocationCanBeReclaimedAfterSaveAndReload() {
        HubOwnershipSavedData data = new HubOwnershipSavedData();
        assertTrue(data.claim(TYPE, OWNER, Level.OVERWORLD, POSITION));
        HubOwnershipSavedData restored = HubOwnershipSavedData.load(null,
                data.save(new CompoundTag(), null));
        BlockPos replacement = POSITION.east();
        assertFalse(restored.claim(TYPE, OWNER, Level.OVERWORLD, replacement));

        assertTrue(restored.releaseIfKnownMissing(TYPE, OWNER,
                active -> active.dimension().equals(Level.OVERWORLD) && active.pos().equals(POSITION)));

        assertTrue(restored.claim(TYPE, OWNER, Level.OVERWORLD, replacement));
        assertFalse(restored.isActive(TYPE, OWNER, Level.OVERWORLD, POSITION));
    }

    @Test
    void existingOrUnloadedLocationIsNotReleasedAndAnotherPlayerIsUnaffected() {
        HubOwnershipSavedData data = new HubOwnershipSavedData();
        UUID other = UUID.fromString("4b5fdd4c-566e-4fd5-aab7-b6ec88ed3803");
        assertTrue(data.claim(TYPE, OWNER, Level.OVERWORLD, POSITION));
        assertTrue(data.claim(TYPE, other, Level.NETHER, POSITION));

        assertFalse(data.releaseIfKnownMissing(TYPE, OWNER, active -> false));
        assertTrue(data.isActive(TYPE, OWNER, Level.OVERWORLD, POSITION));
        assertFalse(data.claim(TYPE, OWNER, Level.NETHER, POSITION.above()));
        assertTrue(data.releaseIfKnownMissing(TYPE, OWNER, active -> true));
        assertTrue(data.isActive(TYPE, other, Level.NETHER, POSITION));
    }

    private static CompoundTag legacyTag() {
        CompoundTag root = new CompoundTag();
        CompoundTag active = new CompoundTag();
        active.putLong(TYPE + "|" + OWNER, POSITION.asLong());
        root.put("activeHubs", active);
        return root;
    }
}
