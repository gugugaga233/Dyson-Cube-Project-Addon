package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class BiologicalJointEnergyTest {
    @Test
    void twoStagesDeductTwoCostsFromOneControllerWithoutCopyingItsBuffer() {
        var controller = controller();
        var capture = new TestMember(controller);
        var processor = new TestMember(controller);
        controller.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(300_000), false);

        assertTrue(capture.consume(100_000));
        assertAmount(200_000, controller.getBigEnergyStorage().getEnergyStored());
        assertAmount(200_000, processor.getAvailableEnergy());
        assertTrue(processor.consume(100_000));
        assertAmount(100_000, controller.getBigEnergyStorage().getEnergyStored());
        assertAmount(0, capture.getBigEnergyStorage().getEnergyStored());
        assertAmount(0, processor.getBigEnergyStorage().getEnergyStored());
    }

    @Test
    void localBufferIsUsedFirstAndOtherMembersCannotConsumeIt() {
        var controller = controller();
        var capture = new TestMember(controller);
        var processor = new TestMember(controller);
        controller.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(175_000), false);
        capture.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(25_000), false);

        assertAmount(175_000, processor.getAvailableEnergy());
        assertAmount(200_000, capture.getAvailableEnergy());
        assertTrue(capture.consume(100_000));
        assertAmount(0, capture.getBigEnergyStorage().getEnergyStored());
        assertAmount(100_000, controller.getBigEnergyStorage().getEnergyStored());
        assertTrue(processor.consume(100_000));
        assertAmount(0, controller.getBigEnergyStorage().getEnergyStored());
    }

    @Test
    void failedStageDoesNotPartiallyDebitEitherLocalOrSharedEnergy() {
        var controller = controller();
        var processor = new TestMember(controller);
        controller.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(74_999), false);
        processor.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(25_000), false);

        assertFalse(processor.consume(100_000));
        assertAmount(74_999, controller.getBigEnergyStorage().getEnergyStored());
        assertAmount(25_000, processor.getBigEnergyStorage().getEnergyStored());
        controller.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(1), false);
        assertTrue(processor.consume(100_000));
        assertAmount(0, controller.getBigEnergyStorage().getEnergyStored());
        assertAmount(0, processor.getBigEnergyStorage().getEnergyStored());
    }

    private static BiologicalJointControllerBlockEntity controller() {
        return new BiologicalJointControllerBlockEntity(BlockEntityType.CHEST, BlockPos.ZERO,
                Blocks.CHEST.defaultBlockState());
    }

    private static void assertAmount(long expected, BigNumber actual) {
        assertEquals(0, BigNumber.valueOf(expected).compareTo(actual));
    }

    private static final class TestMember extends BiologicalHubBlockEntity {
        private final BiologicalJointControllerBlockEntity controller;

        private TestMember(BiologicalJointControllerBlockEntity controller) {
            super(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState(), "test_biological");
            this.controller = controller;
        }

        @Override public BiologicalJointControllerBlockEntity jointController() { return controller; }
        @Override public void tick() { }
        private boolean consume(long amount) { return consumeEnergy(BigNumber.valueOf(amount)); }
    }
}
