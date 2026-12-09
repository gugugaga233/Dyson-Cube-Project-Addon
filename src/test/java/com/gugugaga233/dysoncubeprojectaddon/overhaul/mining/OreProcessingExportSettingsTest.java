package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class OreProcessingExportSettingsTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ingot");

    @Test
    void defaultsToNoWirelessTargetAndNoAllowedItems() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertFalse(settings.hasTarget());
        assertEquals(0, settings.quote(IRON, 64));
    }

    @Test
    void unboundAndClearedTargetsRemainUnboundAfterRepeatedSaveLoad() {
        for (boolean clearExisting : List.of(false, true)) {
            OreProcessingExportSettings settings = new OreProcessingExportSettings();
            settings.configure(IRON, true, "100");
            settings.recordTransferred(IRON, 17);
            if (clearExisting) {
                assertTrue(settings.setNetworkTarget("minecraft:overworld", 12, 64, -9));
                settings.clearTarget();
            }
            for (int reload = 0; reload < 2; reload++) {
                OreProcessingExportSettings restored = new OreProcessingExportSettings();
                restored.load(settings.save());
                assertFalse(restored.hasTarget());
                assertEquals("", restored.targetDimension());
                assertEquals(0L, restored.targetPosition());
                assertEquals(83, restored.quote(IRON, 100));
                settings = restored;
            }
        }
    }

    @Test
    void dimensionBindingRejectsEmptyPathsWithoutChangingTheExistingTarget() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertTrue(settings.setNetworkTarget("minecraft:overworld", 12, 64, -9));
        CompoundTag before = settings.save();
        for (String invalid : new String[]{null, "", " ", "minecraft:", "custom:"}) {
            assertFalse(settings.setTarget(invalid, 1, 2, 3));
            assertEquals(before, settings.save());
            assertFalse(settings.setNetworkTarget(invalid, 1, 2, 3));
            assertEquals(before, settings.save());
        }
        assertTrue(settings.setTarget("the_nether", 1, 2, 3));
        assertEquals("minecraft:the_nether", settings.targetDimension());
    }

    @Test
    void loadingEmptyDimensionPathsPreservesRulesButDoesNotInventABoundNetwork() {
        OreProcessingExportSettings original = new OreProcessingExportSettings();
        original.configure(IRON, true, "100");
        original.recordTransferred(IRON, 17);
        for (String invalid : List.of("", " ", "minecraft:", "custom:")) {
            CompoundTag saved = original.save();
            saved.putString("targetDimension", invalid);
            saved.putLong("targetPosition", BlockPos.asLong(12, 64, -9));
            OreProcessingExportSettings restored = new OreProcessingExportSettings();
            restored.load(saved);
            assertFalse(restored.hasTarget());
            assertEquals("", restored.targetDimension());
            assertEquals(0L, restored.targetPosition());
            assertEquals(83, restored.quote(IRON, 100));
        }
    }

    @Test
    void countsActualPartialInsertionsAndStopsExactlyAtLimit() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertTrue(settings.configure(IRON, true, "100"));
        assertEquals(64, settings.quote(IRON, 64));
        settings.recordTransferred(IRON, 27);
        settings.recordTransferred(IRON, 0);
        assertEquals(73, settings.quote(IRON, Long.MAX_VALUE));
        settings.recordTransferred(IRON, 73);
        assertEquals(0, settings.quote(IRON, 64));
        settings.reset(IRON);
        assertEquals(100, settings.quote(IRON, Long.MAX_VALUE));
    }

    @Test
    void eachItemHasItsOwnAllowanceAndDisabledItemsKeepTheirCounters() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        settings.configure(IRON, true, "100");
        settings.configure(GOLD, true, "200");
        settings.recordTransferred(IRON, 40);
        settings.configure(IRON, false, "100");
        assertEquals(0, settings.quote(IRON, 1000));
        assertEquals(200, settings.quote(GOLD, 1000));
        settings.configure(IRON, true, "100");
        assertEquals(60, settings.quote(IRON, 1000));
    }

    @Test
    void minedProcessedAndFluidRulesAreIndependentForSameResourceId() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertTrue(settings.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, true, "100"));
        assertTrue(settings.configure(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, true, "50"));
        assertTrue(settings.configure(IRON, OreProcessingExportSettings.Kind.FLUID, true, "25"));
        settings.recordTransferred(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, 10);
        settings.recordTransferred(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 20);
        settings.recordTransferred(IRON, OreProcessingExportSettings.Kind.FLUID, 5);

        assertEquals(90, settings.quote(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, 1000));
        assertEquals(30, settings.quote(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 1000));
        assertEquals(20, settings.quote(IRON, OreProcessingExportSettings.Kind.FLUID, 1000));

        OreProcessingExportSettings restored = new OreProcessingExportSettings();
        restored.load(settings.save());
        assertEquals(settings.encodeRules(OreProcessingExportSettings.Kind.MINED_ITEM),
                restored.encodeRules(OreProcessingExportSettings.Kind.MINED_ITEM));
        assertEquals(settings.encodeRules(OreProcessingExportSettings.Kind.PROCESSED_ITEM),
                restored.encodeRules(OreProcessingExportSettings.Kind.PROCESSED_ITEM));
        assertEquals(settings.encodeRules(OreProcessingExportSettings.Kind.FLUID),
                restored.encodeRules(OreProcessingExportSettings.Kind.FLUID));
    }

    @Test
    void importsLegacyProcessorRulesIntoProcessedItemNamespace() {
        OreProcessingExportSettings central = new OreProcessingExportSettings();
        CompoundTag legacy = legacyItemRule(IRON, "100", "40");

        central.loadLegacyProcessedRules(legacy);

        assertEquals(0, central.quote(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, 1000));
        assertEquals(60, central.quote(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 1000));
    }

    @Test
    void mergesLegacyProcessorQuotasAndCountsWithoutCrossingSources() {
        OreProcessingExportSettings central = new OreProcessingExportSettings();
        central.loadLegacyProcessedRules(legacyItemRule(IRON, "100", "40"));
        central.loadLegacyProcessedRules(legacyItemRule(IRON, "50", "10"));
        central.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, true, "7");

        assertEquals(100, central.quote(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 1000));
        assertEquals(7, central.quote(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, 1000));
    }

    @Test
    void legacyTargetFillsEmptyCentralTargetAndProcessorRulesBecomeProcessedRules() {
        OreProcessingExportSettings central = new OreProcessingExportSettings();
        OreProcessingExportSettings legacy = new OreProcessingExportSettings();
        legacy.load(legacyItemRule(IRON, "100", "40"));
        assertTrue(legacy.setTarget("minecraft:the_nether", 12, 64, -9, 3));

        assertFalse(central.mergeLegacyProcessorSettings(legacy, true));

        assertEquals(legacy.targetDimension(), central.targetDimension());
        assertEquals(legacy.targetPosition(), central.targetPosition());
        assertEquals(0, central.quote(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, 1000));
        assertEquals(60, central.quote(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 1000));
    }

    @Test
    void conflictingLegacyTargetKeepsCentralTargetAndPreservesRulesForRetry() {
        OreProcessingExportSettings central = new OreProcessingExportSettings();
        OreProcessingExportSettings legacy = new OreProcessingExportSettings();
        assertTrue(central.setTarget("minecraft:overworld", 0, 64, 0, 1));
        legacy.load(legacyItemRule(IRON, "100", "40"));
        assertTrue(legacy.setTarget("minecraft:the_nether", 12, 64, -9, 3));

        assertTrue(central.mergeLegacyProcessorSettings(legacy, false));

        assertEquals("minecraft:overworld", central.targetDimension());
        assertEquals(BlockPos.asLong(0, 64, 0), central.targetPosition());
        assertEquals(0, central.quote(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 1000));
        assertFalse(central.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM).containsKey(IRON));
        assertEquals(60, legacy.quote(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, 1000));
    }

    @Test
    void conflictingEnabledLegacyTargetDoesNotChangeAnExistingActiveRule() {
        OreProcessingExportSettings central = new OreProcessingExportSettings();
        OreProcessingExportSettings legacy = new OreProcessingExportSettings();
        assertTrue(central.setTarget("minecraft:overworld", 0, 64, 0, 1));
        central.configure(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, true, "100");
        central.recordTransferred(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 40);
        legacy.load(legacyItemRule(IRON, "100", "40"));
        assertTrue(legacy.setTarget("minecraft:the_nether", 12, 64, -9, 3));

        assertTrue(central.mergeLegacyProcessorSettings(legacy, true));

        OreProcessingExportSettings.Rule imported = central.rules(
                OreProcessingExportSettings.Kind.PROCESSED_ITEM).get(IRON);
        assertTrue(imported.enabled());
        assertEquals("100", imported.limitText());
        assertEquals(60, central.quote(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                Long.MAX_VALUE));
    }

    @Test
    void duplicateLegacyRuleIsPreservedUntilExplicitResolution() {
        OreProcessingExportSettings central = new OreProcessingExportSettings();
        OreProcessingExportSettings legacy = new OreProcessingExportSettings();
        central.configure(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, true, "100");
        central.recordTransferred(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 25);
        legacy.load(legacyItemRule(IRON, "50", "10"));
        legacy.setTarget("minecraft:the_nether", 12, 64, -9, 3);

        assertTrue(central.mergeLegacyProcessorSettings(legacy, true));
        assertFalse(central.hasTarget());
        assertEquals("100", central.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM)
                .get(IRON).limitText());
        assertEquals(75, central.quote(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 1000));
        assertEquals(40, legacy.quote(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, 1000));
    }

    @Test
    void explicitResolutionAddsLegacyQuotaAndCountsAndKeepsCurrentTarget() {
        OreProcessingExportSettings central = new OreProcessingExportSettings();
        OreProcessingExportSettings legacy = new OreProcessingExportSettings();
        central.setTarget("minecraft:overworld", 0, 64, 0, 1);
        central.configure(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, true, "100");
        central.recordTransferred(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 25);
        legacy.load(legacyItemRule(IRON, "50", "10"));
        legacy.setTarget("minecraft:the_nether", 12, 64, -9, 3);

        assertTrue(central.combineLegacyProcessorSettings(legacy, true));

        assertEquals("minecraft:overworld", central.targetDimension());
        assertEquals("150", central.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM)
                .get(IRON).limitText());
        assertEquals(115, central.quote(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 1000));
        assertEquals(40, legacy.quote(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, 1000));
    }

    @Test
    void loweringLimitNeverResetsCountOrAllowsExtraExports() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        settings.configure(IRON, true, "100");
        settings.recordTransferred(IRON, 80);
        settings.configure(IRON, true, "50");
        assertEquals(0, settings.quote(IRON, 1000));
        settings.configure(IRON, true, "120");
        assertEquals(40, settings.quote(IRON, 1000));
    }

    @Test
    void zeroStopsButBlankAllowsUnlimitedExports() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        settings.configure(IRON, true, "0");
        assertEquals(0, settings.quote(IRON, Long.MAX_VALUE));
        settings.configure(IRON, true, "");
        settings.recordTransferred(IRON, Long.MAX_VALUE);
        settings.recordTransferred(IRON, Long.MAX_VALUE);
        assertEquals(Long.MAX_VALUE, settings.quote(IRON, Long.MAX_VALUE));
        assertTrue(settings.encodeRules().contains(BigInteger.valueOf(Long.MAX_VALUE)
                .multiply(BigInteger.TWO).toString()));
    }

    @Test
    void transferCountsOnlyAcceptedAmountAndKeepsSourceKindsIndependent() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        settings.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, true, "100");
        settings.configure(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, true, "80");
        settings.configure(IRON, OreProcessingExportSettings.Kind.FLUID, true, "60");

        long mined = settings.transfer(IRON, OreProcessingExportSettings.Kind.MINED_ITEM,
                75, offered -> offered / 3);
        long processed = settings.transfer(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                50, offered -> offered + 1);
        long fluid = settings.transfer(IRON, OreProcessingExportSettings.Kind.FLUID,
                50, offered -> 0);

        assertEquals(25, mined);
        assertEquals(50, processed);
        assertEquals(0, fluid);
        assertEquals(75, settings.quote(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, 500));
        assertEquals(30, settings.quote(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 500));
        assertEquals(60, settings.quote(IRON, OreProcessingExportSettings.Kind.FLUID, 500));
    }

    @Test
    void transferNeverRecordsMoreThanOfferedAndCanBeRetriedAfterNoAcceptance() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        settings.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, true, "100");

        assertEquals(0, settings.transfer(IRON, OreProcessingExportSettings.Kind.MINED_ITEM,
                100, offered -> -1));
        assertEquals(20, settings.transfer(IRON, OreProcessingExportSettings.Kind.MINED_ITEM,
                20, offered -> Long.MAX_VALUE));
        assertEquals(80, settings.quote(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, 100));
    }

    @Test
    void preservesHugeExactLimitCountersAndTargetAcrossSaveLoad() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertTrue(settings.setTarget("minecraft:the_nether", 12, 64, -9, 3));
        settings.configure(IRON, true, "10000000000000000000000000000000000000000");
        settings.recordTransferred(IRON, Long.MAX_VALUE);
        settings.configure(GOLD, false, "256");
        OreProcessingExportSettings restored = new OreProcessingExportSettings();
        restored.load(settings.save());
        assertEquals(settings.targetDimension(), restored.targetDimension());
        assertEquals(settings.targetPosition(), restored.targetPosition());
        assertEquals(settings.encodeRules(), restored.encodeRules());
        assertEquals(Long.MAX_VALUE, restored.quote(IRON, Long.MAX_VALUE));
        assertEquals(0, restored.quote(GOLD, Long.MAX_VALUE));
        restored.configure(IRON, true, Long.toString(Long.MAX_VALUE));
        assertEquals(0, restored.quote(IRON, 1));
    }

    @Test
    void rejectsInvalidAmountsWithoutChangingExistingRule() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        settings.configure(IRON, true, "100");
        for (String invalid : new String[]{"-1", "1.5", "abc", "9".repeat(257)}) {
            assertFalse(settings.configure(IRON, false, invalid));
            assertEquals(100, settings.quote(IRON, 1000));
        }
        assertFalse(settings.configure(IRON, true, null));
        assertTrue(settings.setTarget("minecraft:overworld", 0, 64, 0, 11));
    }

    @Test
    void acceptsExactScientificIntegerLimits() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertTrue(settings.configure(IRON, true, "1e9"));
        assertEquals(BigInteger.valueOf(1_000_000_000L).toString(),
                settings.encodeRules().split(",")[2]);
        assertTrue(settings.configure(GOLD, true, "1.00e3"));
        assertEquals(1_000, settings.quote(GOLD, 2_000));
        ResourceLocation copper = ResourceLocation.parse("minecraft:copper_ingot");
        assertTrue(settings.configure(copper, true, "1.5e9"));
        assertEquals(1_500_000_000L, settings.quote(copper, Long.MAX_VALUE));
        assertFalse(settings.configure(ResourceLocation.parse("minecraft:diamond"), true, "1e2.0"));
    }

    @Test
    void scientificLimitsStayCompactAndSurviveSaveLoad() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertTrue(settings.configure(IRON, true, "1e10000"));
        assertEquals("1e10000", settings.rules().get(IRON).limitText());

        OreProcessingExportSettings restored = new OreProcessingExportSettings();
        restored.load(settings.save());
        assertEquals("1e10000", restored.rules().get(IRON).limitText());
        assertEquals(Long.MAX_VALUE, restored.quote(IRON, Long.MAX_VALUE));
    }

    @Test
    void migratesExpandedScientificLimitsFromLegacySaves() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        CompoundTag root = new CompoundTag();
        ListTag rules = new ListTag();
        CompoundTag rule = new CompoundTag();
        rule.putString("id", IRON.toString());
        rule.putBoolean("enabled", true);
        rule.putString("limit", "1" + "0".repeat(10_000));
        rule.putString("transferred", "0");
        rules.add(rule);
        root.put("rules", rules);

        settings.load(root);

        assertEquals("1e10000", settings.rules().get(IRON).limitText());
        assertEquals("1e10000", settings.encodeRules().split(",", -1)[2]);
    }

    @Test
    void legacyAndMalformedSavedSettingsPauseOutputSafely() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        settings.load(new CompoundTag());
        CompoundTag malformed = new CompoundTag();
        ListTag rules = new ListTag();
        CompoundTag rule = new CompoundTag();
        rule.putString("id", IRON.toString());
        rule.putString("limit", "100");
        rule.putString("transferred", "-1");
        rules.add(rule);
        malformed.put("rules", rules);
        settings.load(malformed);
        assertFalse(settings.hasTarget());
        assertEquals(0, settings.quote(IRON, 1000));
    }

    @Test
    void clearRemovesLegacyTargetAndAllRuleNamespaces() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertTrue(settings.setTarget("minecraft:overworld", 1, 64, 2, 1));
        assertTrue(settings.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM,
                true, "100"));
        assertTrue(settings.configure(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                true, "200"));
        assertTrue(settings.configure(IRON, OreProcessingExportSettings.Kind.FLUID,
                true, "300"));

        settings.clear();

        assertFalse(settings.hasTarget());
        assertTrue(settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).isEmpty());
        assertTrue(settings.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM).isEmpty());
        assertTrue(settings.rules(OreProcessingExportSettings.Kind.FLUID).isEmpty());
    }

    @Test
    void networkTargetDoesNotRequireOrPersistAStorageSlot() {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertTrue(settings.setNetworkTarget("minecraft:overworld", 10, 64, -4));
        assertTrue(settings.hasTarget());

        OreProcessingExportSettings restored = new OreProcessingExportSettings();
        restored.load(settings.save());

        assertTrue(restored.hasTarget());
        assertEquals(settings.targetDimension(), restored.targetDimension());
        assertEquals(settings.targetPosition(), restored.targetPosition());
    }

    @Test
    void legacySlotDoesNotCreateAFalseNetworkConflict() {
        OreProcessingExportSettings central = new OreProcessingExportSettings();
        OreProcessingExportSettings legacy = new OreProcessingExportSettings();
        assertTrue(central.setNetworkTarget("minecraft:overworld", 10, 64, -4));
        assertTrue(legacy.setTarget("minecraft:overworld", 10, 64, -4, 7));

        assertTrue(central.combineLegacyProcessorSettings(legacy, true));
    }

    private static CompoundTag legacyItemRule(ResourceLocation id, String limit, String transferred) {
        CompoundTag root = new CompoundTag();
        ListTag rules = new ListTag();
        CompoundTag rule = new CompoundTag();
        rule.putString("id", id.toString());
        rule.putBoolean("enabled", true);
        rule.putString("limit", limit);
        rule.putString("transferred", transferred);
        rules.add(rule);
        root.put("rules", rules);
        return root;
    }
}
