package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import appeng.api.AECapabilities;
import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.IStorageProvider;
import appeng.api.storage.MEStorage;
import appeng.me.storage.DriveWatcher;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.AE2GridNodeBridge;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalCatchHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.testsupport.TestRuntimeRegistrationContext;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.neoforge.capabilities.BlockCapability;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Uses registered Dyson cells and exercises biological production output with fresh grids")
class BiologicalAE2ReloadIntegrationTest {
    private static final UUID OWNER = UUID.fromString("683bd6a1-8b97-41be-b79c-a35c1f9e40f4");
    private static final BlockPos HUB_POS = new BlockPos(0, 64, 0);
    private static final BlockPos LOCAL_POS = new BlockPos(2, 64, 0);
    private static final BlockPos FOREIGN_POS = new BlockPos(64, 64, 0);
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ingot");

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TestRuntimeRegistrationContext.ensureInitializedFor(BiologicalAE2ReloadIntegrationTest.class);
    }

    @ParameterizedTest
    @EnumSource(HubKind.class)
    void neverBoundHubAutomaticallyReconnectsAndExportsWholeBigNumberAfterBinaryReload(HubKind kind)
            throws ReflectiveOperationException {
        Fixture original = new Fixture(kind, true);
        BigNumber huge = new BigNumber("1e1000");
        assertTrue(huge.compareTo(BigNumber.valueOf(Long.MAX_VALUE)) > 0);
        original.hub.getOutputInventory().add(kind.stack(), huge);
        assertFalse(original.settings().hasTarget());
        assertTrue(BiologicalAE2WirelessOutput.isConnected(original.hub));
        assertSame(original.local.grid, original.bridge.connection.grid);
        assertAmount(huge, original.hub.getOutputInventory().total());

        Fixture restored = original.reload();

        assertFalse(restored.settings().hasTarget());
        assertEquals("", restored.settings().targetDimension());
        assertEquals(0L, restored.settings().targetPosition());
        assertTrue(restored.hub.canOperate());
        assertFalse(restored.bridge.hasWirelessConnection());
        assertEquals(0, restored.bridge.connection.attempts);
        assertAmount(huge, restored.hub.getOutputInventory().total());

        restored.push();

        assertTrue(BiologicalAE2WirelessOutput.isConnected(restored.hub));
        assertSame(restored.local.grid, restored.bridge.connection.grid);
        assertEquals(1, restored.bridge.connection.attempts);
        assertTrue(restored.hub.getOutputInventory().entries().isEmpty());
        assertAmount(huge, restored.cell.inventory.getExactAmount(kind.id()));
        assertAmount(huge, restored.cell.persistedInventory().getExactAmount(kind.id()));
        assertEquals(1, restored.cell.saves);
        assertEquals(1, restored.cell.watcher.probes);
        assertEquals(1, restored.local.mountCalls);
        assertEquals(1, restored.local.invalidations);
        assertEquals(0, restored.local.ordinary.insertCalls);
        assertTrue(restored.level.dirty.contains(HUB_POS));
        assertTrue(restored.settings().rules(kind.ruleKind).get(kind.id()).enabled());
        assertEquals("", restored.settings().rules(kind.ruleKind).get(kind.id()).limitText());
        restored.assertForeignUnchanged();

        Fixture secondReload = restored.reload();
        assertFalse(secondReload.settings().hasTarget());
        assertAmount(huge, secondReload.cell.inventory.getExactAmount(kind.id()));
        secondReload.push();
        assertTrue(BiologicalAE2WirelessOutput.isConnected(secondReload.hub));
        assertTrue(secondReload.hub.getOutputInventory().entries().isEmpty());
        assertAmount(huge, secondReload.cell.inventory.getExactAmount(kind.id()));
        assertEquals(0, secondReload.cell.saves);
        assertEquals(0, secondReload.cell.watcher.probes);
        assertEquals(0, secondReload.local.ordinary.insertCalls);
        secondReload.assertForeignUnchanged();
    }

    @ParameterizedTest
    @EnumSource(HubKind.class)
    void clearedBindingRetainsOrdinaryQuotaAndTransferredCountAcrossBinaryReload(HubKind kind)
            throws ReflectiveOperationException {
        Fixture original = new Fixture(kind, true);
        assertTrue(original.settings().setNetworkTarget("minecraft:overworld",
                LOCAL_POS.getX(), LOCAL_POS.getY(), LOCAL_POS.getZ()));
        original.settings().clearTarget();
        assertTrue(original.settings().configure(kind.id(), kind.ruleKind, true, "100"));
        original.settings().recordTransferred(kind.id(), kind.ruleKind, 25L);
        assertTrue(original.settings().configure(GOLD, kind.ruleKind, false, "23"));
        original.hub.getOutputInventory().add(kind.stack(), BigNumber.valueOf(20));
        original.hub.getOutputInventory().add(new ItemStack(Items.GOLD_INGOT), BigNumber.valueOf(9));

        original.push();

        assertAmount("20", original.cell.inventory.getExactAmount(kind.id()));
        assertAmount("9", original.hub.getOutputInventory().total());
        assertAmount("55", original.settings().quoteExact(kind.id(), kind.ruleKind, new BigNumber("1000")));
        original.hub.getOutputInventory().add(kind.stack(), BigNumber.valueOf(100));
        CompoundTag rulesBeforeReload = original.settings().save();

        Fixture restored = original.reload();

        assertFalse(restored.settings().hasTarget());
        assertSettingsPreserved(rulesBeforeReload, restored.settings().save());
        assertEquals("100", restored.settings().rules(kind.ruleKind).get(kind.id()).limitText());
        assertFalse(restored.settings().rules(kind.ruleKind).get(GOLD).enabled());
        assertAmount("55", restored.settings().quoteExact(kind.id(), kind.ruleKind, new BigNumber("1000")));
        restored.push();
        assertAmount("75", restored.cell.inventory.getExactAmount(kind.id()));
        assertAmount("75", restored.cell.persistedInventory().getExactAmount(kind.id()));
        assertAmount("54", restored.hub.getOutputInventory().total());
        assertAmount("0", restored.cell.inventory.getExactAmount(GOLD));
        assertAmount("0", restored.settings().quoteExact(kind.id(), kind.ruleKind, new BigNumber("1000")));
        assertEquals(1, restored.cell.saves);
        assertEquals(1, restored.cell.watcher.probes);
        assertEquals(0, restored.local.ordinary.insertCalls);
        CompoundTag exhaustedRules = restored.settings().save();

        restored.push();
        assertEquals(exhaustedRules, restored.settings().save());
        assertAmount("54", restored.hub.getOutputInventory().total());
        assertEquals(1, restored.cell.saves);
        restored.assertForeignUnchanged();

        Fixture secondReload = restored.reload();
        assertFalse(secondReload.settings().hasTarget());
        assertSettingsPreserved(exhaustedRules, secondReload.settings().save());
        secondReload.push();
        assertTrue(BiologicalAE2WirelessOutput.isConnected(secondReload.hub));
        assertAmount("54", secondReload.hub.getOutputInventory().total());
        assertAmount("75", secondReload.cell.inventory.getExactAmount(kind.id()));
        assertEquals(0, secondReload.cell.saves);
        assertEquals(0, secondReload.local.ordinary.insertCalls);
        secondReload.assertForeignUnchanged();
    }

    @ParameterizedTest
    @EnumSource(HubKind.class)
    void ordinaryStorageKeepsItsFiniteCapacityThroughProductionEntryAfterUnboundReload(HubKind kind)
            throws ReflectiveOperationException {
        Fixture original = new Fixture(kind, false);
        assertTrue(original.settings().configure(kind.id(), kind.ruleKind, true, "100"));
        original.settings().recordTransferred(kind.id(), kind.ruleKind, 25L);
        original.hub.getOutputInventory().add(kind.stack(), BigNumber.valueOf(100));

        Fixture restored = original.reload();
        assertFalse(restored.settings().hasTarget());
        restored.push();

        assertTrue(BiologicalAE2WirelessOutput.isConnected(restored.hub));
        assertEquals(17L, restored.local.ordinary.inserted);
        assertTrue(restored.local.ordinary.insertCalls > 0);
        assertAmount("83", restored.hub.getOutputInventory().total());
        assertAmount("58", restored.settings().quoteExact(kind.id(), kind.ruleKind, new BigNumber("1000")));
        assertEquals(0, restored.cell.saves);
        assertEquals(0, restored.cell.watcher.probes);
        CompoundTag rulesAfterPartialAcceptance = restored.settings().save();

        restored.push();

        assertEquals(17L, restored.local.ordinary.inserted);
        assertAmount("83", restored.hub.getOutputInventory().total());
        assertEquals(rulesAfterPartialAcceptance, restored.settings().save());
        restored.assertForeignUnchanged();
    }

    @ParameterizedTest
    @EnumSource(HubKind.class)
    void sameGridBindingStillExportsAfterBinaryReload(HubKind kind) throws ReflectiveOperationException {
        Fixture original = new Fixture(kind, true);
        assertTrue(original.settings().setNetworkTarget("minecraft:overworld",
                LOCAL_POS.getX(), LOCAL_POS.getY(), LOCAL_POS.getZ()));
        original.hub.getOutputInventory().add(kind.stack(), BigNumber.valueOf(64));
        assertTrue(BiologicalAE2WirelessOutput.isConnected(original.hub));

        Fixture restored = original.reload();
        assertTrue(restored.settings().hasTarget());
        assertEquals(LOCAL_POS.asLong(), restored.settings().targetPosition());
        restored.push();

        assertTrue(BiologicalAE2WirelessOutput.isConnected(restored.hub));
        assertTrue(restored.hub.getOutputInventory().entries().isEmpty());
        assertAmount("64", restored.cell.persistedInventory().getExactAmount(kind.id()));
        assertEquals(1, restored.cell.saves);
        assertEquals(0, restored.local.ordinary.insertCalls);
        restored.assertForeignUnchanged();
    }

    @ParameterizedTest
    @EnumSource(HubKind.class)
    void validForeignGridBindingRejectsOutputAfterBinaryReload(HubKind kind)
            throws ReflectiveOperationException {
        Fixture original = new Fixture(kind, true);
        BigNumber huge = new BigNumber("1e1000");
        original.hub.getOutputInventory().add(kind.stack(), huge);
        assertTrue(BiologicalAE2WirelessOutput.isConnected(original.hub));
        assertTrue(original.settings().setNetworkTarget("minecraft:overworld",
                FOREIGN_POS.getX(), FOREIGN_POS.getY(), FOREIGN_POS.getZ()));
        CompoundTag boundRules = original.settings().save();

        Fixture restored = original.reload();
        assertTrue(restored.hub.canOperate());
        assertTrue(restored.settings().hasTarget());
        assertEquals("minecraft:overworld", restored.settings().targetDimension());
        assertEquals(FOREIGN_POS.asLong(), restored.settings().targetPosition());
        assertTrue(restored.foreignHost.node.api.isActive());
        assertTrue(restored.foreignHost.node.api.isPowered());
        assertNotSame(restored.local.grid, restored.foreignHost.node.api.getGrid());

        restored.push();

        assertSame(restored.local.grid, restored.bridge.connection.grid);
        assertEquals(1, restored.bridge.connection.attempts);
        assertFalse(BiologicalAE2WirelessOutput.isConnected(restored.hub));
        assertAmount(huge, restored.hub.getOutputInventory().total());
        assertAmount("0", restored.cell.inventory.getExactAmount(kind.id()));
        assertEquals(boundRules, restored.settings().save());
        assertEquals(0, restored.cell.saves);
        assertEquals(0, restored.cell.watcher.probes);
        assertEquals(0, restored.local.mountCalls);
        assertEquals(0, restored.local.invalidations);
        assertEquals(0, restored.local.ordinary.insertCalls);
        restored.assertForeignUnchanged();

        Fixture secondReload = restored.reload();
        secondReload.push();
        assertFalse(BiologicalAE2WirelessOutput.isConnected(secondReload.hub));
        assertAmount(huge, secondReload.hub.getOutputInventory().total());
        assertEquals(boundRules, secondReload.settings().save());
        assertEquals(0, secondReload.cell.saves);
        assertEquals(0, secondReload.local.mountCalls);
        assertEquals(0, secondReload.local.ordinary.insertCalls);
        secondReload.assertForeignUnchanged();
    }

    @ParameterizedTest
    @EnumSource(HubKind.class)
    void destinationSaveFailureStillPersistsBiologicalSourceAndQuota(HubKind kind)
            throws ReflectiveOperationException {
        assertBiologicalSaveFailure(kind, new IllegalStateException("destination save notification failed"));
    }

    @ParameterizedTest
    @EnumSource(HubKind.class)
    void destinationSaveErrorStillPersistsBiologicalSourceAndQuota(HubKind kind)
            throws ReflectiveOperationException {
        assertBiologicalSaveFailure(kind, new AssertionError("destination save notification failed"));
    }

    @ParameterizedTest
    @EnumSource(HubKind.class)
    void biologicalSourceAndCacheNotificationFailuresPreserveTheOriginalFailure(HubKind kind)
            throws ReflectiveOperationException {
        for (boolean reuseFailure : List.of(false, true)) {
            Fixture fixture = new Fixture(kind, true);
            fixture.hub.getOutputInventory().add(kind.stack(), BigNumber.valueOf(100));
            fixture.settings().configure(kind.id(), kind.ruleKind, true, "50");
            RuntimeException failure = new IllegalStateException("destination save notification failed");
            Throwable sourceFailure = reuseFailure ? failure : new IllegalArgumentException("source notification failed");
            RuntimeException cacheFailure = reuseFailure ? failure
                    : new UnsupportedOperationException("network cache notification failed");
            fixture.cell.saveFailure = failure;
            fixture.level.dirtyFailure = sourceFailure;
            fixture.local.invalidationFailure = cacheFailure;

            assertSame(failure, assertThrows(IllegalStateException.class, fixture::push));

            assertAll(
                    () -> assertTrue(fixture.level.dirty.contains(HUB_POS)),
                    () -> assertEquals(1, fixture.local.invalidations),
                    () -> assertEquals(reuseFailure ? List.of() : List.of(sourceFailure, cacheFailure),
                            List.of(failure.getSuppressed())),
                    () -> assertAmount("50", fixture.hub.getOutputInventory().total()),
                    () -> assertAmount("50", fixture.cell.persistedInventory().getExactAmount(kind.id())));
            fixture.assertForeignUnchanged();
        }
    }

    @Test
    void destinationSaveFailureStillPersistsMiningSourceAndQuota() throws ReflectiveOperationException {
        assertMiningSaveFailure(new IllegalStateException("destination save notification failed"), false);
    }

    @Test
    void destinationSaveErrorStillPersistsMiningSourceAndQuota() throws ReflectiveOperationException {
        assertMiningSaveFailure(new AssertionError("destination save notification failed"), false);
    }

    @Test
    void miningSourceAndCacheNotificationFailuresPreserveTheOriginalFailure()
            throws ReflectiveOperationException {
        assertMiningSaveFailure(new IllegalStateException("destination save notification failed"), true);
    }

    @Test
    void miningNormalOutputNotifiesOnceAndEmptyCyclesDoNotDirtyTheSource()
            throws ReflectiveOperationException {
        Fixture fixture = new Fixture(HubKind.CAPTURE, true);
        CosmicMiningHubBlockEntity mining = miningHub(fixture, null);
        var settings = mining.getAE2ExportSettings();
        settings.configure(GOLD, OreProcessingExportSettings.Kind.MINED_ITEM, true, "50");

        MiningHubAE2WirelessOutput.push(mining);

        assertFalse(fixture.level.dirty.contains(HUB_POS));
        assertEquals(0, fixture.local.invalidations);
        mining.getAbsoluteMiningInventory().addItem(new ItemStack(Items.GOLD_INGOT), BigNumber.valueOf(100));
        MiningHubAE2WirelessOutput.push(mining);
        assertTrue(fixture.level.dirty.contains(HUB_POS));
        assertEquals(1, fixture.local.invalidations);
        assertEquals(1, fixture.cell.saves);
        assertAmount("50", mining.getAbsoluteMiningInventory().getItemAmount(GOLD));
        assertAmount("50", fixture.cell.persistedInventory().getExactAmount(GOLD));

        fixture.level.dirty.clear();
        MiningHubAE2WirelessOutput.push(mining);

        assertFalse(fixture.level.dirty.contains(HUB_POS));
        assertEquals(1, fixture.local.invalidations);
        assertEquals(1, fixture.cell.saves);
        fixture.assertForeignUnchanged();
    }

    @ParameterizedTest
    @EnumSource(HubKind.class)
    void biologicalSourceNotificationFailureStillInvalidatesTheAcceptedOutput(HubKind kind)
            throws ReflectiveOperationException {
        for (boolean reuseFailure : List.of(false, true)) {
            Fixture fixture = new Fixture(kind, true);
            fixture.hub.getOutputInventory().add(kind.stack(), BigNumber.valueOf(100));
            fixture.settings().configure(kind.id(), kind.ruleKind, true, "50");
            RuntimeException failure = new IllegalStateException("source notification failed");
            RuntimeException cacheFailure = reuseFailure ? failure
                    : new UnsupportedOperationException("network cache notification failed");
            fixture.level.dirtyFailure = failure;
            fixture.local.invalidationFailure = cacheFailure;

            assertSame(failure, assertThrows(IllegalStateException.class, fixture::push));

            assertAll(
                    () -> assertTrue(fixture.level.dirty.contains(HUB_POS)),
                    () -> assertEquals(1, fixture.local.invalidations),
                    () -> assertEquals(reuseFailure ? List.of() : List.of(cacheFailure),
                            List.of(failure.getSuppressed())),
                    () -> assertAmount("50", fixture.hub.getOutputInventory().total()),
                    () -> assertAmount("50", fixture.cell.persistedInventory().getExactAmount(kind.id())));
            fixture.assertForeignUnchanged();
        }
    }

    @Test
    void miningSourceNotificationFailureStillInvalidatesTheAcceptedOutput() throws ReflectiveOperationException {
        for (boolean reuseFailure : List.of(false, true)) {
            Fixture fixture = new Fixture(HubKind.CAPTURE, true);
            CosmicMiningHubBlockEntity mining = miningHub(fixture, null);
            mining.getAbsoluteMiningInventory().addItem(new ItemStack(Items.GOLD_INGOT), BigNumber.valueOf(100));
            mining.getAE2ExportSettings().configure(GOLD, OreProcessingExportSettings.Kind.MINED_ITEM, true, "50");
            RuntimeException failure = new IllegalStateException("source notification failed");
            RuntimeException cacheFailure = reuseFailure ? failure
                    : new UnsupportedOperationException("network cache notification failed");
            fixture.level.dirtyFailure = failure;
            fixture.local.invalidationFailure = cacheFailure;

            assertSame(failure, assertThrows(IllegalStateException.class, () -> MiningHubAE2WirelessOutput.push(mining)));

            assertAll(
                    () -> assertTrue(fixture.level.dirty.contains(HUB_POS)),
                    () -> assertEquals(1, fixture.local.invalidations),
                    () -> assertEquals(reuseFailure ? List.of() : List.of(cacheFailure),
                            List.of(failure.getSuppressed())),
                    () -> assertAmount("50", mining.getAbsoluteMiningInventory().getItemAmount(GOLD)),
                    () -> assertAmount("50", fixture.cell.persistedInventory().getExactAmount(GOLD)));
            fixture.assertForeignUnchanged();
        }
    }

    private static void assertBiologicalSaveFailure(HubKind kind, Throwable failure)
            throws ReflectiveOperationException {
        Fixture fixture = new Fixture(kind, true);
        fixture.hub.getOutputInventory().add(kind.stack(), BigNumber.valueOf(100));
        fixture.settings().configure(kind.id(), kind.ruleKind, true, "50");
        CompoundTag checkpoint = binaryRoundTrip(fixture.hub.saveWithoutMetadata(registries()));
        fixture.cell.saveFailure = failure;

        assertSame(failure, assertThrows(failure.getClass(), fixture::push));

        assertAll(
                () -> assertTrue(fixture.level.dirty.contains(HUB_POS)),
                () -> assertEquals(1, fixture.local.invalidations),
                () -> assertAmount("50", fixture.hub.getOutputInventory().total()),
                () -> assertAmount("50", fixture.cell.persistedInventory().getExactAmount(kind.id())),
                () -> assertAmount("0", fixture.settings().quoteExact(kind.id(), kind.ruleKind,
                        BigNumber.valueOf(100))));
        Fixture restored = fixture.reloadSavedCheckpoint(checkpoint);
        assertAmount("50", restored.hub.getOutputInventory().total());
        assertAmount("50", restored.cell.persistedInventory().getExactAmount(kind.id()));
        restored.push();
        assertAmount("50", restored.hub.getOutputInventory().total());
        assertAmount("50", restored.cell.persistedInventory().getExactAmount(kind.id()));
        assertEquals(0, restored.cell.saves);
        restored.assertForeignUnchanged();
    }

    private static void assertMiningSaveFailure(Throwable failure, boolean failNotifications)
            throws ReflectiveOperationException {
        Fixture fixture = new Fixture(HubKind.CAPTURE, true);
        CosmicMiningHubBlockEntity mining = miningHub(fixture, null);
        mining.getAbsoluteMiningInventory().addItem(new ItemStack(Items.GOLD_INGOT), BigNumber.valueOf(100));
        var settings = mining.getAE2ExportSettings();
        settings.configure(GOLD, OreProcessingExportSettings.Kind.MINED_ITEM, true, "50");
        CompoundTag checkpoint = binaryRoundTrip(mining.saveWithoutMetadata(registries()));
        fixture.cell.saveFailure = failure;
        RuntimeException sourceFailure = new IllegalArgumentException("source notification failed");
        RuntimeException cacheFailure = new UnsupportedOperationException("network cache notification failed");
        if (failNotifications) {
            fixture.level.dirtyFailure = sourceFailure;
            fixture.local.invalidationFailure = cacheFailure;
        }

        assertSame(failure, assertThrows(failure.getClass(), () -> MiningHubAE2WirelessOutput.push(mining)));

        assertAll(
                () -> assertTrue(fixture.level.dirty.contains(HUB_POS)),
                () -> assertEquals(1, fixture.local.invalidations),
                () -> assertEquals(failNotifications ? List.of(sourceFailure, cacheFailure) : List.of(),
                        List.of(failure.getSuppressed())),
                () -> assertAmount("50", mining.getAbsoluteMiningInventory().getItemAmount(GOLD)),
                () -> assertAmount("50", fixture.cell.persistedInventory().getExactAmount(GOLD)),
                () -> assertAmount("0", settings.quoteExact(GOLD, OreProcessingExportSettings.Kind.MINED_ITEM,
                        BigNumber.valueOf(100))));
        CompoundTag persistedSource = fixture.level.dirty.contains(HUB_POS)
                ? binaryRoundTrip(mining.saveWithoutMetadata(registries())) : checkpoint;
        mining.onChunkUnloaded();
        Fixture restored = new Fixture(HubKind.CAPTURE, true, null,
                stackRoundTrip(fixture.cell.persisted), stackRoundTrip(fixture.foreignCell.persisted));
        CosmicMiningHubBlockEntity restoredMining = miningHub(restored, persistedSource);
        MiningHubAE2WirelessOutput.push(restoredMining);
        assertAmount("50", restoredMining.getAbsoluteMiningInventory().getItemAmount(GOLD));
        assertAmount("50", restored.cell.persistedInventory().getExactAmount(GOLD));
        assertEquals(0, restored.cell.saves);
        restored.assertForeignUnchanged();
    }

    private static CosmicMiningHubBlockEntity miningHub(Fixture fixture, CompoundTag saved)
            throws ReflectiveOperationException {
        Constructor<CosmicMiningHubBlockEntity> constructor = CosmicMiningHubBlockEntity.class.getDeclaredConstructor(
                BlockEntityType.class, BlockPos.class, BlockState.class);
        constructor.setAccessible(true);
        CosmicMiningHubBlockEntity mining = constructor.newInstance(
                BlockEntityType.CHEST, HUB_POS, Blocks.CHEST.defaultBlockState());
        if (saved != null) mining.loadWithComponents(saved, registries());
        fixture.level.place(mining);
        mining.setOwner(OWNER);
        mining.setAE2GridBridge(new MemoryBridge());
        assertTrue(mining.isActiveHub());
        fixture.level.dirty.clear();
        return mining;
    }

    private enum HubKind {
        CAPTURE(BiologicalCatchHubBlockEntity.class, Items.PIG_SPAWN_EGG,
                OreProcessingExportSettings.Kind.MINED_ITEM),
        PROCESSING(BiologicalProcessingHubBlockEntity.class, Items.PORKCHOP,
                OreProcessingExportSettings.Kind.PROCESSED_ITEM);

        private final Class<? extends BiologicalHubBlockEntity> entityType;
        private final Item item;
        private final OreProcessingExportSettings.Kind ruleKind;

        HubKind(Class<? extends BiologicalHubBlockEntity> entityType, Item item,
                OreProcessingExportSettings.Kind ruleKind) {
            this.entityType = entityType;
            this.item = item;
            this.ruleKind = ruleKind;
        }

        private BiologicalHubBlockEntity create() throws ReflectiveOperationException {
            Constructor<? extends BiologicalHubBlockEntity> constructor = entityType.getDeclaredConstructor(
                    BlockEntityType.class, BlockPos.class, BlockState.class);
            constructor.setAccessible(true);
            return constructor.newInstance(BlockEntityType.CHEST, HUB_POS, Blocks.CHEST.defaultBlockState());
        }

        private ItemStack stack() { return new ItemStack(item); }
        private ResourceLocation id() { return BuiltInRegistries.ITEM.getKey(item); }

        private void push(BiologicalHubBlockEntity hub) {
            if (this == CAPTURE) BiologicalAE2WirelessOutput.pushCapture((BiologicalCatchHubBlockEntity) hub);
            else BiologicalAE2WirelessOutput.pushProcessed((BiologicalProcessingHubBlockEntity) hub);
        }
    }

    private static final class Fixture {
        private final HubKind kind;
        private final boolean exact;
        private final MemoryLevel level;
        private final BiologicalHubBlockEntity hub;
        private final MemoryBridge bridge = new MemoryBridge();
        private final Cell cell;
        private final Cell foreignCell;
        private final Network local;
        private final Network foreign;
        private final NodeHost foreignHost;
        private final CompoundTag foreignBefore;

        private Fixture(HubKind kind, boolean exact) throws ReflectiveOperationException {
            this(kind, exact, null, null, null);
        }

        private Fixture(HubKind kind, boolean exact, CompoundTag hubTag,
                        ItemStack cellStack, ItemStack foreignStack) throws ReflectiveOperationException {
            this.kind = kind;
            this.exact = exact;
            level = allocate(MemoryLevel.class);
            level.chunks = allocate(LoadedChunks.class);
            level.chunks.loaded = new HashMap<>();
            level.dirty = new HashSet<>();
            level.storage = new MemoryDataStorage();
            MemoryServer server = allocate(MemoryServer.class);
            server.level = level;
            level.server = server;
            hub = kind.create();
            if (hubTag != null) hub.loadWithComponents(hubTag, registries());
            level.place(hub);
            if (hubTag == null) hub.setOwner(OWNER);
            assertEquals(OWNER, hub.ownerUuid());
            assertTrue(hub.canOperate());
            hub.setAE2GridBridge(bridge);
            cell = new Cell(cellStack == null
                    ? new ItemStack(AE2Integration.DYSON_STORAGE_CELL.get()) : cellStack);
            foreignCell = new Cell(foreignStack == null
                    ? new ItemStack(AE2Integration.DYSON_STORAGE_CELL.get()) : foreignStack);
            if (foreignStack == null) {
                assertAmount("7", foreignCell.inventory.insertExact(kind.id(), BigNumber.valueOf(7), false));
                assertAmount("31", foreignCell.inventory.insertExact(GOLD, BigNumber.valueOf(31), false));
                foreignCell.saves = 0;
            }
            local = new Network(kind, exact ? 0L : 17L);
            foreign = new Network(kind, 1_000L);
            if (exact) local.mounts.add(cell.watcher);
            foreign.mounts.add(foreignCell.watcher);
            level.place(new NodeHost(LOCAL_POS, local.grid));
            foreignHost = new NodeHost(FOREIGN_POS, foreign.grid);
            level.place(foreignHost);
            foreignBefore = stackTag(foreignCell.stack);
            level.dirty.clear();
        }

        private OreProcessingExportSettings settings() { return hub.getAE2ExportSettings(); }
        private void push() { kind.push(hub); }

        private Fixture reload() throws ReflectiveOperationException {
            CompoundTag saved = binaryRoundTrip(hub.saveWithoutMetadata(registries()));
            hub.onChunkUnloaded();
            assertFalse(bridge.hasWirelessConnection());
            Fixture restored = new Fixture(kind, exact, saved,
                    stackRoundTrip(cell.persisted), stackRoundTrip(foreignCell.persisted));
            assertNotSame(hub, restored.hub);
            assertNotSame(level, restored.level);
            assertNotSame(local.grid, restored.local.grid);
            assertNotSame(bridge.connection.api, restored.bridge.connection.api);
            assertEquals(hub.machineIdentity(), restored.hub.machineIdentity());
            assertSettingsPreserved(settings().save(), restored.settings().save());
            return restored;
        }

        private Fixture reloadSavedCheckpoint(CompoundTag checkpoint) throws ReflectiveOperationException {
            CompoundTag saved = level.dirty.contains(HUB_POS)
                    ? binaryRoundTrip(hub.saveWithoutMetadata(registries())) : checkpoint;
            hub.onChunkUnloaded();
            return new Fixture(kind, exact, saved,
                    stackRoundTrip(cell.persisted), stackRoundTrip(foreignCell.persisted));
        }

        private void assertForeignUnchanged() {
            assertEquals(foreignBefore, stackTag(foreignCell.stack));
            assertEquals(foreignBefore, stackTag(foreignCell.persisted));
            assertAmount("7", foreignCell.persistedInventory().getExactAmount(kind.id()));
            assertAmount("31", foreignCell.persistedInventory().getExactAmount(GOLD));
            assertEquals(0, foreignCell.saves);
            assertEquals(0, foreignCell.watcher.probes);
            assertEquals(0, foreign.mountCalls);
            assertEquals(0, foreign.invalidations);
            assertEquals(0, foreign.ordinary.insertCalls);
        }
    }

    private static final class Cell {
        private final ItemStack stack;
        private final DysonStorageCellInventory inventory;
        private final ProbeWatcher watcher;
        private ItemStack persisted;
        private int saves;
        private Throwable saveFailure;

        private Cell(ItemStack stack) {
            this.stack = stack;
            persisted = stackRoundTrip(stack);
            inventory = new DysonStorageCellInventory(stack, () -> {
                saves++;
                persisted = stackRoundTrip(this.stack);
                if (saveFailure instanceof RuntimeException failure) throw failure;
                if (saveFailure instanceof Error failure) throw failure;
            }, DysonStorageCellInventory.Kind.ITEM, true);
            watcher = new ProbeWatcher(inventory);
        }

        private DysonStorageCellInventory persistedInventory() {
            return new DysonStorageCellInventory(stackRoundTrip(persisted), null,
                    DysonStorageCellInventory.Kind.ITEM, true);
        }
    }

    private static final class ProbeWatcher extends DriveWatcher {
        private int probes;

        private ProbeWatcher(DysonStorageCellInventory inventory) {
            super(inventory, () -> { });
        }

        @Override
        public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            assertEquals(Actionable.SIMULATE, mode, "exact output must not commit through the finite API");
            assertEquals(1L, amount, "mounted-cell checks must remain permission probes");
            probes++;
            return super.insert(key, amount, mode, source);
        }
    }

    private static final class Network {
        private final List<MEStorage> mounts = new ArrayList<>();
        private final DysonBatchTestSupport.Ordinary ordinary;
        private final IGrid grid;
        private int mountCalls;
        private int invalidations;
        private RuntimeException invalidationFailure;

        private Network(HubKind kind, long capacity) {
            ordinary = new DysonBatchTestSupport.Ordinary(AEItemKey.of(kind.item), capacity, 0L);
            IEnergyService energy = DysonBatchTestSupport.proxy(IEnergyService.class,
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "isNetworkPowered" -> true;
                        case "extractAEPower" -> arguments[0];
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
            IStorageService storage = DysonBatchTestSupport.proxy(IStorageService.class,
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "getInventory" -> ordinary;
                        case "invalidateCache" -> {
                            invalidations++;
                            if (invalidationFailure != null) throw invalidationFailure;
                            yield null;
                        }
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
            IStorageProvider provider = target -> {
                mountCalls++;
                mounts.forEach(mount -> target.mount(mount, 0));
            };
            List<IGridNode> nodes = new ArrayList<>();
            grid = DysonBatchTestSupport.proxy(IGrid.class, (proxy, method, arguments) ->
                    switch (method.getName()) {
                        case "getNodes" -> nodes;
                        case "getEnergyService" -> energy;
                        case "getStorageService" -> storage;
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
            nodes.add(DysonBatchTestSupport.proxy(IGridNode.class, (proxy, method, arguments) ->
                    switch (method.getName()) {
                        case "getGrid" -> grid;
                        case "isActive" -> true;
                        case "getService" -> arguments[0] == IStorageProvider.class ? provider : null;
                        default -> throw new UnsupportedOperationException(method.getName());
                    }));
        }
    }

    private static final class MemoryBridge implements AE2GridNodeBridge, IInWorldGridNodeHost,
            AE2WirelessGridConnection {
        private final AE2ConnectionTestSupport.Node connection = new AE2ConnectionTestSupport.Node(true, false);

        @Override public Object capability() { return this; }
        @Override public IGridNode getGridNode(Direction direction) { return connection.api; }
        @Override public boolean connectWireless(IGridNode target) { return connection.connectWireless(target); }
        @Override public boolean hasWirelessConnection() { return connection.hasWirelessConnection(); }
        @Override public void disconnectWireless() { connection.disconnectWireless(); }
        @Override public CompoundTag save() { return new CompoundTag(); }
        @Override public void load(CompoundTag tag) { assertTrue(tag.isEmpty()); }
        @Override public void onLoad() { }
        @Override public void onChunkUnloaded() { disconnectWireless(); }
        @Override public void setRemoved() { disconnectWireless(); }
        @Override public void clearRemoved() { }
        @Override public void refreshStorage() { }
    }

    private static final class NodeHost extends BlockEntity implements IInWorldGridNodeHost {
        private final AE2ConnectionTestSupport.Node node = new AE2ConnectionTestSupport.Node(true, true);

        private NodeHost(BlockPos position, IGrid grid) {
            super(BlockEntityType.CHEST, position, Blocks.CHEST.defaultBlockState());
            node.grid = grid;
        }

        @Override public IGridNode getGridNode(Direction direction) { return node.api; }
    }

    private static final class MemoryServer extends DedicatedServer {
        private MemoryLevel level;

        private MemoryServer() {
            super(null, null, null, null, null, null, null, null);
            throw new AssertionError("fixture must not start a server");
        }

        @Override public ServerLevel getLevel(ResourceKey<Level> dimension) {
            return Level.OVERWORLD.equals(dimension) ? level : null;
        }
    }

    private static final class MemoryDataStorage extends DimensionDataStorage {
        private final Map<String, SavedData> values = new HashMap<>();

        private MemoryDataStorage() { super(null, null, registries()); }

        @Override
        @SuppressWarnings("unchecked")
        public <T extends SavedData> T get(SavedData.Factory<T> factory, String name) {
            return (T) values.get(name);
        }

        @Override public void set(String name, SavedData value) { values.put(name, value); }
        @Override public void save() { throw new AssertionError("fixture must not write world data"); }
    }

    private static final class MemoryLevel extends ServerLevel {
        private LoadedChunks chunks;
        private MinecraftServer server;
        private MemoryDataStorage storage;
        private Set<BlockPos> dirty;
        private Throwable dirtyFailure;

        private MemoryLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("fixture must not start a game world");
        }

        private void place(BlockEntity entity) throws ReflectiveOperationException {
            long position = new ChunkPos(entity.getBlockPos()).toLong();
            LoadedChunk chunk = chunks.loaded.get(position);
            if (chunk == null) {
                chunk = allocate(LoadedChunk.class);
                chunk.entities = new HashMap<>();
                chunks.loaded.put(position, chunk);
            }
            chunk.entities.put(entity.getBlockPos(), entity);
            entity.setLevel(this);
        }

        @Override public ServerChunkCache getChunkSource() { return chunks; }
        @Override public MinecraftServer getServer() { return server; }
        @Override public DimensionDataStorage getDataStorage() { return storage; }
        @Override public ResourceKey<Level> dimension() { return Level.OVERWORLD; }
        @Override public long getGameTime() { return 100L; }
        @Override public boolean hasChunkAt(BlockPos position) {
            return chunks.loaded.containsKey(new ChunkPos(position).toLong());
        }
        @Override public BlockEntity getBlockEntity(BlockPos position) {
            LoadedChunk chunk = chunks.loaded.get(new ChunkPos(position).toLong());
            assertNotNull(chunk, "production output must not query unloaded block entities");
            return chunk.entities.get(position);
        }
        @Override public BlockState getBlockState(BlockPos position) {
            BlockEntity entity = getBlockEntity(position);
            return entity == null ? Blocks.AIR.defaultBlockState() : entity.getBlockState();
        }
        @Override public void blockEntityChanged(BlockPos position) {
            dirty.add(position.immutable());
            if (dirtyFailure instanceof RuntimeException failure) throw failure;
            if (dirtyFailure instanceof Error failure) throw failure;
        }
        @Override public void updateNeighbourForOutputSignal(BlockPos position, Block block) { }
        @Override public void invalidateCapabilities(BlockPos position) { }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(BlockCapability<T, Void> capability, BlockPos position,
                                   BlockState state, BlockEntity entity) {
            assertSame(AECapabilities.IN_WORLD_GRID_NODE_HOST, capability);
            assertSame(getBlockEntity(position), entity);
            if (entity instanceof BiologicalHubBlockEntity biological) {
                return (T) biological.getAE2GridBridge().capability();
            }
            assertTrue(entity instanceof CosmicMiningHubBlockEntity);
            return (T) ((CosmicMiningHubBlockEntity) entity).getAE2GridBridge().capability();
        }
    }

    private static final class LoadedChunks extends ServerChunkCache {
        private Map<Long, LoadedChunk> loaded;

        private LoadedChunks() {
            super(null, null, null, null, null, null, 0, 0, false, null, null, null);
            throw new AssertionError("fixture must not start a chunk source");
        }

        @Override public LevelChunk getChunkNow(int chunkX, int chunkZ) {
            return loaded.get(ChunkPos.asLong(chunkX, chunkZ));
        }
        @Override public ChunkAccess getChunk(int chunkX, int chunkZ, ChunkStatus status, boolean load) {
            throw new AssertionError("production discovery must not load or generate chunks");
        }
    }

    private static final class LoadedChunk extends LevelChunk {
        private Map<BlockPos, BlockEntity> entities;

        private LoadedChunk() {
            super(null, null);
            throw new AssertionError("fixture must not construct a game chunk");
        }

        @Override public Map<BlockPos, BlockEntity> getBlockEntities() { return entities; }
    }

    private static RegistryAccess registries() {
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    private static CompoundTag stackTag(ItemStack stack) {
        return (CompoundTag) stack.save(registries());
    }

    private static ItemStack stackRoundTrip(ItemStack stack) {
        return ItemStack.parseOptional(registries(), binaryRoundTrip(stackTag(stack)));
    }

    private static CompoundTag binaryRoundTrip(CompoundTag tag) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            NbtIo.write(tag, new DataOutputStream(bytes));
            return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        } catch (IOException exception) {
            throw new AssertionError("in-memory binary NBT round trip failed", exception);
        }
    }

    private static void assertSettingsPreserved(CompoundTag expected, CompoundTag actual) {
        CompoundTag expectedFields = expected.copy();
        CompoundTag actualFields = actual.copy();
        for (String rulesKey : List.of("minedItemRules", "processedItemRules", "fluidRules")) {
            ListTag expectedRules = expectedFields.getList(rulesKey, Tag.TAG_COMPOUND);
            ListTag actualRules = actualFields.getList(rulesKey, Tag.TAG_COMPOUND);
            assertEquals(expectedRules.size(), actualRules.size());
            for (int index = 0; index < expectedRules.size(); index++) {
                CompoundTag expectedRule = expectedRules.getCompound(index);
                CompoundTag actualRule = actualRules.getCompound(index);
                assertEquals(expectedRule.contains("transferredExact"), actualRule.contains("transferredExact"));
                if (!expectedRule.contains("transferredExact")) continue;
                BigNumber expectedAmount = BigNumberNbt.read(expectedRule, "transferredExact", BigNumber.valueOf(-1));
                BigNumber actualAmount = BigNumberNbt.read(actualRule, "transferredExact", BigNumber.valueOf(-1));
                assertTrue(expectedAmount.signum() >= 0);
                assertTrue(actualAmount.signum() >= 0);
                assertAmount(expectedAmount, actualAmount);
                expectedRule.remove("transferredExact");
                actualRule.remove("transferredExact");
            }
        }
        assertEquals(expectedFields, actualFields);
    }

    private static void assertAmount(String expected, BigNumber actual) {
        assertAmount(new BigNumber(expected), actual);
    }

    private static void assertAmount(BigNumber expected, BigNumber actual) {
        assertEquals(0, expected.compareTo(actual));
    }

    private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field singleton = unsafeType.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        return type.cast(unsafeType.getMethod("allocateInstance", Class.class)
                .invoke(singleton.get(null), type));
    }
}
