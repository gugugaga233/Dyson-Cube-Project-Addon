package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.Test;

class BiologicalHubConstructionTest {
    private static final UUID OWNER = UUID.fromString("cd366942-727b-4a93-b763-c3cf9ac7076f");
    private static final BlockPos POSITION = new BlockPos(-8, -60, 6);

    @Test
    void biologicalConstructorsKeepTheSuppliedTypeAndItsValidState() {
        BiologicalCatchHubBlockEntity catchHub = catchHub(Blocks.CHEST.defaultBlockState());
        BiologicalProcessingHubBlockEntity processingHub = processingHub(Blocks.FURNACE.defaultBlockState());

        assertSame(BlockEntityType.CHEST, catchHub.getType());
        assertSame(BlockEntityType.FURNACE, processingHub.getType());
        assertEquals(POSITION, catchHub.getBlockPos());
        assertEquals(POSITION, processingHub.getBlockPos());
        assertTrue(catchHub.isValidBlockState(Blocks.CHEST.defaultBlockState()));
        assertTrue(processingHub.isValidBlockState(Blocks.FURNACE.defaultBlockState()));
        assertFalse(catchHub.isRemoved());
        assertFalse(processingHub.isRemoved());
        assertEquals(9, processingHub.input().getSlots());
    }

    @Test
    void orphanedAirBackedRecordsStayInvalidInsteadOfBeingResurrectedAsHubs() {
        assertThrows(IllegalStateException.class,
                () -> catchHub(Blocks.AIR.defaultBlockState()));
        assertThrows(IllegalStateException.class,
                () -> processingHub(Blocks.AIR.defaultBlockState()));
    }

    @Test
    void biologicalConstructorsRejectStatesOutsideTheirSuppliedType() {
        assertThrows(IllegalStateException.class,
                () -> catchHub(Blocks.FURNACE.defaultBlockState()));
        assertThrows(IllegalStateException.class,
                () -> processingHub(Blocks.CHEST.defaultBlockState()));
    }

    @Test
    void validCatchHubKeepsUiOwnershipAcrossSaveAndLoadWithoutRequiringAnActiveClaim() {
        BiologicalCatchHubBlockEntity original = catchHub(Blocks.CHEST.defaultBlockState());
        original.setOwner(OWNER);
        CompoundTag tag = new CompoundTag();
        original.saveAdditional(tag, null);

        BiologicalCatchHubBlockEntity restored = catchHub(Blocks.CHEST.defaultBlockState());
        restored.loadAdditional(tag, null);

        assertEquals(OWNER, restored.ownerUuid());
        assertTrue(restored.canUse(OWNER, () -> false));
        assertFalse(restored.isActiveHub());
    }

    @Test
    void validProcessingHubKeepsUiOwnershipAcrossSaveAndLoadWithoutRequiringAnActiveClaim() {
        BiologicalProcessingHubBlockEntity original = processingHub(Blocks.FURNACE.defaultBlockState());
        original.setOwner(OWNER);
        CompoundTag tag = new CompoundTag();
        original.saveAdditional(tag, null);

        BiologicalProcessingHubBlockEntity restored = processingHub(Blocks.FURNACE.defaultBlockState());
        restored.loadAdditional(tag, null);

        assertEquals(OWNER, restored.ownerUuid());
        assertTrue(restored.canUse(OWNER, () -> false));
        assertFalse(restored.isActiveHub());
    }

    private static BiologicalCatchHubBlockEntity catchHub(BlockState state) {
        return new BiologicalCatchHubBlockEntity(BlockEntityType.CHEST, POSITION, state);
    }

    private static BiologicalProcessingHubBlockEntity processingHub(BlockState state) {
        return new BiologicalProcessingHubBlockEntity(BlockEntityType.FURNACE, POSITION, state);
    }
}
