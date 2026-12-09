package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class PlanetaryLightningTest {
    @Test
    void allGasGiantsProduceBothNativeTiers() {
        for (PlanetType planet : PlanetType.values()) {
            var lightning = new PlanetaryLightning(() -> { });
            lightning.produce(planet, BigNumber.valueOf(20), 2);
            long expected = planet.category() == PlanetType.Category.GAS_GIANT ? 40 : 0;
            for (var tier : PlanetaryLightning.Tier.values()) {
                assertEquals(expected, lightning.stored(tier).getEnergyStoredLong(), planet.id());
            }
        }
    }

    @Test
    void partialReceiptDebitsOnlyOneTierAndSurvivesReload() {
        var lightning = new PlanetaryLightning(() -> { });
        var high = PlanetaryLightning.Tier.HIGH_VOLTAGE;
        var extreme = PlanetaryLightning.Tier.EXTREME_HIGH_VOLTAGE;
        lightning.produce(PlanetType.HOT_JUPITER, BigNumber.valueOf(20), 0);
        assertFalse(lightning.hasStored());
        lightning.produce(PlanetType.HOT_JUPITER, BigNumber.valueOf(20), 1);
        assertTrue(lightning.hasStored());
        assertEquals(7, lightning.export(high, 20, (amount, simulate) -> simulate ? amount : 7L));
        assertEquals(0, lightning.export(extreme, 20, (amount, simulate) -> simulate ? amount : 0L));
        CompoundTag data = new CompoundTag();
        lightning.save(data);
        var restored = new PlanetaryLightning(() -> { });
        restored.load(data);
        assertEquals(13, restored.stored(high).getEnergyStoredLong());
        assertEquals(20, restored.stored(extreme).getEnergyStoredLong());
    }
}
