package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class AE2ExactAmountSyncTest {
    private static final DataComponentType<CompoundTag> CONTENTS =
            DataComponentType.<CompoundTag>builder().persistent(CompoundTag.CODEC).build();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void aggregatesTheSameResourceAcrossOutputInventoriesByKind() {
        ResourceLocation iron = ResourceLocation.parse("minecraft:iron_ingot");
        Map<AE2ExactAmountSync.ExactKey, BigNumber> totals = new HashMap<>();

        AE2ExactAmountSync.addEntries(totals, "item",
                List.of(new AbsoluteMiningInventory.ExactEntry(iron, BigNumber.valueOf(12L))));
        AE2ExactAmountSync.addEntries(totals, "item",
                List.of(new AbsoluteMiningInventory.ExactEntry(iron, BigNumber.valueOf(30L))));
        AE2ExactAmountSync.addEntries(totals, "fluid",
                List.of(new AbsoluteMiningInventory.ExactEntry(iron, BigNumber.valueOf(5L))));

        assertEquals(0, BigNumber.valueOf(42L).compareTo(
                totals.get(new AE2ExactAmountSync.ExactKey("item", iron.toString()))));
        assertEquals(0, BigNumber.valueOf(5L).compareTo(
                totals.get(new AE2ExactAmountSync.ExactKey("fluid", iron.toString()))));
    }

    @Test
    void exactTerminalSyncAggregationDoesNotNarrowAmountsToLong() {
        ResourceLocation iron = ResourceLocation.parse("minecraft:iron_ingot");
        BigNumber huge = BigNumber.scientific("1", "100");
        Map<AE2ExactAmountSync.ExactKey, BigNumber> totals = new HashMap<>();

        AE2ExactAmountSync.addEntries(totals, "item", List.of(
                new AbsoluteMiningInventory.ExactEntry(iron, huge),
                new AbsoluteMiningInventory.ExactEntry(iron, huge)));

        BigNumber expected = huge.deepCopy().add(huge.deepCopy());
        assertEquals(0, expected.compareTo(
                totals.get(new AE2ExactAmountSync.ExactKey("item", iron.toString()))));
        assertEquals(0, BigNumber.scientific("2", "100").compareTo(expected));
    }

    @Test
    void snapshotAndClientCachePreserveExpandedExponentAndRawCalculation() {
        var iron = AEItemKey.of(Items.IRON_INGOT);
        BigNumber amount = BigNumber.scientific("1.234567890123456789", "1234567890123456789012345678901234567890");
        var snapshot = AE2ExactAmountSync.createSnapshot(Map.of(AE2ExactAmountSync.key(iron), amount));
        CompoundTag entry = snapshot.payload().getList("entries", Tag.TAG_COMPOUND).getCompound(0);
        assertEquals(AE2ExactAmountDisplay.formatExpanded(amount, 1), entry.getString("exact"));
        assertEquals(amount.toCalculationString(), entry.getString("storage"));
        int container = 982;
        com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client.AE2ExactAmountClientCache.accept(
                container, snapshot.payload());
        try {
            var cached = com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client.AE2ExactAmountClientCache.get(
                    container, iron);
            assertEquals(entry.getString("exact"), cached.exact());
            assertEquals(amount.toCalculationString(), cached.storage());
        } finally {
            com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client.AE2ExactAmountClientCache.clear(container);
        }
    }

    @Test
    void calculationChangesRefreshSignatureAndClientCacheEvenWhenScientificSummaryDoesNotChange() {
        AEItemKey iron = AEItemKey.of(Items.IRON_INGOT);
        BigNumber first = BigNumber.fromExponentDigit("1.234567890123456789", 0, 100, 1L);
        first.setM(0, 1L);
        BigNumber second = first.deepCopy();
        second.setM(0, 2L);
        assertEquals(first.toScientificString(), second.toScientificString());
        assertNotEquals(first.toCalculationString(), second.toCalculationString());
        var initial = AE2ExactAmountSync.createSnapshot(Map.of(AE2ExactAmountSync.key(iron), first));
        var updated = AE2ExactAmountSync.createSnapshot(Map.of(AE2ExactAmountSync.key(iron), second));
        assertNotEquals(initial.signature(), updated.signature());
        int container = 983;
        try {
            com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client.AE2ExactAmountClientCache.accept(
                    container, initial.payload());
            assertEquals(first.toCalculationString(),
                    com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client.AE2ExactAmountClientCache.get(
                            container, iron).storage());
            com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client.AE2ExactAmountClientCache.accept(
                    container, updated.payload());
            assertEquals(second.toCalculationString(),
                    com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client.AE2ExactAmountClientCache.get(
                            container, iron).storage());
        } finally {
            com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client.AE2ExactAmountClientCache.clear(container);
        }
    }

    @Test
    void realDysonItemAndFluidCellsSupplyTheSnapshotBeyondLong() {
        var item = new DysonStorageCellInventory(new ItemStack(Items.STICK), null,
                DysonStorageCellInventory.Kind.ITEM, false, CONTENTS);
        var fluid = new DysonStorageCellInventory(new ItemStack(Items.STICK), null,
                DysonStorageCellInventory.Kind.FLUID, true, CONTENTS);
        item.insertExact(ResourceLocation.parse("minecraft:iron_ingot"),
                BigNumber.scientific("3.5", "100"), false);
        fluid.insertExact(ResourceLocation.parse("minecraft:water"),
                BigNumber.scientific("2.5", "100"), false);

        var totals = AE2ExactAmountSync.collectMountedAmounts(List.of(item, fluid), Map.of());
        var snapshot = AE2ExactAmountSync.createSnapshot(totals);
        var entries = snapshot.payload().getList("entries", Tag.TAG_COMPOUND);

        assertEquals(2, entries.size());
        assertEquals("fluid", entries.getCompound(0).getString("kind"));
        assertEquals("2.5E97", entries.getCompound(0).getString("compact"));
        assertEquals("2.5E97 B", entries.getCompound(0).getString("exact"));
        assertEquals("3.5E100", entries.getCompound(1).getString("compact"));
    }

    @Test
    void ordinaryThirdPartyStorageNeverCreatesAnExactOverride() {
        MEStorage ordinary = storage(Map.of(AEItemKey.of(Items.IRON_INGOT), Long.MAX_VALUE));
        assertTrue(AE2ExactAmountSync.collectMountedAmounts(List.of(ordinary), Map.of()).isEmpty());
    }

    @Test
    void sameKeyOrdinaryContributionIsAddedWithoutUsingNativeWindowAsTheDysonAmount() {
        AEKey iron = AEItemKey.of(Items.IRON_INGOT);
        MEStorage dyson = storage(Map.of(iron, Long.MAX_VALUE / 4));
        MEStorage ordinary = storage(Map.of(iron, 37L, AEItemKey.of(Items.DIAMOND), Long.MAX_VALUE));
        var key = AE2ExactAmountSync.key(iron);
        BigNumber exact = BigNumber.scientific("3.5", "25");
        var source = new AE2ExactAmountSync.ExactSource(dyson, Map.of(key, exact));
        var totals = AE2ExactAmountSync.collectMountedAmounts(List.of(dyson, ordinary), Map.of(dyson, source));

        assertEquals(1, totals.size());
        assertEquals(0, exact.deepCopy().add(BigNumber.valueOf(37L)).compareTo(totals.get(key)));
        assertEquals(0, BigNumber.scientific("3.5", "25").compareTo(exact));
        assertFalse(totals.containsKey(AE2ExactAmountSync.key(AEItemKey.of(Items.DIAMOND))));
    }

    @Test
    void filteredOrUnmountedSourceDoesNotOverrideVisibleThirdPartyStock() {
        AEKey iron = AEItemKey.of(Items.IRON_INGOT);
        MEStorage hidden = storage(Map.of());
        MEStorage unmounted = storage(Map.of(iron, Long.MAX_VALUE / 4));
        MEStorage ordinary = storage(Map.of(iron, 23L));
        var amounts = Map.of(AE2ExactAmountSync.key(iron), BigNumber.scientific("1", "100"));
        var sources = Map.of(hidden, new AE2ExactAmountSync.ExactSource(hidden, amounts),
                unmounted, new AE2ExactAmountSync.ExactSource(unmounted, amounts));
        assertTrue(AE2ExactAmountSync.collectMountedAmounts(List.of(hidden, ordinary), sources).isEmpty());
    }

    @Test
    void componentVariantsNeverMatchAnIdOnlyDysonEntry() {
        ItemStack named = new ItemStack(Items.IRON_INGOT);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("different variant"));
        AEKey variant = AEItemKey.of(named);
        MEStorage mounted = storage(Map.of(variant, 1L));
        var plain = AE2ExactAmountSync.key(AEItemKey.of(Items.IRON_INGOT));
        var source = new AE2ExactAmountSync.ExactSource(mounted,
                Map.of(plain, BigNumber.scientific("1", "100")));
        assertTrue(AE2ExactAmountSync.collectMountedAmounts(List.of(mounted), Map.of(mounted, source)).isEmpty());
    }

    @Test
    void multipleDysonWindowsAreSummedExactlyAndDuplicateSourceIsCountedOnce() {
        AEKey water = AEFluidKey.of(Fluids.WATER);
        var key = AE2ExactAmountSync.key(water);
        MEStorage first = storage(Map.of(water, Long.MAX_VALUE / 4));
        MEStorage duplicate = storage(Map.of(water, Long.MAX_VALUE / 4));
        MEStorage second = storage(Map.of(water, Long.MAX_VALUE / 4));
        Object identity = new Object();
        var firstSource = new AE2ExactAmountSync.ExactSource(identity,
                Map.of(key, BigNumber.scientific("1", "100")));
        var secondSource = new AE2ExactAmountSync.ExactSource(second,
                Map.of(key, BigNumber.scientific("2", "100")));
        var totals = AE2ExactAmountSync.collectMountedAmounts(
                List.of(first, duplicate, second, first),
                Map.of(first, firstSource, duplicate, firstSource, second, secondSource));
        assertEquals(0, BigNumber.scientific("3", "100").compareTo(totals.get(key)));
    }

    private static MEStorage storage(Map<AEKey, Long> values) {
        return new MEStorage() {
            @Override
            public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
                throw new AssertionError("Display synchronization must not insert");
            }

            @Override
            public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
                throw new AssertionError("Display synchronization must not extract");
            }

            @Override
            public void getAvailableStacks(KeyCounter out) {
                values.forEach(out::add);
            }

            @Override
            public KeyCounter getAvailableStacks() {
                throw new AssertionError("Use the filtered mounted storage listing");
            }

            @Override
            public Component getDescription() {
                return Component.literal("test storage");
            }
        };
    }
}
