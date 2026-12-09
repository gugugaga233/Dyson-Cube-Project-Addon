package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class BigNumberEnergyPortLightningMigrationTest {
    @Test
    void everyLegacyModeLoadsAsAnOrdinaryEnergyPortWithoutLosingStoredEnergy() {
        BigNumber stored = BigNumber.scientific("7.5", "100000");
        for (String mode : List.of("off", "high_voltage", "extreme_high_voltage", "unknown", "")) {
            CompoundTag legacy = new CompoundTag();
            legacy.putString("LightningOutputMode", mode);
            legacy.put("EnergyBuffer", stored.toTag());
            BigNumberEnergyOutputPortBlockEntity port = port();
            port.loadAdditional(legacy, null);

            assertEquals(0, stored.compareTo(port.getBigEnergyStorage().getEnergyStored()), mode);
            assertEquals(Long.MAX_VALUE, port.getFluxEnergyStorage().getEnergyStoredL(), mode);
            assertEquals(Integer.MAX_VALUE, port.getForgeEnergyStorage().getEnergyStored(), mode);
            assertTrue(port.getBigEnergyStorage().canExtract(), mode);
            assertTrue(port.getBigEnergyStorage().canReceive(), mode);

            CompoundTag saved = legacy.copy();
            port.saveAdditional(saved, null);
            assertFalse(saved.contains("LightningOutputMode"), mode);
            BigNumberEnergyOutputPortBlockEntity restored = port();
            restored.loadAdditional(saved, null);
            assertEquals(0, stored.compareTo(restored.getBigEnergyStorage().getEnergyStored()), mode);
        }
    }

    @Test
    void migratedPortStillAcceptsAndExtractsThroughAllThreeEnergyCapabilities() {
        for (String mode : List.of("high_voltage", "extreme_high_voltage")) {
            CompoundTag legacy = new CompoundTag();
            legacy.putString("LightningOutputMode", mode);
            legacy.put("EnergyBuffer", BigNumber.valueOf(100).toTag());
            BigNumberEnergyOutputPortBlockEntity port = port();
            port.loadAdditional(legacy, null);

            assertEquals(20, port.getForgeEnergyStorage().extractEnergy(20, true));
            assertEquals(20, port.getForgeEnergyStorage().extractEnergy(20, false));
            assertEquals(30, port.getFluxEnergyStorage().extractEnergyL(30, false));
            assertEquals(0, BigNumber.valueOf(40).compareTo(
                    port.getBigEnergyStorage().extractEnergy(BigNumber.valueOf(40), false)));
            assertEquals(0, BigNumber.valueOf(10).compareTo(port.getBigEnergyStorage().getEnergyStored()));
            assertEquals(5, port.getForgeEnergyStorage().receiveEnergy(5, false));
            assertEquals(7, port.getFluxEnergyStorage().receiveEnergyL(7, false));
            assertEquals(0, BigNumber.valueOf(11).compareTo(
                    port.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(11), false)));
            assertEquals(0, BigNumber.valueOf(33).compareTo(port.getBigEnergyStorage().getEnergyStored()));
        }
    }

    private static BigNumberEnergyOutputPortBlockEntity port() {
        return new BigNumberEnergyOutputPortBlockEntity(BlockEntityType.CHEST,
                BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
    }
}
