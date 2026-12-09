package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.Arrays;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.Test;

class AE2SettingsMigrationBlockEntityTest {
    private static final UUID OWNER = UUID.fromString("6c2dc6c0-f0c7-4d7a-9d47-1b16c9b76c1c");
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation GOLD = ResourceLocation.parse("minecraft:gold_ingot");
    private static final BlockPos CENTRAL_POS = new BlockPos(0, 64, 0);
    private static final BlockPos FIRST_PROCESSOR_POS = new BlockPos(1, 64, 0);
    private static final BlockPos SECOND_PROCESSOR_POS = new BlockPos(2, 64, 0);
    private static final BlockEntityType<?> TEST_TYPE = BlockEntityType.CHEST;
    private static final net.minecraft.world.level.block.state.BlockState TEST_STATE =
            Blocks.CHEST.defaultBlockState();

    @Test
    void cosmicMiningHubRoundTripPreservesMigrationFields() {
        CosmicMiningHubBlockEntity original = new CosmicMiningHubBlockEntity(
                TEST_TYPE, CENTRAL_POS, TEST_STATE);
        CompoundTag input = new CompoundTag();
        input.putUUID("ownerUuid", OWNER);

        OreProcessingExportSettings settings = new OreProcessingExportSettings();
        assertTrue(settings.setNetworkTarget("minecraft:overworld", 12, 70, -4));
        assertTrue(settings.configure(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                true, "100"));
        settings.recordTransferred(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 25);
        input.put("ae2ExportSettings", settings.save());
        input.putLongArray("ae2MigratedProcessorPositions", new long[]{FIRST_PROCESSOR_POS.asLong()});
        input.putLongArray("ae2LegacyTargetConflicts", new long[]{SECOND_PROCESSOR_POS.asLong()});
        input.putLongArray("ae2LegacyEnabledConflicts", new long[]{SECOND_PROCESSOR_POS.asLong()});

        original.loadAdditional(nbtRoundTrip(input), null);

        CompoundTag saved = new CompoundTag();
        original.saveAdditional(saved, null);
        saved = nbtRoundTrip(saved);
        CosmicMiningHubBlockEntity restored = new CosmicMiningHubBlockEntity(
                TEST_TYPE, CENTRAL_POS, TEST_STATE);
        restored.loadAdditional(saved, null);

        assertEquals(OWNER, restored.ownerUuid());
        assertEquals("minecraft:overworld", restored.getAE2ExportSettings().targetDimension());
        assertEquals(BlockPos.asLong(12, 70, -4), restored.getAE2ExportSettings().targetPosition());
        assertEquals("minecraft:iron_ingot,true,100,25",
                restored.getAE2ExportSettings().encodeRules(
                        OreProcessingExportSettings.Kind.PROCESSED_ITEM));
        assertEquals(Set.of(FIRST_PROCESSOR_POS.asLong()), asLongSet(
                saved.getLongArray("ae2MigratedProcessorPositions")));
        assertArrayEquals(new long[]{SECOND_PROCESSOR_POS.asLong()},
                saved.getLongArray("ae2LegacyTargetConflicts"));
        assertArrayEquals(new long[]{SECOND_PROCESSOR_POS.asLong()},
                saved.getLongArray("ae2LegacyEnabledConflicts"));
    }

    @Test
    void oreProcessingHubRoundTripPreservesLegacySettingsBeforeMigration() {
        OreProcessingHubBlockEntity original = new OreProcessingHubBlockEntity(
                TEST_TYPE, FIRST_PROCESSOR_POS, TEST_STATE);
        original.loadAdditional(nbtRoundTrip(processorTag(FIRST_PROCESSOR_POS, "minecraft:the_nether",
                new BlockPos(12, 70, -4), IRON, "100", "40")), null);

        CompoundTag saved = new CompoundTag();
        original.saveAdditional(saved, null);
        saved = nbtRoundTrip(saved);
        OreProcessingHubBlockEntity restored = new OreProcessingHubBlockEntity(
                TEST_TYPE, FIRST_PROCESSOR_POS, TEST_STATE);
        restored.loadAdditional(saved, null);

        assertEquals(OWNER, restored.ownerUuid());
        assertTrue(restored.legacyAE2OutputEnabled());
        assertEquals("minecraft:the_nether", restored.legacyAE2ExportSettings().targetDimension());
        assertEquals("minecraft:iron_ingot,true,100,40",
                restored.legacyAE2ExportSettings().encodeRules(
                        OreProcessingExportSettings.Kind.MINED_ITEM));
    }

    @Test
    void multipleProcessorsMergeDistinctFieldsAndPersistCompletion() {
        CosmicMiningHubBlockEntity central = new CosmicMiningHubBlockEntity(
                TEST_TYPE, CENTRAL_POS, TEST_STATE);
        OreProcessingHubBlockEntity first = processor(FIRST_PROCESSOR_POS, IRON, "100", "10");
        OreProcessingHubBlockEntity second = processor(SECOND_PROCESSOR_POS, GOLD, "200", "20");

        assertTrue(central.migrateConnectedLegacyAE2Settings(first));
        assertTrue(central.migrateConnectedLegacyAE2Settings(second));
        assertFalse(first.legacyAE2OutputEnabled());
        assertFalse(second.legacyAE2OutputEnabled());
        assertFalse(first.legacyAE2ExportSettings().hasTarget());
        assertFalse(second.legacyAE2ExportSettings().hasTarget());

        CompoundTag saved = new CompoundTag();
        central.saveAdditional(saved, null);
        saved = nbtRoundTrip(saved);
        CosmicMiningHubBlockEntity restored = new CosmicMiningHubBlockEntity(
                TEST_TYPE, CENTRAL_POS, TEST_STATE);
        restored.loadAdditional(saved, null);
        OreProcessingHubBlockEntity restoredFirst = processor(FIRST_PROCESSOR_POS,
                IRON, "100", "10");
        CompoundTag firstSaved = new CompoundTag();
        first.saveAdditional(firstSaved, null);
        restoredFirst.loadAdditional(nbtRoundTrip(firstSaved), null);
        OreProcessingHubBlockEntity restoredSecond = processor(SECOND_PROCESSOR_POS,
                GOLD, "200", "20");
        CompoundTag secondSaved = new CompoundTag();
        second.saveAdditional(secondSaved, null);
        restoredSecond.loadAdditional(nbtRoundTrip(secondSaved), null);

        assertTrue(restored.migrateConnectedLegacyAE2Settings(restoredFirst));
        assertTrue(restored.migrateConnectedLegacyAE2Settings(restoredSecond));
        OreProcessingHubBlockEntity staleProcessor = processor(FIRST_PROCESSOR_POS, IRON, "100", "10");
        assertTrue(restored.migrateConnectedLegacyAE2Settings(staleProcessor));
        assertTrue(restored.migrateConnectedLegacyAE2Settings(staleProcessor));
        assertFalse(staleProcessor.legacyAE2OutputEnabled());

        assertEquals("minecraft:iron_ingot,true,100,10;minecraft:gold_ingot,true,200,20",
                restored.getAE2ExportSettings().encodeRules(
                        OreProcessingExportSettings.Kind.PROCESSED_ITEM));
        CompoundTag afterRestart = new CompoundTag();
        restored.saveAdditional(afterRestart, null);
        afterRestart = nbtRoundTrip(afterRestart);
        assertEquals(Set.of(FIRST_PROCESSOR_POS.asLong(), SECOND_PROCESSOR_POS.asLong()), asLongSet(
                afterRestart.getLongArray("ae2MigratedProcessorPositions")));
    }

    @Test
    void conflictingProcessorKeepsItsFieldsForRetryAndPersistsConflict() {
        CosmicMiningHubBlockEntity central = new CosmicMiningHubBlockEntity(
                TEST_TYPE, CENTRAL_POS, TEST_STATE);
        OreProcessingExportSettings centralSettings = central.getAE2ExportSettings();
        assertTrue(centralSettings.setNetworkTarget("minecraft:overworld", 0, 64, 0));
        assertTrue(centralSettings.configure(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                true, "100"));
        centralSettings.recordTransferred(IRON, OreProcessingExportSettings.Kind.PROCESSED_ITEM, 25);

        OreProcessingHubBlockEntity conflicting = newProcessor(FIRST_PROCESSOR_POS);
        conflicting.loadAdditional(processorTag(FIRST_PROCESSOR_POS, "minecraft:the_nether",
                new BlockPos(12, 70, -4), IRON, "50", "10"), null);

        assertTrue(central.migrateConnectedLegacyAE2Settings(conflicting));
        assertEquals(1, central.getAE2LegacyTargetConflictCount());
        assertFalse(conflicting.legacyAE2OutputEnabled());
        assertTrue(conflicting.legacyAE2ExportSettings().hasTarget());
        assertEquals("minecraft:iron_ingot,true,50,10",
                conflicting.legacyAE2ExportSettings().encodeRules(
                        OreProcessingExportSettings.Kind.MINED_ITEM));

        CompoundTag centralSaved = new CompoundTag();
        central.saveAdditional(centralSaved, null);
        centralSaved = nbtRoundTrip(centralSaved);
        CompoundTag processorSaved = new CompoundTag();
        conflicting.saveAdditional(processorSaved, null);
        processorSaved = nbtRoundTrip(processorSaved);

        CosmicMiningHubBlockEntity restoredCentral = new CosmicMiningHubBlockEntity(
                TEST_TYPE, CENTRAL_POS, TEST_STATE);
        restoredCentral.loadAdditional(centralSaved, null);
        OreProcessingHubBlockEntity restoredProcessor = newProcessor(FIRST_PROCESSOR_POS);
        restoredProcessor.loadAdditional(processorSaved, null);

        assertEquals(1, restoredCentral.getAE2LegacyTargetConflictCount());
        assertEquals("minecraft:overworld", restoredCentral.getAE2ExportSettings().targetDimension());
        assertEquals("minecraft:iron_ingot,true,100,25",
                restoredCentral.getAE2ExportSettings().encodeRules(
                        OreProcessingExportSettings.Kind.PROCESSED_ITEM));
        assertFalse(restoredProcessor.legacyAE2OutputEnabled());
        assertTrue(restoredProcessor.legacyAE2ExportSettings().hasTarget());
        assertEquals("minecraft:iron_ingot,true,50,10",
                restoredProcessor.legacyAE2ExportSettings().encodeRules(
                        OreProcessingExportSettings.Kind.MINED_ITEM));

        assertTrue(restoredCentral.migrateConnectedLegacyAE2Settings(restoredProcessor));
        assertEquals(1, restoredCentral.getAE2LegacyTargetConflictCount());
        assertTrue(restoredCentral.combineConnectedLegacyAE2Conflict(restoredProcessor));
        assertEquals(0, restoredCentral.getAE2LegacyTargetConflictCount());
        assertFalse(restoredProcessor.legacyAE2ExportSettings().hasTarget());
        assertEquals("minecraft:overworld", restoredCentral.getAE2ExportSettings().targetDimension());
        assertEquals("minecraft:iron_ingot,true,150,35",
                restoredCentral.getAE2ExportSettings().encodeRules(
                        OreProcessingExportSettings.Kind.PROCESSED_ITEM));

        CompoundTag resolvedCentralTag = new CompoundTag();
        restoredCentral.saveAdditional(resolvedCentralTag, null);
        resolvedCentralTag = nbtRoundTrip(resolvedCentralTag);
        CosmicMiningHubBlockEntity resolvedCentral = new CosmicMiningHubBlockEntity(
                TEST_TYPE, CENTRAL_POS, TEST_STATE);
        resolvedCentral.loadAdditional(resolvedCentralTag, null);
        CompoundTag resolvedProcessorTag = new CompoundTag();
        restoredProcessor.saveAdditional(resolvedProcessorTag, null);
        OreProcessingHubBlockEntity resolvedProcessor = newProcessor(FIRST_PROCESSOR_POS);
        resolvedProcessor.loadAdditional(nbtRoundTrip(resolvedProcessorTag), null);
        assertTrue(resolvedCentral.migrateConnectedLegacyAE2Settings(resolvedProcessor));
        assertFalse(resolvedCentral.combineConnectedLegacyAE2Conflict(resolvedProcessor));
        assertEquals("minecraft:iron_ingot,true,150,35",
                resolvedCentral.getAE2ExportSettings().encodeRules(
                        OreProcessingExportSettings.Kind.PROCESSED_ITEM));
        assertEquals(0, resolvedCentral.getAE2LegacyTargetConflictCount());
    }

    @Test
    void publicMigrationRejectsNullAndDisconnectedProcessorsWithoutChangingSettings() {
        CosmicMiningHubBlockEntity central = new CosmicMiningHubBlockEntity(
                TEST_TYPE, CENTRAL_POS, TEST_STATE);
        OreProcessingHubBlockEntity processor = processor(FIRST_PROCESSOR_POS, IRON, "100", "10");
        CompoundTag centralBefore = central.getAE2ExportSettings().save();
        CompoundTag processorBefore = processor.legacyAE2ExportSettings().save();

        assertFalse(central.migrateLegacyAE2Settings(null));
        assertFalse(central.migrateLegacyAE2Settings(processor));
        assertEquals(centralBefore, central.getAE2ExportSettings().save());
        assertEquals(processorBefore, processor.legacyAE2ExportSettings().save());
        assertTrue(processor.legacyAE2OutputEnabled());
        assertEquals(0, central.getAE2LegacyTargetConflictCount());
    }

    private static OreProcessingHubBlockEntity processor(BlockPos position,
                                                          ResourceLocation id,
                                                          String limit,
                                                          String transferred) {
        OreProcessingHubBlockEntity processor = newProcessor(position);
        processor.loadAdditional(processorTag(position, "minecraft:overworld", CENTRAL_POS,
                id, limit, transferred), null);
        return processor;
    }

    private static OreProcessingHubBlockEntity newProcessor(BlockPos position) {
        return new OreProcessingHubBlockEntity(TEST_TYPE, position, TEST_STATE);
    }

    private static CompoundTag processorTag(BlockPos position, String dimension, BlockPos target,
                                             ResourceLocation id, String limit, String transferred) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("ownerUuid", OWNER);
        tag.putBoolean("ae2OutputEnabled", true);
        tag.put("ae2ExportSettings", legacySettings(dimension, target, id, limit, transferred));
        return tag;
    }

    private static Set<Long> asLongSet(long[] values) {
        return Arrays.stream(values).boxed().collect(java.util.stream.Collectors.toSet());
    }

    private static CompoundTag legacySettings(String dimension, BlockPos target,
                                              ResourceLocation id, String limit, String transferred) {
        CompoundTag settings = new CompoundTag();
        settings.putString("targetDimension", dimension);
        settings.putLong("targetPosition", target.asLong());
        ListTag rules = new ListTag();
        CompoundTag rule = new CompoundTag();
        rule.putString("id", id.toString());
        rule.putBoolean("enabled", true);
        rule.putString("limit", limit);
        rule.putString("transferred", transferred);
        rules.add(rule);
        settings.put("rules", rules);
        return settings;
    }

    private static CompoundTag nbtRoundTrip(CompoundTag tag) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            NbtIo.write(tag, new DataOutputStream(bytes));
            return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        } catch (IOException exception) {
            throw new AssertionError("Unable to round-trip migration test NBT", exception);
        }
    }

}
