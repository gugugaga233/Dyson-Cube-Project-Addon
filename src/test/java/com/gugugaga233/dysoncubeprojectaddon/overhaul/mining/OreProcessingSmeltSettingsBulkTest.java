package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingSmeltSettingsBulkTest {
    private static final ResourceLocation IRON = BuiltInRegistries.ITEM.getKey(Items.IRON_ORE);
    private static final ResourceLocation DEEPSLATE = BuiltInRegistries.ITEM.getKey(Items.DEEPSLATE_IRON_ORE);
    private static final ResourceLocation GOLD = BuiltInRegistries.ITEM.getKey(Items.GOLD_ORE);
    private static final ResourceLocation RAW_IRON = BuiltInRegistries.ITEM.getKey(Items.RAW_IRON);
    private static final TagKey<Item> ORES = TagKey.create(Registries.ITEM, ResourceLocation.parse("c:ores"));
    private static final TagKey<Item> IRON_ORES = TagKey.create(Registries.ITEM,
            ResourceLocation.parse("c:ores/iron"));

    @Test
    void allInputsApplyTheSameLimitButKeepIndependentProcessedCounts() {
        var settings = new OreProcessingSmeltSettings();
        settings.configure(IRON, OreProcessingSmeltSettings.Mode.ALL, "");
        settings.configure(GOLD, OreProcessingSmeltSettings.Mode.ALL, "");
        settings.recordProcessed(IRON, BigNumber.valueOf(7));
        settings.recordProcessed(GOLD, BigNumber.valueOf(2));

        assertEquals(3, settings.configureMatching(List.of(IRON, GOLD, RAW_IRON, IRON), "",
                OreProcessingSmeltSettings.Mode.LIMITED, "10"));
        assertEquals("7", settings.rule(IRON).processed());
        assertEquals("2", settings.rule(GOLD).processed());
        assertEquals("0", settings.rule(RAW_IRON).processed());
        assertEquals(0, BigNumber.valueOf(3).compareTo(settings.quote(IRON, BigNumber.valueOf(100))));
        assertEquals(0, BigNumber.valueOf(8).compareTo(settings.quote(GOLD, BigNumber.valueOf(100))));
        assertEquals(0, BigNumber.valueOf(10).compareTo(settings.quote(RAW_IRON, BigNumber.valueOf(100))));
        var restored = new OreProcessingSmeltSettings();
        restored.load(settings.save());
        assertEquals(settings.encodeRules(), restored.encodeRules());
    }

    @Test
    void actualItemTagsMatchMembershipRatherThanNamesAndStayWithinAuthoritativeInputs() throws Exception {
        try (var tags = new TestItemTags()) {
            tags.bind(ORES, Items.IRON_ORE, Items.DEEPSLATE_IRON_ORE, Items.GOLD_ORE);
            tags.bind(IRON_ORES, Items.IRON_ORE, Items.DEEPSLATE_IRON_ORE);
            var settings = new OreProcessingSmeltSettings();
            settings.configureAll(List.of(IRON, GOLD, RAW_IRON), OreProcessingSmeltSettings.Mode.OFF, "");

            assertEquals(1, settings.configureMatching(List.of(IRON, GOLD, RAW_IRON), " #c:ores/iron ",
                    OreProcessingSmeltSettings.Mode.ALL, ""));
            assertEquals(OreProcessingSmeltSettings.Mode.ALL, settings.rule(IRON).mode());
            assertEquals(OreProcessingSmeltSettings.Mode.OFF, settings.rule(GOLD).mode());
            assertEquals(OreProcessingSmeltSettings.Mode.OFF, settings.rule(RAW_IRON).mode());
            assertFalse(settings.configuredItems().contains(DEEPSLATE));
            assertEquals(2, settings.configureMatching(List.of(IRON, GOLD, RAW_IRON), "c:ores",
                    OreProcessingSmeltSettings.Mode.LIMITED, "20"));
            assertEquals("20", settings.rule(GOLD).limit());
            assertEquals(OreProcessingSmeltSettings.Mode.OFF, settings.rule(RAW_IRON).mode());
        }
    }

    @Test
    void individualOverridesRemainIndependentAfterBulkUpdates() {
        var settings = new OreProcessingSmeltSettings();
        assertTrue(settings.configureAll(List.of(IRON, GOLD), OreProcessingSmeltSettings.Mode.ALL, ""));
        settings.recordProcessed(IRON, BigNumber.valueOf(9));
        assertTrue(settings.configure(IRON, OreProcessingSmeltSettings.Mode.OFF, ""));
        assertEquals(0, settings.quote(IRON, BigNumber.valueOf(100)).signum());
        assertEquals(0, BigNumber.valueOf(100).compareTo(settings.quote(GOLD, BigNumber.valueOf(100))));
        assertEquals("9", settings.rule(IRON).processed());
        assertTrue(settings.configureAll(List.of(IRON, GOLD), OreProcessingSmeltSettings.Mode.ALL, ""));
        assertEquals("9", settings.rule(IRON).processed());
    }

    @Test
    void loweredLimitDoesNotEraseProcessedHistoryOnReconfigurationOrReload() {
        var settings = new OreProcessingSmeltSettings();
        settings.configure(IRON, OreProcessingSmeltSettings.Mode.ALL, "");
        settings.recordProcessed(IRON, BigNumber.valueOf(20));
        assertTrue(settings.configureAll(List.of(IRON), OreProcessingSmeltSettings.Mode.LIMITED, "5"));
        assertEquals(0, settings.quote(IRON, BigNumber.valueOf(100)).signum());
        var restored = new OreProcessingSmeltSettings();
        restored.load(settings.save());
        assertEquals("20", restored.rule(IRON).processed());
        assertTrue(restored.configureAll(List.of(IRON), OreProcessingSmeltSettings.Mode.ALL, ""));
        restored.recordProcessed(IRON, BigNumber.valueOf(3));
        assertEquals("23", restored.rule(IRON).processed());
        assertTrue(restored.reset(IRON));
        assertEquals("0", restored.rule(IRON).processed());
    }

    @Test
    void bulkValidationRejectsTheWholeRequestBeforeChangingAnyRule() {
        var settings = new OreProcessingSmeltSettings();
        settings.configure(IRON, OreProcessingSmeltSettings.Mode.ALL, "");
        settings.recordProcessed(IRON, BigNumber.valueOf(7));
        String original = settings.encodeRules();
        for (String invalid : new String[]{null, "", "-1", "1.5", "1e1000000", "abc", "1".repeat(257)}) {
            assertFalse(settings.configureAll(List.of(IRON, GOLD), OreProcessingSmeltSettings.Mode.LIMITED, invalid));
            assertEquals(original, settings.encodeRules());
        }
        assertFalse(settings.configureAll(Arrays.asList(IRON, null), OreProcessingSmeltSettings.Mode.OFF, ""));
        assertFalse(settings.configureAll(List.of(IRON), null, ""));
        assertFalse(settings.configureAll(List.of(), OreProcessingSmeltSettings.Mode.OFF, ""));
        assertFalse(settings.configureAll(null, OreProcessingSmeltSettings.Mode.OFF, ""));
        assertEquals(original, settings.encodeRules());
        List<ResourceLocation> tooMany = new ArrayList<>();
        for (int index = 0; index < 1024; index++) {
            tooMany.add(ResourceLocation.fromNamespaceAndPath("test", "ore_" + index));
        }
        assertFalse(settings.configureAll(tooMany, OreProcessingSmeltSettings.Mode.OFF, ""));
        assertEquals(original, settings.encodeRules());
    }

    @Test
    void invalidOrNonmatchingTagsNeverFallBackToUpdatingAllInputs() throws Exception {
        try (var tags = new TestItemTags()) {
            tags.bind(ORES, Items.IRON_ORE);
            var settings = new OreProcessingSmeltSettings();
            settings.configure(IRON, OreProcessingSmeltSettings.Mode.ALL, "");
            String original = settings.encodeRules();
            for (String invalid : new String[]{null, "#", "NOT A TAG", "missing:ores", "c:ore", "x".repeat(257)}) {
                assertEquals(0, settings.configureMatching(List.of(IRON, GOLD), invalid,
                        OreProcessingSmeltSettings.Mode.OFF, ""));
                assertEquals(original, settings.encodeRules());
            }
            assertEquals(0, settings.configureMatching(List.of(GOLD), "c:ores",
                    OreProcessingSmeltSettings.Mode.OFF, ""));
            assertEquals(original, settings.encodeRules());
        }
    }

    @Test
    void scientificLimitAndZeroQuotaSurviveBulkSaveLoad() {
        var settings = new OreProcessingSmeltSettings();
        assertTrue(settings.configureAll(List.of(IRON, GOLD), OreProcessingSmeltSettings.Mode.LIMITED, "1e10000"));
        var restored = new OreProcessingSmeltSettings();
        restored.load(settings.save());
        assertEquals("1e10000", restored.rule(GOLD).limit());
        var available = BigNumber.scientific("1", "10000");
        assertEquals(0, available.compareTo(restored.quote(GOLD, available)));
        assertTrue(restored.configureAll(List.of(IRON, GOLD), OreProcessingSmeltSettings.Mode.LIMITED, "0"));
        assertEquals(0, restored.quote(IRON, available).signum());
        assertEquals(0, restored.quote(GOLD, available).signum());
    }

    private static final class TestItemTags implements AutoCloseable {
        private final Field registryTags;
        private final Object originalRegistryTags;
        private final Map<TagKey<Item>, List<Holder<Item>>> original = new LinkedHashMap<>();
        private final Map<TagKey<Item>, List<Holder<Item>>> configured = new LinkedHashMap<>();

        private TestItemTags() throws Exception {
            registryTags = MappedRegistry.class.getDeclaredField("tags");
            registryTags.setAccessible(true);
            originalRegistryTags = registryTags.get(BuiltInRegistries.ITEM);
            BuiltInRegistries.ITEM.getTags().forEach(pair -> {
                List<Holder<Item>> members = new ArrayList<>();
                pair.getSecond().forEach(members::add);
                original.put(pair.getFirst(), List.copyOf(members));
            });
            configured.putAll(original);
        }

        private void bind(TagKey<Item> tag, Item... items) {
            List<Holder<Item>> members = new ArrayList<>();
            for (Item item : items) members.add(item.builtInRegistryHolder());
            configured.put(tag, members);
            BuiltInRegistries.ITEM.bindTags(configured);
        }

        @Override
        public void close() throws Exception {
            try {
                BuiltInRegistries.ITEM.bindTags(original);
            } finally {
                registryTags.set(BuiltInRegistries.ITEM, originalRegistryTags);
            }
        }
    }
}
