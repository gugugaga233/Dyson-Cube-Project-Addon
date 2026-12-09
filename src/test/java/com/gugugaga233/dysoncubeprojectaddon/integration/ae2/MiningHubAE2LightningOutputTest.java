package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.IStorageProvider;
import appeng.api.storage.MEStorage;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.AE2LightningResourceKeys;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.AE2LightningTestSupport;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.PlanetaryLightningBuffer;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningHubAE2LightningTestFixture;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class MiningHubAE2LightningOutputTest {
    private static final OreProcessingExportSettings.Kind KIND = OreProcessingExportSettings.Kind.MINED_ITEM;
    private static final PlanetaryLightningResource HIGH = PlanetaryLightningResource.HIGH_VOLTAGE;
    private static final PlanetaryLightningResource EXTREME = PlanetaryLightningResource.EXTREME_HIGH_VOLTAGE;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void everyWiredFaceTransfersEachNativeTierAsOneWholeBigNumberThroughActiveGridMounts() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (Direction direction : Direction.values()) {
                for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                    var grid = new DysonBatchTestSupport.Grid();
                    var cell = DysonBatchTestSupport.cell();
                    grid.mount(new DriveWatcher(cell, () -> {}), 7);
                    var target = wiredTarget(grid, direction);
                    BigNumber huge = huge();
                    var hub = hub(resource, huge);
                    configure(hub, resource, true, "");
                    AEKey key = nativeKey(resource);
                    assertTrue(grid.grid.getActiveMachines(IStorageProvider.class).isEmpty());

                    assertTrue(push(hub, target, grid.ordinary, List.of()));

                    assertAmount(huge, cell.getExactAmount(resource.id()));
                    assertTrue(hub.getStoredLightning(resource).isZero());
                    assertEquals(1, hub.extractionCalls());
                    assertEquals(1, grid.nodeScanCalls);
                    assertEquals(1, grid.mountCalls);
                    assertEquals(0, grid.ordinary.insertCalls);
                    assertTrue(hub.refundedLightning().isZero());
                    assertAmount(huge, transferred(hub, resource));
                    KeyCounter available = new KeyCounter();
                    cell.getAvailableStacks(available);
                    assertEquals(MiningPortMEStorage.OPERATIONAL_WINDOW, available.get(key));
                    assertFalse(push(hub, target, grid.ordinary, List.of()));
                    assertEquals(1, hub.extractionCalls());
                    assertAmount(huge, cell.getExactAmount(resource.id()));
                    assertOrdinaryEnergy(hub);
                }
            }
        }
    }

    @Test
    void wirelessBindingAndWiredConnectionUseTheSameMountedLightningDestination() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                var grid = new DysonBatchTestSupport.Grid();
                var cell = DysonBatchTestSupport.cell();
                grid.mount(new DriveWatcher(cell, () -> {}), 0);
                var wired = wiredTarget(grid, Direction.NORTH);
                var wireless = wirelessTarget(grid);
                var wiredHub = hub(resource, huge());
                var wirelessHub = hub(resource, huge());
                configure(wiredHub, resource, true, "");
                configure(wirelessHub, resource, true, "");
                assertSame(wired.grid(), wireless.grid());

                assertTrue(push(wiredHub, wired, grid.ordinary, List.of()));
                assertTrue(push(wirelessHub, wireless, grid.ordinary, List.of()));

                assertAmount(huge().add(huge()), cell.getExactAmount(resource.id()));
                assertTrue(wiredHub.getStoredLightning().isZero());
                assertTrue(wirelessHub.getStoredLightning().isZero());
                assertEquals(1, wiredHub.extractionCalls());
                assertEquals(1, wirelessHub.extractionCalls());
                assertEquals(0, grid.ordinary.insertCalls);
                assertOrdinaryEnergy(wiredHub);
                assertOrdinaryEnergy(wirelessHub);
            }
        }
    }

    @Test
    void tenUnitQuotaStopsBothFiniteAndHugeLightningSourcesAfterTheFirstExactTransfer() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                for (BigNumber amount : List.of(BigNumber.valueOf(100), huge())) {
                    var grid = new DysonBatchTestSupport.Grid();
                    var cell = DysonBatchTestSupport.cell();
                    grid.mount(new DriveWatcher(cell, () -> {}), 0);
                    var target = wirelessTarget(grid);
                    var hub = hub(resource, amount);
                    configure(hub, resource, true, "10");

                    assertTrue(push(hub, target, grid.ordinary, List.of()));
                    assertFalse(push(hub, target, grid.ordinary, List.of()));

                    assertAmount(10, cell.getExactAmount(resource.id()));
                    assertAmount(amount.deepCopy().subtract(BigNumber.valueOf(10)), hub.getStoredLightning(resource));
                    assertAmount(10, transferred(hub, resource));
                    assertEquals(0, hub.getAE2ExportSettings().quote(resource.id(), KIND, 100));
                    assertEquals(1, hub.extractionCalls());
                    assertEquals(0, grid.ordinary.insertCalls);
                    assertOrdinaryEnergy(hub);
                }
            }
        }
    }

    @Test
    void disabledLightningRulesKeepBothBuffersAndNeverReserveOrInsert() {
        try (var scope = AE2LightningTestSupport.install()) {
            var grid = new DysonBatchTestSupport.Grid();
            var cell = DysonBatchTestSupport.cell();
            grid.mount(new DriveWatcher(cell, () -> {}), 0);
            var hub = hub(balances(huge(), huge(), 0));
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                configure(hub, resource, false, "10");
            }

            assertFalse(push(hub, wirelessTarget(grid), grid.ordinary, List.of()));

            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                assertAmount(huge(), hub.getStoredLightningResource(resource));
                assertAmount(0, transferred(hub, resource));
            }
            assertTrue(cell.exactEntries().isEmpty());
            assertEquals(0, hub.extractionCalls());
            assertEquals(0, grid.ordinary.insertCalls);
            assertOrdinaryEnergy(hub);
        }
    }

    @Test
    void explicitRemoteCellReceivesLightningInsteadOfAHigherPriorityMountedCell() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                var grid = new DysonBatchTestSupport.Grid();
                var preferred = DysonBatchTestSupport.cell();
                var selected = DysonBatchTestSupport.cell();
                var preferredMount = new DriveWatcher(preferred, () -> {});
                var selectedMount = new DriveWatcher(selected, () -> {});
                grid.mount(preferredMount, 100);
                grid.mount(selectedMount, -10);
                var hub = hub(resource, huge());
                configure(hub, resource, true, "");
                var selectedTarget = cellTarget(selected);
                assertTrue(hub.getAE2ExportSettings().setCellTarget(resource.id(), KIND, selectedTarget));
                assertTrue(BlockPos.of(selectedTarget.position()).distSqr(hub.getBlockPos()) > 1);
                var destination = new AE2ExportStorageTargets.Destination(
                        selectedTarget, selectedMount, selected, -10);

                assertTrue(push(hub, wirelessTarget(grid), grid.ordinary, List.of(destination)));

                assertAmount(huge(), selected.getExactAmount(resource.id()));
                assertTrue(preferred.exactEntries().isEmpty());
                assertTrue(hub.getStoredLightning().isZero());
                assertEquals(1, grid.mountCalls);
                assertEquals(0, grid.ordinary.insertCalls);
                assertOrdinaryEnergy(hub);
            }
        }
    }

    @Test
    void missingSelectedCellPreservesLightningAndQuotaWithoutFallingBackToOtherMounts() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                var grid = new DysonBatchTestSupport.Grid();
                var fallback = DysonBatchTestSupport.cell();
                grid.mount(new DriveWatcher(fallback, () -> {}), 100);
                var missing = DysonBatchTestSupport.cell();
                var hub = hub(resource, BigNumber.valueOf(100));
                configure(hub, resource, true, "10");
                assertTrue(hub.getAE2ExportSettings().setCellTarget(resource.id(), KIND, cellTarget(missing)));

                assertFalse(push(hub, wirelessTarget(grid), grid.ordinary, List.of()));

                assertAmount(100, hub.getStoredLightning(resource));
                assertAmount(0, transferred(hub, resource));
                assertEquals(10, hub.getAE2ExportSettings().quote(resource.id(), KIND, 100));
                assertTrue(fallback.exactEntries().isEmpty());
                assertEquals(0, hub.extractionCalls());
                assertEquals(0, grid.ordinary.insertCalls);
                assertOrdinaryEnergy(hub);
            }
        }
    }

    @Test
    void inactiveProviderIsExcludedUntilItsNodeBecomesActiveAgain() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                var grid = new DysonBatchTestSupport.Grid();
                var cell = DysonBatchTestSupport.cell();
                grid.mount(new DriveWatcher(cell, () -> {}), 0);
                var target = wiredTarget(grid, Direction.DOWN);
                var hub = hub(resource, huge());
                configure(hub, resource, true, "");
                grid.active = false;

                assertFalse(push(hub, target, grid.ordinary, List.of()));

                assertTrue(cell.exactEntries().isEmpty());
                assertAmount(huge(), hub.getStoredLightning(resource));
                assertAmount(0, transferred(hub, resource));
                assertEquals(0, grid.mountCalls);
                grid.active = true;

                assertTrue(push(hub, target, grid.ordinary, List.of()));

                assertAmount(huge(), cell.getExactAmount(resource.id()));
                assertTrue(hub.getStoredLightning().isZero());
                assertEquals(1, grid.mountCalls);
                assertOrdinaryEnergy(hub);
            }
        }
    }

    @Test
    void ordinaryFiniteNetworkAndSelectedCellRefundPartialAcceptanceAndCountOnlyTheAcceptedAmount() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                for (boolean selected : new boolean[] {false, true}) {
                    var grid = new DysonBatchTestSupport.Grid();
                    var finite = new DysonBatchTestSupport.Ordinary(nativeKey(resource), 30, 0);
                    var hub = hub(balances(BigNumber.valueOf(100), BigNumber.valueOf(100), 0));
                    configure(hub, resource, true, "50");
                    List<AE2ExportStorageTargets.Destination> destinations = List.of();
                    if (selected) {
                        grid.mount(finite, 0);
                        var target = new AE2StorageCellTarget("minecraft:overworld",
                                new BlockPos(2048, 64, -2048).asLong(), 0, "ae2:item_storage_cell_1k", "");
                        assertTrue(hub.getAE2ExportSettings().setCellTarget(resource.id(), KIND, target));
                        destinations = List.of(new AE2ExportStorageTargets.Destination(target, finite, null, 0));
                    }

                    assertTrue(push(hub, wirelessTarget(grid), selected ? grid.ordinary : finite, destinations));

                    assertEquals(30, finite.inserted);
                    assertAmount(70, hub.getStoredLightningResource(resource));
                    assertAmount(100, hub.getStoredLightningResource(other(resource)));
                    assertAmount(20, hub.refundedLightning());
                    assertAmount(30, transferred(hub, resource));
                    assertEquals(20, hub.getAE2ExportSettings().quote(resource.id(), KIND, 100));
                    assertEquals(1, hub.extractionCalls());
                    assertEquals(0, grid.ordinary.insertCalls);
                    assertOrdinaryEnergy(hub);
                }
            }
        }
    }

    @Test
    void ordinaryFiniteRejectionAndCommitExceptionRefundTheRealLightningReservation() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                for (boolean fail : new boolean[] {false, true}) {
                    var grid = new DysonBatchTestSupport.Grid();
                    var hub = hub(balances(BigNumber.valueOf(100), BigNumber.valueOf(100), 0));
                    configure(hub, resource, true, "50");
                    int[] commits = {0};
                    MEStorage rejecting = new MEStorage() {
                        @Override
                        public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
                            assertSame(nativeKey(resource), key);
                            assertEquals(50, amount);
                            assertAmount(50, hub.getStoredLightningResource(resource));
                            if (mode == Actionable.SIMULATE) return amount;
                            commits[0]++;
                            if (fail) throw new IllegalStateException("finite lightning commit failed");
                            return 0;
                        }

                        @Override
                        public Component getDescription() {
                            return Component.literal("rejecting finite lightning storage");
                        }
                    };

                    assertFalse(push(hub, wirelessTarget(grid), rejecting, List.of()));

                    assertEquals(1, commits[0]);
                    assertEquals(1, hub.extractionCalls());
                    assertAmount(50, hub.refundedLightning());
                    assertAmount(100, hub.getStoredLightningResource(resource));
                    assertAmount(100, hub.getStoredLightningResource(other(resource)));
                    assertAmount(0, transferred(hub, resource));
                    assertEquals(50, hub.getAE2ExportSettings().quote(resource.id(), KIND, 100));
                    assertOrdinaryEnergy(hub);
                }
            }
        }
    }

    @Test
    void sharedLegacyBalanceIsSpentOnceAcrossBothNativeTiersAndNeverConsumesOrdinaryEnergy() {
        try (var scope = AE2LightningTestSupport.install()) {
            var grid = new DysonBatchTestSupport.Grid();
            var cell = DysonBatchTestSupport.cell();
            grid.mount(new DriveWatcher(cell, () -> {}), 0);
            var hub = hub(balances(BigNumber.valueOf(20), BigNumber.valueOf(30), 40));
            configure(hub, HIGH, true, "");
            configure(hub, EXTREME, true, "");
            var target = wirelessTarget(grid);
            assertAmount(60, hub.getStoredLightning(HIGH));
            assertAmount(70, hub.getStoredLightning(EXTREME));
            assertAmount(90, hub.getStoredLightning());

            assertTrue(push(hub, target, grid.ordinary, List.of()));
            assertFalse(push(hub, target, grid.ordinary, List.of()));

            assertAmount(60, cell.getExactAmount(HIGH.id()));
            assertAmount(30, cell.getExactAmount(EXTREME.id()));
            assertAmount(90, cell.getExactAmount(HIGH.id()).add(cell.getExactAmount(EXTREME.id())));
            assertTrue(hub.getLegacyStoredLightning().isZero());
            assertTrue(hub.getStoredLightning().isZero());
            assertEquals(2, hub.extractionCalls());
            assertEquals(0, grid.ordinary.insertCalls);
            assertOrdinaryEnergy(hub);
        }
    }

    @Test
    void missingOptionalModPreservesBothTierBalancesAndSharedLegacyUntilNativeKeysReturn() {
        var grid = new DysonBatchTestSupport.Grid();
        var cell = DysonBatchTestSupport.cell();
        grid.mount(new DriveWatcher(cell, () -> {}), 0);
        var hub = hub(balances(BigNumber.valueOf(20), BigNumber.valueOf(30), 40));
        configure(hub, HIGH, true, "");
        configure(hub, EXTREME, true, "");
        var target = wirelessTarget(grid);
        try (var scope = AE2LightningTestSupport.withoutMod()) {
            assertNull(AE2LightningResourceKeys.key(HIGH));
            assertNull(AE2LightningResourceKeys.key(EXTREME));

            assertFalse(push(hub, target, grid.ordinary, List.of()));

            assertAmount(20, hub.getStoredLightningResource(HIGH));
            assertAmount(30, hub.getStoredLightningResource(EXTREME));
            assertAmount(40, hub.getLegacyStoredLightning());
            assertAmount(90, hub.getStoredLightning());
            assertTrue(cell.exactEntries().isEmpty());
            assertEquals(0, hub.extractionCalls());
            assertEquals(0, grid.ordinary.insertCalls);
            assertOrdinaryEnergy(hub);
        }
        try (var scope = AE2LightningTestSupport.install()) {
            assertTrue(push(hub, target, grid.ordinary, List.of()));

            assertAmount(60, cell.getExactAmount(HIGH.id()));
            assertAmount(30, cell.getExactAmount(EXTREME.id()));
            assertTrue(hub.getStoredLightning().isZero());
            assertOrdinaryEnergy(hub);
        }
    }

    private static boolean push(MiningHubAE2LightningTestFixture hub,
                                AE2WirelessTargetResolver.Target target, MEStorage network,
                                List<AE2ExportStorageTargets.Destination> destinations) {
        var mounts = DysonExactNetworkTransfer.batchStorages(target.grid());
        var selected = MiningHubAE2WirelessOutput.selectedDestinations(hub.getAE2ExportSettings(),
                () -> destinations);
        return MiningHubAE2WirelessOutput.withBatchedExactStorages(mounts, () ->
                MiningHubAE2WirelessOutput.pushEntries(hub, hub.getAE2ExportSettings(), target.grid(),
                        network, selected, mounts, IActionSource.ofMachine(() -> target.node())));
    }

    private static AE2WirelessTargetResolver.Target wiredTarget(DysonBatchTestSupport.Grid grid,
                                                                Direction direction) {
        var hub = new AE2ConnectionTestSupport.Node(true, true);
        var cable = new AE2ConnectionTestSupport.Node(false, true);
        hub.grid = grid.grid;
        cable.grid = grid.grid;
        AE2ConnectionTestSupport.connect(hub, cable, direction);
        var target = AE2WirelessTargetResolver.resolveConnection(hub.target(), hub, hub::target,
                () -> { throw new AssertionError("wired lightning must retain its connected network"); });
        assertNotNull(target);
        assertSame(grid.grid, target.grid());
        assertSame(hub.api, target.node());
        assertEquals(0, hub.attempts);
        assertFalse(hub.hasWirelessConnection());
        return target;
    }

    private static AE2WirelessTargetResolver.Target wirelessTarget(DysonBatchTestSupport.Grid grid) {
        var hub = new AE2ConnectionTestSupport.Node(true, false);
        var anchor = new AE2ConnectionTestSupport.Node(true, true);
        anchor.grid = grid.grid;
        var target = AE2WirelessTargetResolver.resolveConnection(hub.target(), hub, hub::target, anchor::target);
        assertNotNull(target);
        assertSame(grid.grid, target.grid());
        assertSame(hub.api, target.node());
        assertEquals(1, hub.attempts);
        assertTrue(hub.hasWirelessConnection());
        return target;
    }

    private static MiningHubAE2LightningTestFixture hub(PlanetaryLightningResource resource, BigNumber amount) {
        PlanetaryLightningBuffer buffer = new PlanetaryLightningBuffer();
        buffer.refund(resource, amount);
        return hub(buffer);
    }

    private static MiningHubAE2LightningTestFixture hub(PlanetaryLightningBuffer buffer) {
        return new MiningHubAE2LightningTestFixture(buffer);
    }

    private static PlanetaryLightningBuffer balances(BigNumber high, BigNumber extreme, long legacy) {
        CompoundTag tag = new CompoundTag();
        tag.put("gasGiantLightningBuffer", BigNumber.valueOf(legacy).toTag());
        PlanetaryLightningBuffer buffer = new PlanetaryLightningBuffer();
        buffer.load(tag);
        buffer.refund(HIGH, high);
        buffer.refund(EXTREME, extreme);
        return buffer;
    }

    private static void configure(MiningHubAE2LightningTestFixture hub, PlanetaryLightningResource resource,
                                  boolean enabled, String limit) {
        assertTrue(hub.getAE2ExportSettings().configure(resource.id(), KIND, enabled, limit));
    }

    private static AEKey nativeKey(PlanetaryLightningResource resource) {
        AEKey key = AE2LightningResourceKeys.key(resource);
        assertSame(AE2LightningTestSupport.key(resource), key);
        assertFalse(key instanceof AEItemKey);
        return key;
    }

    private static AE2StorageCellTarget cellTarget(DysonStorageCellInventory cell) {
        return new AE2StorageCellTarget("minecraft:overworld", new BlockPos(2048, 64, -2048).asLong(),
                2, "minecraft:stone", cell.batchIdentity().toString());
    }

    private static BigNumber transferred(MiningHubAE2LightningTestFixture hub,
                                         PlanetaryLightningResource resource) {
        var rule = hub.getAE2ExportSettings().save().getList("minedItemRules", Tag.TAG_COMPOUND).stream()
                .map(CompoundTag.class::cast).filter(entry -> entry.getString("id").equals(resource.id().toString()))
                .findFirst().orElseThrow();
        return rule.contains("transferredExact", Tag.TAG_COMPOUND)
                ? BigNumber.fromTag(rule.getCompound("transferredExact"))
                : BigNumber.valueOf(new java.math.BigInteger(rule.getString("transferred")));
    }

    private static PlanetaryLightningResource other(PlanetaryLightningResource resource) {
        return resource == HIGH ? EXTREME : HIGH;
    }

    private static BigNumber huge() {
        return BigNumber.scientific("1", "100000000000");
    }

    private static void assertOrdinaryEnergy(MiningHubAE2LightningTestFixture hub) {
        assertAmount(500, hub.getLocalUpgradeEnergy());
        assertEquals(500, hub.getForgeEnergyStorage().getEnergyStored());
        assertEquals(500, hub.getFluxEnergyStorage().getEnergyStoredL());
        assertTrue(hub.getAbsoluteMiningInventory().itemEntries().isEmpty());
        assertTrue(hub.getAbsoluteMiningInventory().fluidEntries().isEmpty());
    }

    private static void assertAmount(long expected, BigNumber actual) {
        assertAmount(BigNumber.valueOf(expected), actual);
    }

    private static void assertAmount(BigNumber expected, BigNumber actual) {
        assertEquals(0, expected.compareTo(actual));
    }
}
