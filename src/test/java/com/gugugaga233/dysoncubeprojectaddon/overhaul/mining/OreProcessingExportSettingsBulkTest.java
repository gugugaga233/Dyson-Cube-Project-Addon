package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.*;

import java.util.EnumMap;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class OreProcessingExportSettingsBulkTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ingot");
    private static final ResourceLocation WATER = ResourceLocation.parse("minecraft:water");
    private static final ResourceLocation PRODUCT = ResourceLocation.parse("minecraft:diamond");

    @Test
    void itemBulkUpdateIncludesProductsAndPreservesIndependentCountersAndTargets() {
        var settings = new OreProcessingExportSettings();
        var target = new AE2StorageCellTarget("minecraft:overworld", 0L, 0,
                "minecraft:stone", "");
        assertTrue(settings.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, false, "80"));
        assertTrue(settings.configure(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, true, "90"));
        assertTrue(settings.configure(GOLD, OreProcessingExportSettings.Kind.MINED_ITEM, true, "400"));
        assertTrue(settings.configure(PRODUCT, OreProcessingExportSettings.Kind.PROCESSED_ITEM, true, "500"));
        settings.recordTransferred(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, 31);
        settings.recordTransferred(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 47);
        settings.recordTransferred(GOLD, OreProcessingExportSettings.Kind.MINED_ITEM, 53);
        assertTrue(settings.setCellTarget(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, target));
        var resources = new EnumMap<OreProcessingExportSettings.Kind, java.util.Collection<ResourceLocation>>(
                OreProcessingExportSettings.Kind.class);
        resources.put(OreProcessingExportSettings.Kind.MINED_ITEM, List.of(IRON, GOLD));
        resources.put(OreProcessingExportSettings.Kind.PROCESSED_ITEM, List.of(IRON, PRODUCT));

        assertTrue(settings.configureAll(resources, true, "1000"));

        assertTrue(settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).get(IRON).enabled());
        assertEquals("1000", settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).get(IRON).limitText());
        assertEquals("1000", settings.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM).get(PRODUCT).limitText());
        assertEquals("31", count(settings, OreProcessingExportSettings.Kind.MINED_ITEM, IRON));
        assertEquals("47", count(settings, OreProcessingExportSettings.Kind.PROCESSED_ITEM, IRON));
        assertEquals("53", count(settings, OreProcessingExportSettings.Kind.MINED_ITEM, GOLD));
        assertEquals(969, settings.quote(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, 5000));
        assertEquals(target, settings.cellTarget(IRON, OreProcessingExportSettings.Kind.MINED_ITEM));
    }

    @Test
    void fluidBulkUpdateDoesNotTouchEitherItemRuleFamily() {
        var settings = new OreProcessingExportSettings();
        for (var kind : List.of(OreProcessingExportSettings.Kind.MINED_ITEM,
                OreProcessingExportSettings.Kind.PROCESSED_ITEM, OreProcessingExportSettings.Kind.FLUID)) {
            settings.configure(IRON, kind, true, "100");
            settings.recordTransferred(IRON, kind, 20);
        }
        var resources = new EnumMap<OreProcessingExportSettings.Kind, java.util.Collection<ResourceLocation>>(
                OreProcessingExportSettings.Kind.class);
        resources.put(OreProcessingExportSettings.Kind.FLUID, List.of(WATER));

        assertTrue(settings.configureAll(resources, false, ""));

        assertFalse(settings.rules(OreProcessingExportSettings.Kind.FLUID).get(IRON).enabled());
        assertFalse(settings.rules(OreProcessingExportSettings.Kind.FLUID).get(WATER).enabled());
        assertTrue(settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).get(IRON).enabled());
        assertTrue(settings.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM).get(IRON).enabled());
        assertEquals("20", count(settings, OreProcessingExportSettings.Kind.FLUID, IRON));
        assertEquals("100", settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).get(IRON).limitText());
        assertEquals("100", settings.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM).get(IRON).limitText());
    }

    @Test
    void bulkUpdateRejectsInvalidAmountsOrOverflowBeforeChangingAnyRules() {
        var settings = new OreProcessingExportSettings();
        settings.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, true, "100");
        var tooMany = new java.util.LinkedHashSet<ResourceLocation>();
        tooMany.add(IRON);
        for (int index = 0; index < 1024; index++) {
            tooMany.add(ResourceLocation.fromNamespaceAndPath("test", "item_" + index));
        }
        var resources = new EnumMap<OreProcessingExportSettings.Kind, java.util.Collection<ResourceLocation>>(
                OreProcessingExportSettings.Kind.class);
        resources.put(OreProcessingExportSettings.Kind.MINED_ITEM, List.of(IRON));
        resources.put(OreProcessingExportSettings.Kind.PROCESSED_ITEM, tooMany);

        assertFalse(settings.configureAll(resources, false, "1.5"));
        assertFalse(settings.configureAll(resources, false, "1".repeat(257)));
        assertFalse(settings.configureAll(resources, false, ""));
        assertEquals("100", settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).get(IRON).limitText());
        assertTrue(settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).get(IRON).enabled());
        assertTrue(settings.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM).isEmpty());
    }

    @Test
    void bulkUpdatePreservesHugeExactTransferredCountAndSaveLoadState() {
        var settings = new OreProcessingExportSettings();
        settings.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, true, "");
        var huge = sonar.fluxnetworks.api.energy.BigNumber.scientific("1", "100000000000");
        settings.recordTransferredExact(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, huge);
        String originalCount = count(settings, OreProcessingExportSettings.Kind.MINED_ITEM, IRON);
        var resources = new EnumMap<OreProcessingExportSettings.Kind, java.util.Collection<ResourceLocation>>(
                OreProcessingExportSettings.Kind.class);
        resources.put(OreProcessingExportSettings.Kind.MINED_ITEM, List.of(IRON));

        assertTrue(settings.configureAll(resources, false, "1e100"));
        var restored = new OreProcessingExportSettings();
        restored.load(settings.save());

        var rule = restored.rules(OreProcessingExportSettings.Kind.MINED_ITEM).get(IRON);
        assertFalse(rule.enabled());
        assertEquals("1" + "0".repeat(100), rule.limitText());
        assertEquals(originalCount, count(restored, OreProcessingExportSettings.Kind.MINED_ITEM, IRON));
        assertEquals(settings.encodeRules(), restored.encodeRules());
        assertEquals(0, settings.quoteExact(IRON, OreProcessingExportSettings.Kind.MINED_ITEM,
                sonar.fluxnetworks.api.energy.BigNumber.valueOf(1L)).signum());
        assertTrue(restored.configureAll(resources, true, ""));
        assertEquals(originalCount, count(restored, OreProcessingExportSettings.Kind.MINED_ITEM, IRON));
        assertEquals(0, huge.compareTo(restored.quoteExact(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, huge)));
    }

    @Test
    void itemBatchDoesNotChangeFluidRulesAndCreatesZeroCountRulesForNewResources() {
        var settings = new OreProcessingExportSettings();
        settings.configure(WATER, OreProcessingExportSettings.Kind.FLUID, true, "250");
        settings.recordTransferred(WATER, OreProcessingExportSettings.Kind.FLUID, 75);
        String fluids = settings.encodeRules(OreProcessingExportSettings.Kind.FLUID);
        assertTrue(settings.configureAll(java.util.Map.of(
                OreProcessingExportSettings.Kind.MINED_ITEM, List.of(IRON),
                OreProcessingExportSettings.Kind.PROCESSED_ITEM, List.of(PRODUCT)), true, "50"));
        assertEquals(fluids, settings.encodeRules(OreProcessingExportSettings.Kind.FLUID));
        assertEquals("0", count(settings, OreProcessingExportSettings.Kind.MINED_ITEM, IRON));
        assertEquals("0", count(settings, OreProcessingExportSettings.Kind.PROCESSED_ITEM, PRODUCT));
    }

    @Test
    void legacyItemAliasAndMinedItemsShareOneBatchWithoutLosingCounters() {
        var settings = new OreProcessingExportSettings();
        settings.configure(IRON, OreProcessingExportSettings.Kind.ITEM, true, "100");
        settings.recordTransferred(IRON, OreProcessingExportSettings.Kind.ITEM, 37);
        assertTrue(settings.configureAll(java.util.Map.of(
                OreProcessingExportSettings.Kind.ITEM, List.of(IRON),
                OreProcessingExportSettings.Kind.MINED_ITEM, List.of(GOLD)), false, "200"));

        assertEquals(2, settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).size());
        assertEquals("37", count(settings, OreProcessingExportSettings.Kind.MINED_ITEM, IRON));
        assertEquals("0", count(settings, OreProcessingExportSettings.Kind.ITEM, GOLD));
        assertFalse(settings.rules(OreProcessingExportSettings.Kind.ITEM).get(IRON).enabled());
        assertEquals("200", settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).get(GOLD).limitText());
        assertTrue(settings.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM).isEmpty());
        assertTrue(settings.rules(OreProcessingExportSettings.Kind.FLUID).isEmpty());
    }

    @Test
    void invalidAmountsAndNullIdsLeaveAllNamespacesUnchanged() {
        var settings = new OreProcessingExportSettings();
        settings.configure(IRON, true, "100");
        settings.recordTransferred(IRON, 40);
        var resources = java.util.Map.of(OreProcessingExportSettings.Kind.MINED_ITEM, List.of(IRON, GOLD),
                OreProcessingExportSettings.Kind.PROCESSED_ITEM, List.of(PRODUCT));
        String original = settings.encodeRules();
        for (String invalid : new String[]{"-1", "1.5", "1e1000000", "abc", null}) {
            assertFalse(settings.configureAll(resources, false, invalid));
            assertEquals(original, settings.encodeRules());
            assertTrue(settings.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM).isEmpty());
        }
        assertFalse(settings.configureAll(java.util.Map.of(OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                java.util.Arrays.asList(PRODUCT, null)), true, "100"));
        assertEquals(original, settings.encodeRules());
    }

    private static String count(OreProcessingExportSettings settings, OreProcessingExportSettings.Kind kind,
                                ResourceLocation id) {
        for (String encoded : settings.encodeRules(kind).split(";")) {
            String[] fields = encoded.split(",", -1);
            if (fields[0].equals(id.toString())) return fields[3];
        }
        throw new AssertionError("Missing rule: " + kind + " " + id);
    }
}
