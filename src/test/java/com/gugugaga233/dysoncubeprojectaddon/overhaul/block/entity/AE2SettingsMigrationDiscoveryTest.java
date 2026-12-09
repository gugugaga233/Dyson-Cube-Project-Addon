package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.world.HubOwnershipSavedData;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

@Isolated("Temporarily isolates the mining hub AE output callback")
class AE2SettingsMigrationDiscoveryTest {
    private static final UUID OWNER = UUID.fromString("6c2dc6c0-f0c7-4d7a-9d47-1b16c9b76c1c");
    private static final UUID FOREIGN_OWNER = UUID.fromString("b70fd841-3db8-4b20-b908-e9d7255d67b1");
    private static final BlockPos HUB_POS = new BlockPos(15, 64, 15);
    private static final BlockPos TARGET_POS = new BlockPos(24, 70, -4);
    private static final String IRON_RULE = "minecraft:iron_ingot,true,100,10";
    private static final String GOLD_RULE = "minecraft:gold_ingot,true,200,20";

    @Test
    void serverTickMigratesAdjacentLegacySettingsOnFifthTick() throws Exception {
        try (Fixture fixture = new Fixture()) {
            OreProcessingHubBlockEntity processor = fixture.processor(HUB_POS.east(),
                    legacyTag(OWNER, "minecraft:iron_ingot", "100", "10"));
            CompoundTag before = save(processor);
            CompoundTag settingsBefore = fixture.hub.getAE2ExportSettings().save();

            fixture.tick(4);

            assertEquals(before, save(processor));
            assertEquals(settingsBefore, fixture.hub.getAE2ExportSettings().save());
            assertMigrationPositions(fixture.hub, Set.of());

            fixture.tick(1);

            assertRules(fixture.hub, IRON_RULE);
            assertCleared(processor);
            assertMigrationPositions(fixture.hub, Set.of(processor.getBlockPos().asLong()));
            CompoundTag migrated = fixture.hub.getAE2ExportSettings().save();
            fixture.tick(10);
            assertEquals(migrated, fixture.hub.getAE2ExportSettings().save());
            assertCleared(processor);
            assertMigrationPositions(fixture.hub, Set.of(processor.getBlockPos().asLong()));
        }
    }

    @Test
    void publicMigrationDiscoversAdjacentProcessorsAndRemainsIdempotentAfterReload() throws Exception {
        CompoundTag legacyFirst = legacyTag(OWNER, "minecraft:iron_ingot", "100", "10");
        CompoundTag hubSaved;
        CompoundTag firstSaved;
        CompoundTag secondSaved;
        CompoundTag migratedSettings;
        Set<Long> positions = Set.of(HUB_POS.west().asLong(), HUB_POS.east().asLong());
        try (Fixture fixture = new Fixture()) {
            OreProcessingHubBlockEntity first = fixture.processor(HUB_POS.west(), legacyFirst);
            OreProcessingHubBlockEntity second = fixture.processor(HUB_POS.east(),
                    legacyTag(OWNER, "minecraft:gold_ingot", "200", "20"));

            assertEquals(Set.of(first, second), new HashSet<>(fixture.hub.getConnectedProcessingHubs()));
            assertTrue(fixture.hub.migrateLegacyAE2Settings(first));
            assertTrue(fixture.hub.migrateLegacyAE2Settings(second));
            assertRules(fixture.hub, IRON_RULE + ";" + GOLD_RULE);
            assertCleared(first);
            assertCleared(second);
            assertMigrationPositions(fixture.hub, positions);
            migratedSettings = fixture.hub.getAE2ExportSettings().save();
            assertTrue(fixture.hub.migrateLegacyAE2Settings(first));
            assertTrue(fixture.hub.migrateLegacyAE2Settings(second));
            assertEquals(migratedSettings, fixture.hub.getAE2ExportSettings().save());
            hubSaved = roundTrip(save(fixture.hub));
            firstSaved = roundTrip(save(first));
            secondSaved = roundTrip(save(second));
        }

        try (Fixture restored = new Fixture(hubSaved)) {
            OreProcessingHubBlockEntity first = restored.processor(HUB_POS.west(), firstSaved);
            OreProcessingHubBlockEntity second = restored.processor(HUB_POS.east(), secondSaved);
            assertEquals(migratedSettings, restored.hub.getAE2ExportSettings().save());
            assertMigrationPositions(restored.hub, positions);
            assertTrue(restored.hub.migrateLegacyAE2Settings(first));
            assertTrue(restored.hub.migrateLegacyAE2Settings(second));
            restored.tick(10);
            assertEquals(migratedSettings, restored.hub.getAE2ExportSettings().save());
            assertCleared(first);
            assertCleared(second);

            OreProcessingHubBlockEntity stale = restored.processor(HUB_POS.west(), roundTrip(legacyFirst));
            CompoundTag staleSettings = stale.legacyAE2ExportSettings().save();
            restored.tick(5);
            assertFalse(stale.legacyAE2OutputEnabled());
            assertEquals(staleSettings, stale.legacyAE2ExportSettings().save());
            assertTrue(restored.hub.migrateLegacyAE2Settings(stale));
            assertTrue(restored.hub.migrateLegacyAE2Settings(stale));
            assertEquals(migratedSettings, restored.hub.getAE2ExportSettings().save());
            assertMigrationPositions(restored.hub, positions);
        }
    }

    @Test
    void serverTickSkipsUnloadedProcessorUntilItsChunkLoads() throws Exception {
        try (Fixture fixture = new Fixture()) {
            OreProcessingHubBlockEntity loaded = fixture.processor(HUB_POS.west(),
                    legacyTag(OWNER, "minecraft:iron_ingot", "100", "10"));
            OreProcessingHubBlockEntity unloaded = fixture.processor(HUB_POS.east(),
                    legacyTag(OWNER, "minecraft:gold_ingot", "200", "20"));
            CompoundTag unloadedBefore = save(unloaded);
            fixture.level.unloadedChunks.add(new ChunkPos(unloaded.getBlockPos()));

            fixture.tick(10);

            assertRules(fixture.hub, IRON_RULE);
            assertCleared(loaded);
            assertEquals(unloadedBefore, save(unloaded));
            assertMigrationPositions(fixture.hub, Set.of(loaded.getBlockPos().asLong()));
            assertFalse(fixture.level.lookups.contains(unloaded.getBlockPos()));
            assertEquals(List.of(loaded), fixture.hub.getConnectedProcessingHubs());

            fixture.level.unloadedChunks.clear();
            fixture.tick(5);

            assertRules(fixture.hub, IRON_RULE + ";" + GOLD_RULE);
            assertCleared(unloaded);
            assertMigrationPositions(fixture.hub,
                    Set.of(loaded.getBlockPos().asLong(), unloaded.getBlockPos().asLong()));
        }
    }

    @Test
    void publicMigrationAndServerTickRejectForeignAndDisconnectedProcessors() throws Exception {
        try (Fixture fixture = new Fixture()) {
            OreProcessingHubBlockEntity authorized = fixture.processor(HUB_POS.west(),
                    legacyTag(OWNER, "minecraft:iron_ingot", "100", "10"));
            OreProcessingHubBlockEntity foreign = fixture.processor(HUB_POS.north(),
                    legacyTag(FOREIGN_OWNER, "minecraft:gold_ingot", "200", "20"));
            fixture.level.place(new ChestBlockEntity(HUB_POS.east(), Blocks.CHEST.defaultBlockState()));
            OreProcessingHubBlockEntity disconnected = fixture.processor(HUB_POS.east(2),
                    legacyTag(OWNER, "minecraft:diamond", "300", "30"));
            CompoundTag foreignBefore = save(foreign);
            CompoundTag disconnectedBefore = save(disconnected);
            CompoundTag settingsBefore = fixture.hub.getAE2ExportSettings().save();

            assertFalse(fixture.hub.migrateLegacyAE2Settings(null));
            assertFalse(fixture.hub.migrateLegacyAE2Settings(foreign));
            assertFalse(fixture.hub.migrateLegacyAE2Settings(disconnected));
            assertEquals(settingsBefore, fixture.hub.getAE2ExportSettings().save());
            assertMigrationPositions(fixture.hub, Set.of());
            assertEquals(List.of(authorized), fixture.hub.getConnectedProcessingHubs());

            fixture.tick(10);

            assertRules(fixture.hub, IRON_RULE);
            assertCleared(authorized);
            assertEquals(foreignBefore, save(foreign));
            assertEquals(disconnectedBefore, save(disconnected));
            assertFalse(fixture.hub.migrateLegacyAE2Settings(foreign));
            assertFalse(fixture.hub.migrateLegacyAE2Settings(disconnected));
            assertRules(fixture.hub, IRON_RULE);
            assertMigrationPositions(fixture.hub, Set.of(authorized.getBlockPos().asLong()));
        }
    }

    @Test
    void publicMigrationRejectsAnUnloadedConnectionWithoutReadingItsBlockEntity() throws Exception {
        try (Fixture fixture = new Fixture()) {
            OreProcessingHubBlockEntity processor = fixture.processor(HUB_POS.east(),
                    legacyTag(OWNER, "minecraft:iron_ingot", "100", "10"));
            CompoundTag processorBefore = save(processor);
            CompoundTag hubBefore = save(fixture.hub);
            fixture.level.unloadedChunks.add(new ChunkPos(HUB_POS));

            assertFalse(fixture.hub.migrateLegacyAE2Settings(processor));
            assertEquals(processorBefore, save(processor));
            assertEquals(hubBefore, save(fixture.hub));
            assertFalse(fixture.level.lookups.contains(HUB_POS));

            fixture.level.unloadedChunks.clear();
            assertTrue(fixture.hub.migrateLegacyAE2Settings(processor));
            assertRules(fixture.hub, IRON_RULE);
            assertCleared(processor);
            assertMigrationPositions(fixture.hub, Set.of(processor.getBlockPos().asLong()));
        }
    }

    @Test
    void serverTickClaimsOwnerlessLegacyProcessorBeforeMigratingSettings() throws Exception {
        try (Fixture fixture = new Fixture()) {
            OreProcessingHubBlockEntity processor = fixture.processor(HUB_POS.west(),
                    legacyTag(null, "minecraft:iron_ingot", "100", "10"));
            assertEquals(null, processor.ownerUuid());

            fixture.tick(5);

            assertEquals(OWNER, processor.ownerUuid());
            assertRules(fixture.hub, IRON_RULE);
            assertCleared(processor);
            assertMigrationPositions(fixture.hub, Set.of(processor.getBlockPos().asLong()));
        }
    }

    private static void assertRules(CosmicMiningHubBlockEntity hub, String processedRules) {
        OreProcessingExportSettings settings = hub.getAE2ExportSettings();
        assertEquals("minecraft:overworld", settings.targetDimension());
        assertEquals(TARGET_POS.asLong(), settings.targetPosition());
        assertEquals(processedRules, settings.encodeRules(OreProcessingExportSettings.Kind.PROCESSED_ITEM));
        assertEquals("", settings.encodeRules(OreProcessingExportSettings.Kind.MINED_ITEM));
        assertEquals("", settings.encodeRules(OreProcessingExportSettings.Kind.FLUID));
    }

    private static void assertCleared(OreProcessingHubBlockEntity processor) {
        assertFalse(processor.legacyAE2OutputEnabled());
        assertEquals(new OreProcessingExportSettings().save(), processor.legacyAE2ExportSettings().save());
    }

    private static void assertMigrationPositions(CosmicMiningHubBlockEntity hub, Set<Long> expected) {
        CompoundTag saved = save(hub);
        long[] actual = saved.getLongArray("ae2MigratedProcessorPositions");
        assertEquals(expected, Arrays.stream(actual).boxed().collect(Collectors.toSet()));
        assertEquals(expected.size(), actual.length);
        assertEquals(0, saved.getLongArray("ae2LegacyTargetConflicts").length);
        assertEquals(0, saved.getLongArray("ae2LegacyEnabledConflicts").length);
        assertEquals(0, hub.getAE2LegacyTargetConflictCount());
    }

    private static CompoundTag legacyTag(UUID owner, String id, String limit, String transferred) {
        CompoundTag tag = new CompoundTag();
        if (owner != null) tag.putUUID("ownerUuid", owner);
        tag.putBoolean("ae2OutputEnabled", true);
        CompoundTag settings = new CompoundTag();
        settings.putString("targetDimension", "minecraft:overworld");
        settings.putLong("targetPosition", TARGET_POS.asLong());
        CompoundTag rule = new CompoundTag();
        rule.putString("id", id);
        rule.putBoolean("enabled", true);
        rule.putString("limit", limit);
        rule.putString("transferred", transferred);
        ListTag rules = new ListTag();
        rules.add(rule);
        settings.put("rules", rules);
        tag.put("ae2ExportSettings", settings);
        return tag;
    }

    private static CompoundTag save(CosmicMiningHubBlockEntity hub) {
        CompoundTag saved = new CompoundTag();
        hub.saveAdditional(saved, null);
        return saved;
    }

    private static CompoundTag save(OreProcessingHubBlockEntity processor) {
        CompoundTag saved = new CompoundTag();
        processor.saveAdditional(saved, null);
        return saved;
    }

    private static CompoundTag roundTrip(CompoundTag tag) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.write(tag, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    private static final class Fixture implements AutoCloseable {
        private final DiscoveryLevel level;
        private final ActiveHub hub;
        private final Field outputHandler;
        private final Object previousOutputHandler;

        private Fixture() throws ReflectiveOperationException {
            this(new CompoundTag());
        }

        private Fixture(CompoundTag saved) throws ReflectiveOperationException {
            Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
            Field singleton = unsafeType.getDeclaredField("theUnsafe");
            singleton.setAccessible(true);
            level = (DiscoveryLevel) unsafeType.getMethod("allocateInstance", Class.class)
                    .invoke(singleton.get(null), DiscoveryLevel.class);
            level.entities = new HashMap<>();
            level.unloadedChunks = new HashSet<>();
            level.lookups = new HashSet<>();
            hub = new ActiveHub();
            CompoundTag hubTag = saved.copy();
            hubTag.putUUID("ownerUuid", OWNER);
            hubTag.putBoolean("running", false);
            hub.loadAdditional(hubTag, null);
            level.place(hub);
            outputHandler = CosmicMiningHubBlockEntity.class.getDeclaredField("ae2OutputHandler");
            outputHandler.setAccessible(true);
            previousOutputHandler = outputHandler.get(null);
            outputHandler.set(null, (Consumer<CosmicMiningHubBlockEntity>) ignored -> { });
        }

        private OreProcessingHubBlockEntity processor(BlockPos position, CompoundTag tag) {
            OreProcessingHubBlockEntity processor = new OreProcessingHubBlockEntity(
                    BlockEntityType.CHEST, position, Blocks.CHEST.defaultBlockState());
            processor.loadAdditional(tag.copy(), null);
            level.place(processor);
            return processor;
        }

        private void tick(int count) {
            for (int index = 0; index < count; index++) hub.tick();
        }

        @Override
        public void close() throws IllegalAccessException {
            outputHandler.set(null, previousOutputHandler);
        }
    }

    private static final class DiscoveryLevel extends ServerLevel {
        private Map<BlockPos, BlockEntity> entities;
        private Set<ChunkPos> unloadedChunks;
        private Set<BlockPos> lookups;

        private DiscoveryLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("fixture must not start a game world");
        }

        private void place(BlockEntity entity) {
            entities.put(entity.getBlockPos(), entity);
            entity.setLevel(this);
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos position) {
            assertTrue(hasChunkAt(position), "Discovery must not read an unloaded chunk at " + position);
            lookups.add(position.immutable());
            return entities.get(position);
        }

        @Override public boolean hasChunkAt(BlockPos position) {
            return !unloadedChunks.contains(new ChunkPos(position));
        }
        @Override public ResourceKey<Level> dimension() { return Level.OVERWORLD; }
        @Override public void blockEntityChanged(BlockPos position) { }
        @Override public void updateNeighbourForOutputSignal(BlockPos position, Block block) { }
    }

    private static final class ActiveHub extends CosmicMiningHubBlockEntity {
        private final HubOwnershipSavedData ownership = new HubOwnershipSavedData();

        private ActiveHub() {
            super(BlockEntityType.CHEST, HUB_POS, Blocks.CHEST.defaultBlockState());
        }

        @Override
        public boolean isActiveHub() {
            return getLevel() != null && !getLevel().isClientSide
                    && ownership.claim("cosmic_mining_hub", ownerUuid(), getLevel().dimension(), getBlockPos());
        }
    }
}
