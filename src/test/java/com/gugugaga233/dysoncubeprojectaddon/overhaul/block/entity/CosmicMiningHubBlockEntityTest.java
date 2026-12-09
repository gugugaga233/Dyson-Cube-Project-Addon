package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.MiningTargetData;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetType;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryResource;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.util.UUID;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;

class CosmicMiningHubBlockEntityTest {
    @Test
    void candidateIdsKeepBoundarySizedEntriesAndTheFinalId() {
        for (int length : List.of(29_999, 30_000, 30_001)) {
            ResourceLocation first = ResourceLocation.parse("test:" + "a".repeat(length - 5));
            ResourceLocation last = ResourceLocation.parse("test:final_candidate");
            String encoded = CosmicMiningHubBlockEntity.joinIds(List.of(first, last));

            assertEquals(first + ";" + last, encoded);
            assertEquals(length + 1 + last.toString().length(), encoded.length());
        }
        assertEquals("", CosmicMiningHubBlockEntity.joinIds(List.of()));
    }

    @Test
    void selectedEnergySourceWinsOverOwnerDefaultForSharedHubState() {
        UUID owner = UUID.fromString("1b42baf7-cab8-4ff9-83ee-5c6a260667dd");
        DysonSphereProgressSavedData data = new DysonSphereProgressSavedData();
        data.getSpheres().put(owner.toString(), new DysonSphereStructure());
        data.getSpheres().put("shared-source", new DysonSphereStructure());

        assertEquals("shared-source", CosmicMiningHubBlockEntity.resolveEnergySourceId(
                "shared-source", owner, data));
        assertEquals(owner.toString(), CosmicMiningHubBlockEntity.resolveEnergySourceId(
                "", owner, data));
    }

    @Test
    void comparesHugeMassLimitWithoutExpandingMass() {
        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> {
            for (String exponent : new String[] {"10000", "100000", "1000000"}) {
                BigNumber remaining = BigNumber.scientific("1.25", exponent);
                String lowerExponent = new BigInteger(exponent).subtract(BigInteger.ONE).toString();
                assertFalse(CosmicMiningHubBlockEntity.reachesMassLimit(
                        BigNumber.scientific("1", lowerExponent), remaining,
                        PlanetaryResource.MassKind.FLUID));
                assertTrue(CosmicMiningHubBlockEntity.reachesMassLimit(
                        BigNumber.scientific("2", exponent), remaining,
                        PlanetaryResource.MassKind.FLUID));
            }
        });
    }

    @Test
    void floorsBigNumberWithoutConvertingToBigInteger() {
        BigNumber fractional = new BigNumber(new BigDecimal("1.99"));

        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> {
            for (String exponent : new String[] {"10000", "100000", "1000000"}) {
                BigNumber whole = BigNumber.scientific("3", exponent);
                assertEquals(0, whole.compareTo(CosmicMiningHubBlockEntity.floorBigNumber(whole)));
            }
            assertEquals(0, BigNumber.valueOf(1)
                    .compareTo(CosmicMiningHubBlockEntity.floorBigNumber(fractional)));
        });
    }

    @Test
    void botaniaManaYieldUsesEligiblePlanetsAndKeepsFluxBigNumberScale() {
        BigNumber output = BigNumber.scientific("3", "100000");

        assertEquals(0, output.compareTo(CosmicMiningHubBlockEntity.botaniaManaYield("symbiotic", output)));
        assertTrue(CosmicMiningHubBlockEntity.botaniaManaYield("iron_planet", output).isZero());
        assertTrue(CosmicMiningHubBlockEntity.botaniaManaYield("symbiotic", new BigNumber(0)).isZero());
        assertTrue(CosmicMiningHubBlockEntity.botaniaManaYield("symbiotic", null).isZero());
    }

    @Test
    void gasGiantsProduceLightningWithoutTurningOtherPlanetsIntoLightningSources() {
        BigNumber output = BigNumber.scientific("3", "100000");

        assertEquals(0, output.multiplySmallInteger(7L).compareTo(
                CosmicMiningHubBlockEntity.gasGiantLightningYield(
                        PlanetType.Category.GAS_GIANT, output, 7L)));
        assertTrue(CosmicMiningHubBlockEntity.gasGiantLightningYield(
                PlanetType.Category.ROCKY, output, 7L).isZero());
        assertTrue(CosmicMiningHubBlockEntity.gasGiantLightningYield(
                PlanetType.Category.ICE_GIANT, output, 7L).isZero());
        assertTrue(CosmicMiningHubBlockEntity.gasGiantLightningYield(
                PlanetType.Category.GAS_GIANT, output, 0L).isZero());
    }

    @Test
    void capsOutputAtRemainingMassWithoutExpandingLargeValues() {
        assertTimeoutPreemptively(Duration.ofSeconds(1), () -> {
            for (String exponent : new String[] {"10000", "100000"}) {
                BigNumber remaining = BigNumber.scientific("3", exponent);
                BigNumber capped = CosmicMiningHubBlockEntity.capOutputToRemainingMass(
                        BigNumber.scientific("2", exponent),
                        remaining, PlanetaryResource.MassKind.ROCK);

                assertEquals(0, remaining.compareTo(capped.multiplySmallInteger(2000L)));
            }
            assertEquals(0, BigNumber.valueOf(0).compareTo(
                    CosmicMiningHubBlockEntity.capOutputToRemainingMass(
                            BigNumber.valueOf(1), BigNumber.valueOf(1999),
                            PlanetaryResource.MassKind.ROCK)));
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
