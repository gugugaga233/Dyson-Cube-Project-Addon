package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.*;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.PlanetaryLightningBuffer;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningHubAE2LightningTestFixture;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.component.DataComponents;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class AE2ExportStorageTargetsTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation WATER = ResourceLocation.parse("minecraft:water");
    private static final DataComponentType<CompoundTag> CONTENTS =
            DataComponentType.<CompoundTag>builder().persistent(CompoundTag.CODEC).build();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void legacyDysonTargetEnumerationIsReadOnlyAndSelectionPersistsItsIdentity() {
        AtomicInteger saves = new AtomicInteger();
        ItemStack stack = new ItemStack(Items.STONE);
        DysonStorageCellInventory legacy = new DysonStorageCellInventory(stack, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true, CONTENTS);
        var destination = AE2ExportStorageTargets.createDestination(
                "minecraft:overworld", BlockPos.asLong(10, 64, 20), 0, "minecraft:stone",
                legacy, legacy, 0);

        assertNotNull(destination);
        assertEquals("", destination.target().identity());
        assertFalse(stack.getOrDefault(CONTENTS, new CompoundTag()).contains("batchIdentity"));
        assertEquals(0, saves.get());

        var hub = new MiningHubAE2LightningTestFixture(new PlanetaryLightningBuffer());
        try {
            CosmicMiningHubBlockEntity.setAE2CellTargetHandlers(ignored -> "",
                    (ignored, selected) -> AE2ExportStorageTargets.bind(List.of(destination), selected));
            assertTrue(hub.configureAE2CellTarget(IRON.toString(), OreProcessingExportSettings.Kind.MINED_ITEM,
                    destination.target().encode()));

            AE2StorageCellTarget bound = hub.getAE2ExportSettings().cellTarget(
                    IRON, OreProcessingExportSettings.Kind.MINED_ITEM);
            assertNotNull(bound);
            UUID identity = UUID.fromString(bound.identity());
            assertEquals(identity, legacy.existingBatchIdentity());
            assertEquals(identity, stack.get(CONTENTS).getUUID("batchIdentity"));
            assertEquals(1, saves.get());

            var rebound = AE2ExportStorageTargets.createDestination(
                    bound.dimension(), bound.position(), bound.slot(), bound.itemId(), legacy, legacy, 0);
            assertEquals(bound, AE2ExportStorageTargets.bind(List.of(rebound), bound));
            assertEquals(1, saves.get());

            AtomicInteger replacementSaves = new AtomicInteger();
            ItemStack replacementStack = new ItemStack(Items.STONE);
            DysonStorageCellInventory replacement = new DysonStorageCellInventory(replacementStack,
                    replacementSaves::incrementAndGet, DysonStorageCellInventory.Kind.ITEM, true, CONTENTS);
            var replacementDestination = AE2ExportStorageTargets.createDestination(
                    bound.dimension(), bound.position(), bound.slot(), bound.itemId(),
                    replacement, replacement, 0);
            assertNull(AE2ExportStorageTargets.bind(List.of(replacementDestination), bound));
            assertNull(replacement.existingBatchIdentity());
            assertEquals(0, replacementSaves.get());
        } finally {
            CosmicMiningHubBlockEntity.setAE2CellTargetHandlers(ignored -> "", (ignored, selected) -> null);
        }
    }

    @Test
    void malformedDysonIdentityIsNotEnumeratedOrRewritten() {
        AtomicInteger saves = new AtomicInteger();
        ItemStack stack = new ItemStack(Items.STONE);
        CompoundTag corrupt = new CompoundTag();
        corrupt.putString("batchIdentity", "not-a-uuid");
        stack.set(CONTENTS, corrupt.copy());
        DysonStorageCellInventory unusable = new DysonStorageCellInventory(stack, saves::incrementAndGet,
                DysonStorageCellInventory.Kind.ITEM, true, CONTENTS);

        assertNull(AE2ExportStorageTargets.createDestination(
                "minecraft:overworld", BlockPos.asLong(10, 64, 20), 0, "minecraft:stone",
                unusable, unusable, 0));
        assertEquals(corrupt, stack.get(CONTENTS));
        assertEquals(0, saves.get());
    }

    @Test
    void invalidResourceOrKindCannotInvokeCellIdentityBinding() {
        AtomicInteger bindings = new AtomicInteger();
        var hub = new MiningHubAE2LightningTestFixture(new PlanetaryLightningBuffer());
        AE2StorageCellTarget requested = target(0, "");
        AE2StorageCellTarget stable = target(0, UUID.randomUUID().toString());
        try {
            CosmicMiningHubBlockEntity.setAE2CellTargetHandlers(ignored -> "", (ignored, selected) -> {
                bindings.incrementAndGet();
                return stable;
            });

            assertFalse(hub.configureAE2CellTarget("minecraft:missing_target_resource",
                    OreProcessingExportSettings.Kind.MINED_ITEM, requested.encode()));
            assertFalse(hub.configureAE2CellTarget(IRON.toString(), null, requested.encode()));
            assertEquals(0, bindings.get());

            assertTrue(hub.configureAE2CellTarget(IRON.toString(), OreProcessingExportSettings.Kind.MINED_ITEM,
                    requested.encode()));
            assertEquals(1, bindings.get());
            assertEquals(stable, hub.getAE2ExportSettings().cellTarget(
                    IRON, OreProcessingExportSettings.Kind.MINED_ITEM));
        } finally {
            CosmicMiningHubBlockEntity.setAE2CellTargetHandlers(ignored -> "", (ignored, selected) -> null);
        }
    }

    @Test
    void missingOrReplacedSelectedCellCannotFallBackToAnotherNetworkStorage() {
        AE2StorageCellTarget target = target(0, UUID.randomUUID().toString());
        OreProcessingExportSettings settings = enabled(IRON, OreProcessingExportSettings.Kind.MINED_ITEM);
        settings.setCellTarget(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, target);
        AbsoluteMiningInventory source = new AbsoluteMiningInventory();
        source.addItem(new ItemStack(Items.IRON_INGOT), BigNumber.valueOf(100));
        AtomicLong unexpectedWrites = new AtomicLong();
        MEStorage elsewhere = storage(unexpectedWrites);
        var replacement = new AE2ExportStorageTargets.Destination(target(0, UUID.randomUUID().toString()),
                elsewhere, null, 0);

        assertFalse(MiningHubAE2WirelessOutput.pushEntry(settings, IRON,
                OreProcessingExportSettings.Kind.MINED_ITEM, source, AEItemKey.of(Items.IRON_INGOT),
                null, elsewhere, List.of(replacement), List.of(), IActionSource.empty()));
        assertEquals(0, unexpectedWrites.get());
        assertEquals(0, BigNumber.valueOf(100).compareTo(source.getItemAmount(IRON)));
    }

    @Test
    void selectedDysonCellReceivesWholeItemAmountAndNeverTouchesOtherStorage() {
        BigNumber huge = BigNumber.scientific("1", "30");
        AbsoluteMiningInventory source = new AbsoluteMiningInventory();
        source.addItem(new ItemStack(Items.IRON_INGOT), huge);
        DysonStorageCellInventory cell = cell(DysonStorageCellInventory.Kind.ITEM);
        AE2StorageCellTarget target = target(0, cell.batchIdentity().toString());
        OreProcessingExportSettings settings = enabled(IRON, OreProcessingExportSettings.Kind.MINED_ITEM);
        settings.setCellTarget(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, target);
        AtomicLong unexpectedWrites = new AtomicLong();
        var destination = new AE2ExportStorageTargets.Destination(target, cell, cell, 0);

        assertTrue(MiningHubAE2WirelessOutput.pushEntry(settings, IRON,
                OreProcessingExportSettings.Kind.MINED_ITEM, source, AEItemKey.of(Items.IRON_INGOT),
                null, storage(unexpectedWrites), List.of(destination), List.of(), IActionSource.empty()));
        assertTrue(source.getItemAmount(IRON).isZero());
        assertEquals(0, huge.compareTo(cell.exactEntries().getFirst().amount()));
        assertEquals(0, unexpectedWrites.get());
    }

    @Test
    void selectedFluidCellTransfersWholeAmountAndWrongKindRetainsBuffer() {
        for (DysonStorageCellInventory.Kind cellKind : DysonStorageCellInventory.Kind.values()) {
            BigNumber huge = BigNumber.scientific("1", "100000000000");
            AbsoluteMiningInventory source = new AbsoluteMiningInventory();
            source.addFluid(new FluidStack(Fluids.WATER, 1), huge);
            DysonStorageCellInventory cell = cell(cellKind);
            AE2StorageCellTarget target = target(1, cell.batchIdentity().toString());
            OreProcessingExportSettings settings = enabled(WATER, OreProcessingExportSettings.Kind.FLUID);
            settings.setCellTarget(WATER, OreProcessingExportSettings.Kind.FLUID, target);
            var destination = new AE2ExportStorageTargets.Destination(target, cell, cell, 0);
            boolean moved = MiningHubAE2WirelessOutput.pushEntry(settings, WATER,
                    OreProcessingExportSettings.Kind.FLUID, source, AEFluidKey.of(Fluids.WATER),
                    null, null, List.of(destination), List.of(), IActionSource.empty());
            assertEquals(cellKind == DysonStorageCellInventory.Kind.FLUID, moved);
            assertEquals(moved, source.getFluidAmount(WATER).isZero());
            if (moved) assertEquals(0, huge.compareTo(cell.exactEntries().getFirst().amount()));
        }
    }

    @Test
    void mountedInsertionFilterCannotBeBypassedByExactRoute() {
        DysonStorageCellInventory cell = cell(DysonStorageCellInventory.Kind.ITEM);
        var denied = new AE2ExportStorageTargets.Destination(target(0, ""),
                storage(new AtomicLong()), cell, 0);
        MEStorage reject = new MEStorage() {
            @Override public Component getDescription() { return Component.literal("denied"); }
        };
        denied = new AE2ExportStorageTargets.Destination(denied.target(), reject, cell, 0);
        assertFalse(AE2ExportStorageTargets.acceptsExact(denied, AEItemKey.of(Items.IRON_INGOT),
                BigNumber.scientific("1", "30"), IActionSource.empty()));
        assertTrue(cell.exactEntries().isEmpty());
    }

    @Test
    void ordinarySelectedCellReceivesOnlyItsQuotaWithNoNetworkFallback() {
        var fixture = new DysonBatchTestSupport.Grid();
        AtomicLong selectedWrites = new AtomicLong();
        AtomicLong elsewhereWrites = new AtomicLong();
        var target = target(2, "");
        var destination = new AE2ExportStorageTargets.Destination(target, storage(selectedWrites), null, 0);
        assertEquals(target, AE2ExportStorageTargets.bind(List.of(destination), target));
        var settings = enabled(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM);
        settings.configure(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, true, "25");
        settings.setCellTarget(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, target);
        var source = new AbsoluteMiningInventory();
        source.addItem(new ItemStack(Items.IRON_INGOT), BigNumber.valueOf(100L));

        assertTrue(MiningHubAE2WirelessOutput.pushEntry(settings, IRON,
                OreProcessingExportSettings.Kind.PROCESSED_ITEM, source, AEItemKey.of(Items.IRON_INGOT),
                fixture.grid, storage(elsewhereWrites), List.of(destination), List.of(), IActionSource.empty()));
        assertFalse(MiningHubAE2WirelessOutput.pushEntry(settings, IRON,
                OreProcessingExportSettings.Kind.PROCESSED_ITEM, source, AEItemKey.of(Items.IRON_INGOT),
                fixture.grid, storage(elsewhereWrites), List.of(destination), List.of(), IActionSource.empty()));
        assertEquals(25L, selectedWrites.get());
        assertEquals(0L, elsewhereWrites.get());
        assertEquals(0, BigNumber.valueOf(75L).compareTo(source.getItemAmount(IRON)));
    }

    @Test
    void unavailableSelectedCellPreservesBufferUntilTheSameCellReturns() {
        var cell = cell(DysonStorageCellInventory.Kind.ITEM);
        var target = target(0, cell.batchIdentity().toString());
        var settings = enabled(IRON, OreProcessingExportSettings.Kind.MINED_ITEM);
        settings.setCellTarget(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, target);
        var source = new AbsoluteMiningInventory();
        source.addItem(new ItemStack(Items.IRON_INGOT), BigNumber.scientific("1", "30"));
        MEStorage rejected = new MEStorage() {
            @Override public Component getDescription() { return Component.literal("full"); }
        };
        var unavailable = new AE2ExportStorageTargets.Destination(target, rejected, null, 0);
        assertFalse(MiningHubAE2WirelessOutput.pushEntry(settings, IRON,
                OreProcessingExportSettings.Kind.MINED_ITEM, source, AEItemKey.of(Items.IRON_INGOT),
                new DysonBatchTestSupport.Grid().grid, null, List.of(unavailable), List.of(), IActionSource.empty()));
        assertEquals(0, BigNumber.scientific("1", "30").compareTo(source.getItemAmount(IRON)));
        var restored = new AE2ExportStorageTargets.Destination(target, cell, cell, 0);
        assertTrue(MiningHubAE2WirelessOutput.pushEntry(settings, IRON,
                OreProcessingExportSettings.Kind.MINED_ITEM, source, AEItemKey.of(Items.IRON_INGOT),
                null, null, List.of(restored), List.of(), IActionSource.empty()));
        assertTrue(source.getItemAmount(IRON).isZero());
    }

    @Test
    void automaticModeUsesWholeBigNumberRouteBeforeOrdinaryNetworkStorage() {
        var source = new AbsoluteMiningInventory();
        var huge = BigNumber.scientific("1", "100000000000");
        source.addItem(new ItemStack(Items.IRON_INGOT), huge);
        var cell = cell(DysonStorageCellInventory.Kind.ITEM);
        AtomicLong ordinaryWrites = new AtomicLong();
        assertTrue(MiningHubAE2WirelessOutput.pushEntry(enabled(IRON, OreProcessingExportSettings.Kind.MINED_ITEM),
                IRON, OreProcessingExportSettings.Kind.MINED_ITEM, source, AEItemKey.of(Items.IRON_INGOT),
                null, storage(ordinaryWrites), List.of(),
                List.of(new DysonExactNetworkTransfer.MountedStorage(cell, 5)), IActionSource.empty()));
        assertTrue(source.getItemAmount(IRON).isZero());
        assertEquals(0L, ordinaryWrites.get());
        assertEquals(0, huge.compareTo(cell.exactEntries().getFirst().amount()));
    }

    @Test
    void mountedDriveWatcherUsesExactRouteForUnlimitedItemAndFluidAmounts() {
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            var source = new AbsoluteMiningInventory();
            var huge = BigNumber.scientific("1", "100000000000");
            var cell = cell(kind);
            var id = kind == DysonStorageCellInventory.Kind.ITEM ? IRON : WATER;
            var key = kind == DysonStorageCellInventory.Kind.ITEM
                    ? AEItemKey.of(Items.IRON_INGOT) : AEFluidKey.of(Fluids.WATER);
            var ruleKind = kind == DysonStorageCellInventory.Kind.ITEM
                    ? OreProcessingExportSettings.Kind.MINED_ITEM : OreProcessingExportSettings.Kind.FLUID;
            if (kind == DysonStorageCellInventory.Kind.ITEM) {
                source.addItem(new ItemStack(Items.IRON_INGOT), huge);
            } else {
                source.addFluid(new FluidStack(Fluids.WATER, 1), huge);
            }
            var settings = enabled(id, ruleKind);
            var ordinaryWrites = new AtomicLong();
            var mounted = new DysonExactNetworkTransfer.MountedStorage(
                    new DriveWatcher(cell, () -> { }), 10);

            assertTrue(MiningHubAE2WirelessOutput.pushEntry(settings, id, ruleKind, source, key,
                    null, storage(ordinaryWrites), List.of(), List.of(mounted), IActionSource.empty()));
            assertEquals(0, huge.compareTo(cell.exactEntries().getFirst().amount()));
            assertTrue(kind == DysonStorageCellInventory.Kind.ITEM
                    ? source.getItemAmount(id).isZero() : source.getFluidAmount(id).isZero());
            assertEquals(0L, ordinaryWrites.get());
        }
    }

    @Test
    void fluidNativeBoundaryAcceptsPlainFluidAndRejectsCustomComponents() {
        var cell = cell(DysonStorageCellInventory.Kind.FLUID);
        var plain = AEFluidKey.of(Fluids.WATER);
        var customized = new FluidStack(Fluids.WATER, 1);
        CompoundTag metadata = new CompoundTag();
        metadata.putString("variant", "custom");
        customized.set(DataComponents.CUSTOM_DATA, CustomData.of(metadata));
        var custom = AEFluidKey.of(customized);
        assertFalse(DysonStorageCellRules.hasCustomComponents(plain));
        assertTrue(DysonStorageCellRules.hasCustomComponents(custom));
        assertEquals(1000L, cell.insert(plain, 1000L, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(0L, cell.insert(custom, 1000L, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(0L, cell.extract(custom, 1000L, Actionable.MODULATE, IActionSource.empty()));
        var destination = new AE2ExportStorageTargets.Destination(target(0, ""), cell, cell, 0);
        assertFalse(AE2ExportStorageTargets.acceptsExact(destination, custom,
                BigNumber.valueOf(1000L), IActionSource.empty()));
        assertEquals(1000L, cell.extract(plain, 1000L, Actionable.MODULATE, IActionSource.empty()));
        assertTrue(cell.exactEntries().isEmpty());
    }

    @Test
    void actualPartialAcceptanceRefundsOnlyRemainderAndCountsOnlyDeliveredAmount() {
        OreProcessingExportSettings settings = enabled(IRON, OreProcessingExportSettings.Kind.MINED_ITEM);
        AbsoluteMiningInventory source = new AbsoluteMiningInventory();
        source.addItem(new ItemStack(Items.IRON_INGOT), BigNumber.scientific("1", "30"));
        BigNumber inserted = MiningHubAE2WirelessOutput.transferExactReserved(settings, IRON,
                OreProcessingExportSettings.Kind.MINED_ITEM, source.getItemAmount(IRON),
                amount -> source.extractItemExact(IRON, amount, false),
                amount -> BigNumber.scientific("3", "29"),
                amount -> source.addItem(new ItemStack(Items.IRON_INGOT), amount));
        assertEquals(0, BigNumber.scientific("3", "29").compareTo(inserted));
        assertEquals(0, BigNumber.scientific("7", "29").compareTo(source.getItemAmount(IRON)));
        settings.configure(IRON, OreProcessingExportSettings.Kind.MINED_ITEM, true, "1e30");
        assertEquals(0, source.getItemAmount(IRON).compareTo(settings.quoteExact(IRON,
                OreProcessingExportSettings.Kind.MINED_ITEM, BigNumber.scientific("1", "30"))));
    }

    private static DysonStorageCellInventory cell(DysonStorageCellInventory.Kind kind) {
        return new DysonStorageCellInventory(new ItemStack(Items.STONE), null, kind, true, CONTENTS);
    }

    private static AE2StorageCellTarget target(int slot, String identity) {
        return new AE2StorageCellTarget("minecraft:overworld", BlockPos.asLong(10, 64, 20),
                slot, "minecraft:stone", identity);
    }

    private static OreProcessingExportSettings enabled(ResourceLocation id, OreProcessingExportSettings.Kind kind) {
        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertTrue(settings.configure(id, kind, true, ""));
        return settings;
    }

    private static MEStorage storage(AtomicLong writes) {
        return new MEStorage() {
            @Override public Component getDescription() { return Component.literal("other storage"); }
            @Override public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
                if (mode == Actionable.MODULATE) writes.addAndGet(amount);
                return amount;
            }
        };
    }
}
