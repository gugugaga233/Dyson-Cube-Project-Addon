package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingSmeltSettingsTest {
    private static final ResourceLocation IRON_ORE = ResourceLocation.parse("minecraft:iron_ore");

    @Test
    void defaultsOffAndHonorsCumulativeLimitAcrossSaveLoad() {
        OreProcessingSmeltSettings settings = new OreProcessingSmeltSettings();
        BigNumber available = BigNumber.valueOf(20);
        assertEquals(0, settings.quote(IRON_ORE, available).signum());

        assertTrue(settings.configure(IRON_ORE, OreProcessingSmeltSettings.Mode.LIMITED, "10"));
        assertEquals(0, BigNumber.valueOf(10).compareTo(settings.quote(IRON_ORE, available)));
        settings.recordProcessed(IRON_ORE, BigNumber.valueOf(7));
        OreProcessingSmeltSettings restored = new OreProcessingSmeltSettings();
        restored.load(settings.save());
        assertEquals(BigInteger.valueOf(7).toString(), restored.rule(IRON_ORE).processed());
        assertEquals(0, BigNumber.valueOf(3)
                .compareTo(restored.quote(IRON_ORE, available)));
        restored.recordProcessed(IRON_ORE, BigNumber.valueOf(3));
        assertEquals(0, restored.quote(IRON_ORE, available).signum());
    }

    @Test
    void allModeDoesNotApplyThePreviousLimitedQuotaAndOffDoesNotConsume() {
        OreProcessingSmeltSettings settings = new OreProcessingSmeltSettings();
        settings.configure(IRON_ORE, OreProcessingSmeltSettings.Mode.LIMITED, "1");
        settings.recordProcessed(IRON_ORE, BigNumber.valueOf(1));
        assertEquals(0, settings.quote(IRON_ORE, BigNumber.valueOf(5)).signum());
        settings.configure(IRON_ORE, OreProcessingSmeltSettings.Mode.ALL, "");
        assertEquals(0, BigNumber.valueOf(5)
                .compareTo(settings.quote(IRON_ORE, BigNumber.valueOf(5))));
        settings.configure(IRON_ORE, OreProcessingSmeltSettings.Mode.OFF, "");
        assertFalse(settings.rule(IRON_ORE).mode() == OreProcessingSmeltSettings.Mode.ALL);
        assertEquals(0, settings.quote(IRON_ORE, BigNumber.valueOf(5)).signum());
    }

    @Test
    void scientificSmeltLimitRemainsCompactAndExactAcrossSaveLoad() {
        OreProcessingSmeltSettings settings = new OreProcessingSmeltSettings();
        assertTrue(settings.configure(IRON_ORE, OreProcessingSmeltSettings.Mode.LIMITED, "1e10000"));
        BigNumber available = BigNumber.scientific("1", "10000");
        assertEquals(0, available.compareTo(settings.quote(IRON_ORE, available)));

        OreProcessingSmeltSettings restored = new OreProcessingSmeltSettings();
        restored.load(settings.save());
        assertEquals("1e10000", restored.rule(IRON_ORE).limit());
        assertEquals(0, available.compareTo(restored.quote(IRON_ORE, available)));
    }

    @Test
    void migratesExpandedScientificSmeltLimitFromLegacySave() {
        OreProcessingSmeltSettings settings = new OreProcessingSmeltSettings();
        CompoundTag root = new CompoundTag();
        ListTag rules = new ListTag();
        CompoundTag rule = new CompoundTag();
        rule.putString("id", IRON_ORE.toString());
        rule.putString("mode", OreProcessingSmeltSettings.Mode.LIMITED.name());
        rule.putString("limit", "1" + "0".repeat(10_000));
        rule.putString("processed", "0");
        rules.add(rule);
        root.put("rules", rules);

        settings.load(root);

        assertEquals("1e10000", settings.rule(IRON_ORE).limit());
        BigNumber available = BigNumber.scientific("1", "10000");
        assertEquals(0, available.compareTo(settings.quote(IRON_ORE, available)));
    }
}
