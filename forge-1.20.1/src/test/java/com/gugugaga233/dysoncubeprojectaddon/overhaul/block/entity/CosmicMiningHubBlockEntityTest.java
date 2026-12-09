package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.MiningTargetData;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetType;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryResource;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import org.junit.jupiter.api.Test;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

class CosmicMiningHubBlockEntityTest {
    @Test
    void oldHubDefaultsToNormalAndSavedGregTechModePreservesItsStock() {
        var hub = new CosmicMiningHubBlockEntity(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
        hub.load(new CompoundTag());
        hub.getAbsoluteMiningInventory().addItem(new ItemStack(Items.IRON_ORE), BigNumber.valueOf(14));
        hub.getAbsoluteMiningInventory().addFluid(new FluidStack(Fluids.WATER, 1), BigNumber.valueOf(240));
        var oldSave = new CompoundTag();
        hub.saveAdditional(oldSave);
        assertEquals("normal", oldSave.getString("oreMode"));
        hub.setOreMode("gregtech");
        var withoutGregTech = new CompoundTag();
        hub.saveAdditional(withoutGregTech);
        assertEquals("normal", withoutGregTech.getString("oreMode"));

        oldSave.putString("oreMode", "gregtech");
        hub.load(oldSave);
        hub.setOreMode("invalid");
        var saved = new CompoundTag();
        hub.saveAdditional(saved);
        assertEquals("gregtech", saved.getString("oreMode"));
        assertEquals(oldSave.getCompound("miningInventoryAbsolute"), saved.getCompound("miningInventoryAbsolute"));
        hub.setOreMode("normal");
        hub.saveAdditional(saved);
        assertEquals("normal", saved.getString("oreMode"));
        assertEquals(oldSave.getCompound("miningInventoryAbsolute"), saved.getCompound("miningInventoryAbsolute"));
    }

    @Test
    void bindingUsesExplicitSphereAndStopsUsingItWhenTeamAccessIsRevoked() {
        UUID owner = UUID.fromString("9ea6808c-0e6a-41bc-9325-ff18ee22590e");
        UUID team = UUID.fromString("c3083b8a-c537-40c2-9164-d1b036020764");
        Set<String> spheres = Set.of(owner.toString(), team.toString());
        assertEquals(team.toString(), CosmicMiningHubBlockEntity.resolveEnergySourceId(
                team.toString(), owner, owner.toString(), spheres, (player, source) -> source.equals(team)));
        assertEquals("", CosmicMiningHubBlockEntity.resolveEnergySourceId(
                team.toString(), owner, owner.toString(), spheres, (player, source) -> false));
        assertEquals(owner.toString(), CosmicMiningHubBlockEntity.resolveEnergySourceId(
                "", owner, team.toString(), spheres, (player, source) -> false));
        assertEquals("", CosmicMiningHubBlockEntity.resolveEnergySourceId(
                "", owner, team.toString(), Set.of(team.toString()), (player, source) -> false));
    }

    @Test
    void comparesHugeMassLimitWithoutExpandingMass() {
        BigNumber remaining = BigNumber.scientific("1.25", "1000000");
        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> {
            assertFalse(CosmicMiningHubBlockEntity.reachesMassLimit(
                    BigNumber.scientific("1", "999999"), remaining,
                    PlanetaryResource.MassKind.FLUID));
            assertTrue(CosmicMiningHubBlockEntity.reachesMassLimit(
                    BigNumber.scientific("2", "1000000"), remaining,
                    PlanetaryResource.MassKind.FLUID));
        });
    }

    @Test
    void floorsBigNumberWithoutConvertingToBigInteger() {
        BigNumber whole = BigNumber.scientific("3", "100000");
        BigNumber fractional = new BigNumber(new BigDecimal("1.99"));

        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> {
            assertEquals(0, whole.compareTo(CosmicMiningHubBlockEntity.floorBigNumber(whole)));
            assertEquals(0, BigNumber.valueOf(1)
                    .compareTo(CosmicMiningHubBlockEntity.floorBigNumber(fractional)));
        });
    }

    @Test
    void nativeBigNumberSubtractionCanAbsorbTinyMiningConsumption() {
        MiningTargetData target = new MiningTargetData(
                PlanetType.ROGUE, 12345L, new BigDecimal("1E100"),
                new BigDecimal("1E100"), false);
        BigNumber before = target.remainingMass();
        target.consumeMass(BigNumber.valueOf(1));

        assertEquals(0, before.compareTo(target.remainingMass()));
        assertFalse(target.depleted());
    }
}
