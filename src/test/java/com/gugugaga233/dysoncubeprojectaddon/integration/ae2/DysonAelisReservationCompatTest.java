package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.me.storage.MEInventoryHandler;
import appeng.me.storage.NetworkStorage;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonAelisReservationCompatTest {
    private static final DataComponentType<CompoundTag> CONTENTS =
            DataComponentType.<CompoundTag>builder().persistent(CompoundTag.CODEC).build();
    private static final IActionSource SOURCE = IActionSource.empty();
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");

    @Test
    void reservationAvailabilityMatchesTheAdvertisedWindowWhenFluxAbsorbsSubtraction() {
        ItemStack stack = stack(IRON, BigNumber.scientific("1", "100"));
        DysonStorageCellInventory cell = cell(stack, DysonStorageCellInventory.Kind.ITEM);
        AEKey key = AEItemKey.of(Items.IRON_INGOT);
        KeyCounter snapshot = cell.getAvailableStacks();
        CompoundTag before = stack.get(CONTENTS).copy();

        assertEquals(Long.MAX_VALUE, cell.extract(key, Long.MAX_VALUE, Actionable.SIMULATE, SOURCE));
        assertEquals(0L, DysonAelisReservationCompat.availability(() ->
                cell.extract(key, 64L, Actionable.MODULATE, SOURCE)));
        assertEquals(before, stack.get(CONTENTS));
        long available = DysonAelisReservationCompat.availability(
                () -> cell.extract(key, Long.MAX_VALUE, Actionable.SIMULATE, SOURCE));

        assertEquals(MiningPortMEStorage.OPERATIONAL_WINDOW, available);
        assertEquals(snapshot.get(key), available);
        assertEquals(before, stack.get(CONTENTS));
        assertFalse(DysonAelisReservationCompat.active());
    }

    @Test
    void submissionAllowsAnAbsorbedFiniteDebitAndKeepsTheExactIoPathStrict() {
        BigNumber huge = BigNumber.scientific("1", "100");
        ItemStack stack = stack(IRON, huge);
        DysonStorageCellInventory cell = cell(stack, DysonStorageCellInventory.Kind.ITEM);
        AEKey key = AEItemKey.of(Items.IRON_INGOT);
        long revision = stack.get(CONTENTS).getLong("revision");

        DysonAelisReservationCompat.submission(() -> {
            assertEquals(64L, cell.extract(key, 64L, Actionable.SIMULATE, SOURCE));
            assertEquals(revision, stack.get(CONTENTS).getLong("revision"));
            assertEquals(64L, cell.extract(key, 64L, Actionable.MODULATE, SOURCE));
            assertEquals(0, cell.extractExact(IRON, BigNumber.valueOf(64L), false).signum());
            return null;
        });

        assertTrue(stack.get(CONTENTS).getLong("revision") > revision);
        assertEquals(0, huge.compareTo(cell.exactEntries().getFirst().amount()));
        assertEquals(0, huge.compareTo(cell(stack, cell.kind()).getTotalAmount()));
        assertEquals(64L, cell.extract(key, 64L, Actionable.MODULATE, SOURCE));
    }

    @Test
    void realShortageReturnsOnlyExistingStockAndNeverManufacturesTheMissingAmount() {
        ItemStack stack = stack(IRON, BigNumber.valueOf(5L));
        DysonStorageCellInventory cell = cell(stack, DysonStorageCellInventory.Kind.ITEM);
        AEKey key = AEItemKey.of(Items.IRON_INGOT);

        assertEquals(5L, DysonAelisReservationCompat.availability(
                () -> cell.extract(key, Long.MAX_VALUE, Actionable.SIMULATE, SOURCE)));
        DysonAelisReservationCompat.submission(() -> {
            assertEquals(5L, cell.extract(key, 8L, Actionable.SIMULATE, SOURCE));
            assertEquals(5L, cell.extract(key, 8L, Actionable.MODULATE, SOURCE));
            assertEquals(0L, cell.extract(key, 8L, Actionable.MODULATE, SOURCE));
            return null;
        });
        assertEquals(0, cell(stack, cell.kind()).getStoredTypeCount());
    }

    @Test
    void aChangedBackingStackIsRecheckedBeforeSubmission() {
        ItemStack stack = stack(IRON, BigNumber.valueOf(10L));
        DysonStorageCellInventory first = cell(stack, DysonStorageCellInventory.Kind.ITEM);
        DysonStorageCellInventory second = cell(stack, first.kind());
        AEKey key = AEItemKey.of(Items.IRON_INGOT);

        assertEquals(10L, DysonAelisReservationCompat.availability(
                () -> first.extract(key, Long.MAX_VALUE, Actionable.SIMULATE, SOURCE)));
        assertEquals(10L, second.extract(key, 10L, Actionable.MODULATE, SOURCE));
        assertEquals(0L, DysonAelisReservationCompat.submission(
                () -> first.extract(key, 10L, Actionable.MODULATE, SOURCE)));
    }

    @Test
    void finiteExtractionDoesNotConsumeAnUnreturnedFraction() {
        DysonStorageCellInventory cell = cell(stack(IRON, new BigNumber("1.5")),
                DysonStorageCellInventory.Kind.ITEM);
        AEKey key = AEItemKey.of(Items.IRON_INGOT);

        assertEquals(1L, DysonAelisReservationCompat.submission(
                () -> cell.extract(key, 10L, Actionable.MODULATE, SOURCE)));
        assertEquals(0, new BigNumber("0.5").compareTo(cell.getTotalAmount()));
        assertEquals(0L, DysonAelisReservationCompat.submission(
                () -> cell.extract(key, 10L, Actionable.MODULATE, SOURCE)));
    }

    @Test
    void sourceWrapperRestrictionsAndAggregatedWindowsRemainInForce() {
        DysonStorageCellInventory first = cell(stack(IRON, BigNumber.scientific("1", "100")),
                DysonStorageCellInventory.Kind.ITEM);
        DysonStorageCellInventory second = cell(stack(IRON, BigNumber.valueOf(37L)), first.kind());
        MEInventoryHandler restricted = new MEInventoryHandler(first);
        restricted.setExtractFiltering(true, true);
        restricted.setAllowExtraction(false);
        NetworkStorage network = new NetworkStorage();
        network.mount(0, restricted);
        network.mount(0, second);
        AEKey key = AEItemKey.of(Items.IRON_INGOT);

        assertEquals(37L, DysonAelisReservationCompat.availability(
                () -> network.extract(key, Long.MAX_VALUE, Actionable.SIMULATE, SOURCE)));
        assertEquals(0L, DysonAelisReservationCompat.submission(
                () -> restricted.extract(key, 1L, Actionable.MODULATE, SOURCE)));
        restricted.setAllowExtraction(true);
        long advertised = MiningPortMEStorage.OPERATIONAL_WINDOW + 37L;
        assertEquals(advertised, DysonAelisReservationCompat.availability(
                () -> network.extract(key, Long.MAX_VALUE, Actionable.SIMULATE, SOURCE)));
        assertEquals(advertised, DysonAelisReservationCompat.submission(
                () -> network.extract(key, advertised, Actionable.MODULATE, SOURCE)));
        assertEquals(0, BigNumber.valueOf(37L).compareTo(second.getTotalAmount()));
    }

    @Test
    void fluidAmountsRemainInMillibucketsAndWrongKeysNeverMatch() {
        ResourceLocation water = ResourceLocation.parse("minecraft:water");
        DysonStorageCellInventory cell = cell(stack(water, BigNumber.scientific("2", "100")),
                DysonStorageCellInventory.Kind.FLUID);
        assertEquals(MiningPortMEStorage.OPERATIONAL_WINDOW,
                DysonAelisReservationCompat.availability(() -> cell.extract(
                        AEFluidKey.of(Fluids.WATER), Long.MAX_VALUE, Actionable.SIMULATE, SOURCE)));
        assertEquals(1000L, DysonAelisReservationCompat.submission(() -> cell.extract(
                AEFluidKey.of(Fluids.WATER), 1000L, Actionable.MODULATE, SOURCE)));
        assertEquals(0L, DysonAelisReservationCompat.submission(() -> cell.extract(
                AEItemKey.of(Items.WATER_BUCKET), 1L, Actionable.MODULATE, SOURCE)));

        ItemStack named = new ItemStack(Items.IRON_INGOT);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("different variant"));
        DysonStorageCellInventory items = cell(stack(IRON, BigNumber.scientific("1", "100")),
                DysonStorageCellInventory.Kind.ITEM);
        assertEquals(0L, DysonAelisReservationCompat.submission(() -> items.extract(
                AEItemKey.of(named), 1L, Actionable.MODULATE, SOURCE)));
        assertEquals(0L, DysonAelisReservationCompat.submission(() -> items.extract(
                AEItemKey.of(Items.DIAMOND), 1L, Actionable.MODULATE, SOURCE)));
    }

    @Test
    void nestedScopesRestoreTheQueryLimitAndAlwaysCleanUpAfterFailure() {
        assertFalse(DysonAelisReservationCompat.active());
        DysonAelisReservationCompat.submission(() -> {
            assertEquals(Long.MAX_VALUE, DysonAelisReservationCompat.extractionLimit(Long.MAX_VALUE));
            assertThrows(IllegalStateException.class, () -> DysonAelisReservationCompat.availability(() -> {
                assertEquals(MiningPortMEStorage.OPERATIONAL_WINDOW,
                        DysonAelisReservationCompat.extractionLimit(Long.MAX_VALUE));
                throw new IllegalStateException("query failed");
            }));
            assertEquals(Long.MAX_VALUE, DysonAelisReservationCompat.extractionLimit(Long.MAX_VALUE));
            return null;
        });
        assertThrows(IllegalStateException.class, () -> DysonAelisReservationCompat.submission(() -> {
            throw new IllegalStateException("submission failed");
        }));
        assertFalse(DysonAelisReservationCompat.active());
    }

    @Test
    void optionalMixinConfigIsRegisteredWithoutAddingARequiredDependency() throws IOException {
        String configuration = resource("dysoncubeproject_addon_aelis.mixins.json");
        String metadata = resource("META-INF/neoforge.mods.toml");
        assertTrue(configuration.contains("\"required\": false"));
        assertTrue(configuration.contains("InfiniteStorageSupportReservationMixin"));
        assertTrue(configuration.contains("ManualCraftingReservationSubmitMixin"));
        assertTrue(metadata.contains("config = \"dysoncubeproject_addon_aelis.mixins.json\""));
        assertFalse(metadata.contains("modId = \"appliedenhancements\""));
    }

    @Test
    @EnabledIfSystemProperty(named = "dyson.aelis.compatJar", matches = ".+")
    void installedAelisLedgerStillRejectsCompetingReservationsAndRealShortages() throws Exception {
        URL jar = Path.of(System.getProperty("dyson.aelis.compatJar")).toUri().toURL();
        try (var loader = new URLClassLoader(new URL[] {jar}, getClass().getClassLoader())) {
            Class<?> type = loader.loadClass("com.appliedenhancements.runtime.InventoryReservationLedger");
            var constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            Object ledger = constructor.newInstance();
            var acquire = type.getDeclaredMethod("tryAcquire", Map.class, Map.class);
            acquire.setAccessible(true);
            AEKey key = AEItemKey.of(Items.IRON_INGOT);
            DysonStorageCellInventory huge = cell(stack(IRON, BigNumber.scientific("1", "100")),
                    DysonStorageCellInventory.Kind.ITEM);
            long before = huge.extract(key, Long.MAX_VALUE, Actionable.SIMULATE, SOURCE);
            assertEquals(Long.MAX_VALUE, before);
            try (var reservation = (AutoCloseable) acquire.invoke(ledger, Map.of(key, before), Map.of(key, 64L))) {
                assertNotNull(reservation);
                assertNull(acquire.invoke(ledger, Map.of(key, before), Map.of(key, before)));
            }

            long available = DysonAelisReservationCompat.availability(
                    () -> huge.extract(key, Long.MAX_VALUE, Actionable.SIMULATE, SOURCE));
            assertEquals(MiningPortMEStorage.OPERATIONAL_WINDOW, available);
            AutoCloseable first = (AutoCloseable) acquire.invoke(
                    ledger, Map.of(key, available), Map.of(key, 64L));
            assertNotNull(first);
            assertNull(acquire.invoke(ledger, Map.of(key, available), Map.of(key, available)));
            assertEquals(64L, DysonAelisReservationCompat.submission(
                    () -> huge.extract(key, 64L, Actionable.MODULATE, SOURCE)));
            first.close();
            AutoCloseable released = (AutoCloseable) acquire.invoke(
                    ledger, Map.of(key, available), Map.of(key, available));
            assertNotNull(released);
            released.close();

            DysonStorageCellInventory finite = cell(stack(IRON, BigNumber.valueOf(5L)), huge.kind());
            long physical = DysonAelisReservationCompat.availability(
                    () -> finite.extract(key, Long.MAX_VALUE, Actionable.SIMULATE, SOURCE));
            assertNull(acquire.invoke(ledger, Map.of(key, physical), Map.of(key, 6L)));
            AutoCloseable reserved = (AutoCloseable) acquire.invoke(
                    ledger, Map.of(key, physical), Map.of(key, 3L));
            assertNotNull(reserved);
            assertNull(acquire.invoke(ledger, Map.of(key, physical), Map.of(key, 3L)));
            reserved.close();
        }
    }

    private static ItemStack stack(ResourceLocation id, BigNumber amount) {
        CompoundTag contents = new CompoundTag();
        DysonStorageCellInventory.saveEntries(contents, Map.of(id, amount));
        ItemStack stack = new ItemStack(Items.STONE);
        stack.set(CONTENTS, contents);
        return stack;
    }

    private static DysonStorageCellInventory cell(ItemStack stack, DysonStorageCellInventory.Kind kind) {
        return new DysonStorageCellInventory(stack, null, kind, false, CONTENTS);
    }

    private static String resource(String path) throws IOException {
        try (var stream = DysonAelisReservationCompatTest.class.getClassLoader().getResourceAsStream(path)) {
            if (stream == null) throw new IOException("Missing resource: " + path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
