package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.MiningTargetData;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings.Kind;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetDefinitionRegistry;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetType;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryResource;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.fluids.FluidStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Isolated;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Temporarily installs planetary resource configuration for real mining hub rule collection")
@Timeout(10)
class CosmicMiningHubUnifiedRulesIntegrationTest {
    private static final UUID OWNER = UUID.fromString("31f02484-f0f1-4df7-b955-dac6c7a2172b");
    private static final UUID FOREIGN_OWNER = UUID.fromString("acc36f48-d759-4c02-8268-c65cfb814d65");
    private static final BlockPos HUB_POS = new BlockPos(15, 64, 15);
    private static final ResourceLocation IRON_ORE = ResourceLocation.parse("minecraft:iron_ore");
    private static final ResourceLocation CACHED_ITEM = ResourceLocation.parse("minecraft:apple");
    private static final ResourceLocation PRODUCT = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation WATER = ResourceLocation.parse("minecraft:water");
    private static final ResourceLocation LAVA = ResourceLocation.parse("minecraft:lava");
    private ILoadedConfig originalConfig;
    private Object originalDefinitions;

    @BeforeAll
    static void bootstrapVanillaRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void installMemoryConfiguration() throws ReflectiveOperationException {
        originalConfig = (ILoadedConfig) field(ModConfigSpec.class, "loadedConfig").get(DCPConfig.SPEC);
        originalDefinitions = field(PlanetDefinitionRegistry.class, "definitions").get(null);
        CommentedConfig configuration = CommentedConfig.inMemory();
        DCPConfig.SPEC.correct(configuration);
        configuration.set(List.of("planetaryResources", "oreOverrides"),
                List.of("iron_planet|minecraft:iron_ore|20"));
        configuration.set(List.of("planetaryResources", "fluidOverrides"),
                List.of("iron_planet|minecraft:lava|20"));
        Constructor<?> constructor = Class.forName("net.neoforged.fml.config.LoadedConfig")
                .getDeclaredConstructor(CommentedConfig.class, Path.class,
                        Class.forName("net.neoforged.fml.config.ModConfig"));
        constructor.setAccessible(true);
        DCPConfig.SPEC.acceptConfig((ILoadedConfig) constructor.newInstance(configuration, null, null));
        PlanetaryResource.invalidateRuntimeCaches();
    }

    @AfterEach
    void restoreConfiguration() throws ReflectiveOperationException {
        DCPConfig.SPEC.acceptConfig(originalConfig);
        PlanetaryResource.invalidateRuntimeCaches();
        field(PlanetDefinitionRegistry.class, "definitions").set(null, originalDefinitions);
    }

    @Test
    void allItemsCollectsPlanetPreviewCachedItemsAndOnlyConnectedProcessorProductsThroughReload()
            throws Exception {
        Fixture fixture = new Fixture(PlanetType.IRON_PLANET);
        fixture.hub.getAbsoluteMiningInventory().addItem(new ItemStack(Items.APPLE), BigNumber.valueOf(5));
        OreProcessingHubBlockEntity connected = fixture.processor(HUB_POS.west(), OWNER, Items.IRON_INGOT);
        fixture.processor(HUB_POS.north(), FOREIGN_OWNER, Items.GOLD_INGOT);
        fixture.processor(HUB_POS.west(4), OWNER, Items.DIAMOND);
        OreProcessingHubBlockEntity unloaded = fixture.processor(HUB_POS.east(), OWNER, Items.EMERALD);
        fixture.level.unloadedChunks.add(new ChunkPos(unloaded.getBlockPos()));
        OreProcessingExportSettings settings = fixture.hub.getAE2ExportSettings();
        assertTrue(settings.configure(WATER, Kind.FLUID, false, "9"));
        settings.recordTransferred(WATER, Kind.FLUID, 2);
        ListTag fluidRules = ruleList(settings, "fluidRules");
        PlanetaryResource.ResourcePreview preview = fixture.preview();
        assertTrue(preview.items().contains(IRON_ORE));
        assertFalse(preview.items().contains(CACHED_ITEM));
        assertFalse(preview.items().contains(PRODUCT));
        assertEquals(List.of(connected), fixture.hub.getConnectedProcessingHubs());
        Set<ResourceLocation> expectedMined = new HashSet<>(preview.items());
        expectedMined.add(CACHED_ITEM);
        CompoundTag productInventory = connected.getProductInventory().save();
        int notifications = fixture.level.changedNotifications;

        assertTrue(fixture.hub.configureAllAE2Rules(false, true, "41"));

        assertEquals(notifications + 1, fixture.level.changedNotifications);
        assertRules(settings, Kind.MINED_ITEM, expectedMined, true, "41");
        assertRules(settings, Kind.PROCESSED_ITEM, Set.of(PRODUCT), true, "41");
        assertEquals(fluidRules, ruleList(settings, "fluidRules"));
        assertEquals(productInventory, connected.getProductInventory().save());
        assertFalse(fixture.level.lookups.contains(unloaded.getBlockPos()));
        CosmicMiningHubBlockEntity restored = fixture.reloadHub();
        assertRules(restored.getAE2ExportSettings(), Kind.MINED_ITEM, expectedMined, true, "41");
        assertRules(restored.getAE2ExportSettings(), Kind.PROCESSED_ITEM, Set.of(PRODUCT), true, "41");
        assertEquals(fluidRules, ruleList(restored.getAE2ExportSettings(), "fluidRules"));
        assertAmount(5, restored.getAbsoluteMiningInventory().getItemAmount(CACHED_ITEM));
        assertEquals(List.of(connected), restored.getConnectedProcessingHubs());
        assertTrue(restored.configureAllAE2Rules(false, false, "27"));
        assertRules(restored.getAE2ExportSettings(), Kind.PROCESSED_ITEM, Set.of(PRODUCT), false, "27");
        assertEquals(fluidRules, ruleList(restored.getAE2ExportSettings(), "fluidRules"));
    }

    @Test
    void allFluidsCollectsPreviewAndCachedFluidWithoutChangingEitherItemGroupThroughReload()
            throws Exception {
        Fixture fixture = new Fixture(PlanetType.IRON_PLANET);
        fixture.hub.getAbsoluteMiningInventory().addFluid(new FluidStack(Fluids.WATER, 1),
                BigNumber.valueOf(5_000));
        fixture.hub.getAbsoluteMiningInventory().addItem(new ItemStack(Items.APPLE), BigNumber.valueOf(5));
        fixture.processor(HUB_POS.west(), OWNER, Items.IRON_INGOT);
        OreProcessingExportSettings settings = fixture.hub.getAE2ExportSettings();
        assertTrue(settings.configure(CACHED_ITEM, Kind.MINED_ITEM, false, "5"));
        assertTrue(settings.configure(PRODUCT, Kind.PROCESSED_ITEM, true, "6"));
        settings.recordTransferred(PRODUCT, Kind.PROCESSED_ITEM, 3);
        assertTrue(settings.configure(PlanetaryLightningResource.HIGH_VOLTAGE.id(),
                Kind.MINED_ITEM, false, "8"));
        ListTag minedRules = ruleList(settings, "minedItemRules");
        ListTag processedRules = ruleList(settings, "processedItemRules");
        assertEquals(Set.of(LAVA), Set.copyOf(fixture.preview().fluids()));
        int notifications = fixture.level.changedNotifications;

        assertTrue(fixture.hub.configureAllAE2Rules(true, false, "23"));

        assertEquals(notifications + 1, fixture.level.changedNotifications);
        assertRules(settings, Kind.FLUID, Set.of(LAVA, WATER), false, "23");
        assertEquals(minedRules, ruleList(settings, "minedItemRules"));
        assertEquals(processedRules, ruleList(settings, "processedItemRules"));
        CosmicMiningHubBlockEntity restored = fixture.reloadHub();
        assertRules(restored.getAE2ExportSettings(), Kind.FLUID, Set.of(LAVA, WATER), false, "23");
        assertEquals(minedRules, ruleList(restored.getAE2ExportSettings(), "minedItemRules"));
        assertEquals(processedRules, ruleList(restored.getAE2ExportSettings(), "processedItemRules"));
        assertAmount(5_000, restored.getAbsoluteMiningInventory().getFluidAmount(WATER));
    }

    @Test
    void applyingBothGroupsPreservesSentCountsExplicitCellsAndNetworkAnchorAfterBinaryReload()
            throws Exception {
        Fixture fixture = new Fixture(PlanetType.IRON_PLANET);
        fixture.hub.getAbsoluteMiningInventory().addItem(new ItemStack(Items.APPLE), BigNumber.valueOf(5));
        fixture.processor(HUB_POS.west(), OWNER, Items.IRON_INGOT);
        OreProcessingExportSettings settings = fixture.hub.getAE2ExportSettings();
        assertTrue(settings.setNetworkTarget("minecraft:overworld", 24, 70, -4));
        Map<Kind, ResourceLocation> resources = Map.of(
                Kind.MINED_ITEM, CACHED_ITEM, Kind.PROCESSED_ITEM, PRODUCT, Kind.FLUID, LAVA);
        Map<Kind, Long> sent = Map.of(Kind.MINED_ITEM, 7L, Kind.PROCESSED_ITEM, 11L, Kind.FLUID, 13L);
        Map<Kind, AE2StorageCellTarget> cells = new HashMap<>();
        for (Kind kind : resources.keySet()) {
            ResourceLocation id = resources.get(kind);
            assertTrue(settings.configure(id, kind, true, "100"));
            if (kind == Kind.PROCESSED_ITEM) {
                settings.recordTransferredExact(id, kind, BigNumber.valueOf(sent.get(kind)));
            } else {
                settings.recordTransferred(id, kind, sent.get(kind));
            }
            AE2StorageCellTarget cell = new AE2StorageCellTarget("minecraft:overworld",
                    BlockPos.asLong(24, 70, -4), kind.ordinal(),
                    kind == Kind.FLUID ? "ae2:fluid_storage_cell_1k" : "ae2:item_storage_cell_1k",
                    OWNER.toString());
            cells.put(kind, cell);
            assertTrue(settings.setCellTarget(id, kind, cell));
        }

        assertTrue(fixture.hub.configureAllAE2Rules(false, true, "41"));
        assertTrue(fixture.hub.configureAllAE2Rules(true, true, "41"));

        for (OreProcessingExportSettings actual : List.of(settings, fixture.reloadHub().getAE2ExportSettings())) {
            assertEquals("minecraft:overworld", actual.targetDimension());
            assertEquals(BlockPos.asLong(24, 70, -4), actual.targetPosition());
            for (Kind kind : resources.keySet()) {
                ResourceLocation id = resources.get(kind);
                assertTrue(actual.rules(kind).get(id).enabled());
                assertEquals("41", actual.rules(kind).get(id).limitText());
                assertEquals(41L - sent.get(kind), actual.quote(id, kind, 100));
                assertEquals(cells.get(kind), actual.cellTarget(id, kind));
            }
        }
    }

    @Test
    void invalidLimitsRejectBothOperationsWithoutPartiallyWritingRulesOrSaveNotifications()
            throws Exception {
        Fixture fixture = new Fixture(PlanetType.IRON_PLANET);
        fixture.hub.getAbsoluteMiningInventory().addItem(new ItemStack(Items.APPLE), BigNumber.valueOf(5));
        fixture.hub.getAbsoluteMiningInventory().addFluid(new FluidStack(Fluids.WATER, 1),
                BigNumber.valueOf(5_000));
        OreProcessingHubBlockEntity processor = fixture.processor(HUB_POS.west(), OWNER, Items.IRON_INGOT);
        OreProcessingExportSettings settings = fixture.hub.getAE2ExportSettings();
        assertTrue(settings.configure(CACHED_ITEM, Kind.MINED_ITEM, false, "19"));
        assertTrue(settings.configure(PRODUCT, Kind.PROCESSED_ITEM, true, "29"));
        assertTrue(settings.configure(WATER, Kind.FLUID, true, "39"));
        settings.recordTransferred(PRODUCT, Kind.PROCESSED_ITEM, 3);
        CompoundTag beforeHub = fixture.hub.saveWithoutMetadata(registries());
        CompoundTag beforeProcessor = processor.saveWithoutMetadata(registries());
        int notifications = fixture.level.changedNotifications;

        for (boolean fluid : List.of(false, true)) {
            for (String invalid : Arrays.asList(null, "-1", "1.5", "broken", "1e999999", "9".repeat(257))) {
                assertFalse(fixture.hub.configureAllAE2Rules(fluid, true, invalid));
                assertEquals(beforeHub, fixture.hub.saveWithoutMetadata(registries()));
                assertEquals(beforeProcessor, processor.saveWithoutMetadata(registries()));
                assertEquals(notifications, fixture.level.changedNotifications);
            }
        }
        assertEquals(beforeHub.getCompound("ae2ExportSettings"),
                fixture.reloadHub().getAE2ExportSettings().save());
        assertTrue(fixture.hub.configureAllAE2Rules(false, true, "31"));
        assertTrue(fixture.hub.configureAllAE2Rules(true, true, "31"));
        assertRules(fixture.hub.getAE2ExportSettings(), Kind.PROCESSED_ITEM, Set.of(PRODUCT), true, "31");
        assertRules(fixture.hub.getAE2ExportSettings(), Kind.FLUID, Set.of(LAVA, WATER), true, "31");
    }

    @Test
    void gasGiantPreviewAndIndividuallyBufferedLightningJoinOnlyMinedRulesWithoutConsumingBuffers()
            throws Exception {
        Fixture gas = new Fixture(PlanetType.HOT_JUPITER);
        assertEquals(Set.copyOf(List.of(PlanetaryLightningResource.values())),
                Set.copyOf(gas.preview().lightning()));
        assertTrue(gas.hub.configureAllAE2Rules(false, true, "17"));
        OreProcessingExportSettings gasSettings = gas.reloadHub().getAE2ExportSettings();
        for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
            assertEquals(17, gasSettings.quote(resource.id(), Kind.MINED_ITEM, 30));
            assertFalse(gasSettings.rules(Kind.FLUID).containsKey(resource.id()));
            assertFalse(gasSettings.rules(Kind.PROCESSED_ITEM).containsKey(resource.id()));
            assertAmount(0, gas.hub.getStoredLightning(resource));
        }

        for (PlanetaryLightningResource buffered : PlanetaryLightningResource.values()) {
            Fixture rocky = new Fixture(PlanetType.IRON_PLANET);
            assertTrue(rocky.preview().lightning().isEmpty());
            assertTrue(rocky.hub.configureAllAE2Rules(false, true, "11"));
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                assertFalse(rocky.hub.getAE2ExportSettings().rules(Kind.MINED_ITEM).containsKey(resource.id()));
            }
            rocky.hub.refundLightning(buffered, BigNumber.valueOf(20));
            assertTrue(rocky.hub.configureAllAE2Rules(false, true, "17"));
            assertTrue(rocky.hub.configureAllAE2Rules(true, false, "23"));
            OreProcessingExportSettings restored = rocky.reloadHub().getAE2ExportSettings();
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                assertEquals(resource == buffered, restored.rules(Kind.MINED_ITEM).containsKey(resource.id()));
                assertFalse(restored.rules(Kind.FLUID).containsKey(resource.id()));
                assertFalse(restored.rules(Kind.PROCESSED_ITEM).containsKey(resource.id()));
                assertAmount(resource == buffered ? 20 : 0, rocky.hub.getStoredLightning(resource));
            }
            assertEquals(17, restored.quote(buffered.id(), Kind.MINED_ITEM, 30));
        }
    }

    @Test
    void missingLevelUnavailableTargetAndClientLevelRejectBeforeCollectingOrChangingRules()
            throws Exception {
        for (String unavailable : List.of("level", "target", "client")) {
            Fixture fixture = new Fixture(PlanetType.IRON_PLANET);
            OreProcessingExportSettings settings = fixture.hub.getAE2ExportSettings();
            assertTrue(settings.configure(CACHED_ITEM, Kind.MINED_ITEM, true, "19"));
            settings.recordTransferred(CACHED_ITEM, Kind.MINED_ITEM, 3);
            if (unavailable.equals("level")) {
                fixture.hub.setLevel(null);
            } else if (unavailable.equals("target")) {
                fixture.level.server = null;
            } else {
                field(Level.class, "isClientSide").setBoolean(fixture.level, true);
                assertTrue(fixture.level.isClientSide);
            }
            CompoundTag before = fixture.hub.saveWithoutMetadata(registries());
            int notifications = fixture.level.changedNotifications;
            for (boolean fluid : List.of(false, true)) {
                assertFalse(fixture.hub.configureAllAE2Rules(fluid, false, "41"), unavailable);
                assertEquals(before, fixture.hub.saveWithoutMetadata(registries()), unavailable);
                assertEquals(notifications, fixture.level.changedNotifications, unavailable);
            }
            assertEquals(0, fixture.level.registryLookups, unavailable);
            assertTrue(fixture.level.lookups.isEmpty(), unavailable);
            assertEquals(before.getCompound("ae2ExportSettings"),
                    fixture.reloadHub().getAE2ExportSettings().save(), unavailable);
        }
    }

    private static void assertRules(OreProcessingExportSettings settings, Kind kind,
                                    Set<ResourceLocation> expected, boolean enabled, String limit) {
        assertEquals(expected, settings.rules(kind).keySet());
        for (ResourceLocation id : expected) {
            OreProcessingExportSettings.Rule rule = settings.rules(kind).get(id);
            assertNotNull(rule);
            assertEquals(enabled, rule.enabled(), id.toString());
            assertEquals(limit, rule.limitText(), id.toString());
        }
    }

    private static ListTag ruleList(OreProcessingExportSettings settings, String name) {
        return settings.save().getList(name, Tag.TAG_COMPOUND).copy();
    }

    private static void assertAmount(long expected, BigNumber actual) {
        assertEquals(0, BigNumber.valueOf(expected).compareTo(actual));
    }

    private static CompoundTag roundTrip(CompoundTag saved) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.write(saved, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
    }

    private static final class Fixture {
        private final MemoryLevel level;
        private final MiningTargetData target;
        private CosmicMiningHubBlockEntity hub;

        private Fixture(PlanetType planet) throws ReflectiveOperationException {
            level = allocate(MemoryLevel.class);
            level.entities = new HashMap<>();
            level.unloadedChunks = new HashSet<>();
            level.lookups = new HashSet<>();
            level.storage = new MemoryDataStorage();
            MemoryServer server = allocate(MemoryServer.class);
            server.world = level;
            level.server = server;
            hub = newHub();
            level.place(hub);
            hub.setOwner(OWNER);
            target = new MiningTargetData(planet, 73L, new BigDecimal("1000"), new BigDecimal("999"), false);
            DysonSphereProgressSavedData progress = DysonSphereProgressSavedData.get(level);
            assertNotNull(progress);
            assertSame(target, progress.persistMiningTarget(
                    "minecraft:overworld:" + HUB_POS.asLong() + ":0", target));
        }

        private OreProcessingHubBlockEntity processor(BlockPos position, UUID owner, Item product) {
            OreProcessingHubBlockEntity processor = new OreProcessingHubBlockEntity(
                    BlockEntityType.CHEST, position, Blocks.CHEST.defaultBlockState());
            level.place(processor);
            processor.setOwner(owner);
            processor.getProductInventory().addItem(new ItemStack(product), BigNumber.valueOf(8));
            return processor;
        }

        private PlanetaryResource.ResourcePreview preview() {
            return PlanetaryResource.preview(target.planetTypeId(), level.registryAccess());
        }

        private CosmicMiningHubBlockEntity reloadHub() throws IOException {
            CompoundTag saved = roundTrip(hub.saveWithoutMetadata(registries()));
            hub = newHub();
            hub.loadWithComponents(saved, registries());
            level.place(hub);
            return hub;
        }
    }

    private static CosmicMiningHubBlockEntity newHub() {
        return new CosmicMiningHubBlockEntity(BlockEntityType.CHEST, HUB_POS, Blocks.CHEST.defaultBlockState());
    }

    private static final class MemoryServer extends DedicatedServer {
        private MemoryLevel world;

        private MemoryServer() {
            super(null, null, null, null, null, null, null, null);
            throw new AssertionError("Fixture must not start a server");
        }

        @Override
        public ServerLevel getLevel(ResourceKey<Level> dimension) {
            return Level.OVERWORLD.equals(dimension) ? world : null;
        }
    }

    private static final class MemoryDataStorage extends DimensionDataStorage {
        private final Map<String, SavedData> values = new HashMap<>();

        private MemoryDataStorage() {
            super(null, null, registries());
        }

        @Override
        @SuppressWarnings("unchecked")
        public <Value extends SavedData> Value get(SavedData.Factory<Value> factory, String name) {
            return (Value) values.get(name);
        }

        @Override
        public void set(String name, SavedData value) {
            values.put(name, value);
        }

        @Override
        public void save() {
            throw new AssertionError("Fixture must not save a world");
        }
    }

    private static final class MemoryLevel extends ServerLevel {
        private Map<BlockPos, BlockEntity> entities;
        private Set<ChunkPos> unloadedChunks;
        private Set<BlockPos> lookups;
        private MemoryDataStorage storage;
        private MemoryServer server;
        private int changedNotifications;
        private int registryLookups;

        private MemoryLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("Fixture must not start a world");
        }

        private void place(BlockEntity entity) {
            entities.put(entity.getBlockPos(), entity);
            entity.setLevel(this);
        }

        @Override public MinecraftServer getServer() { return server; }
        @Override public DimensionDataStorage getDataStorage() { return storage; }
        @Override public ResourceKey<Level> dimension() { return Level.OVERWORLD; }
        @Override
        @SuppressWarnings("deprecation")
        public boolean hasChunkAt(BlockPos position) {
            return !unloadedChunks.contains(new ChunkPos(position));
        }

        @Override
        public RegistryAccess registryAccess() {
            registryLookups++;
            return registries();
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos position) {
            assertTrue(hasChunkAt(position), "Must not read an unloaded chunk");
            lookups.add(position.immutable());
            return entities.get(position);
        }

        @Override
        public BlockState getBlockState(BlockPos position) {
            BlockEntity entity = getBlockEntity(position);
            return entity == null ? Blocks.AIR.defaultBlockState() : entity.getBlockState();
        }

        @Override public void blockEntityChanged(BlockPos position) { changedNotifications++; }
        @Override public void updateNeighbourForOutputSignal(BlockPos position, Block block) { }
        @Override public void invalidateCapabilities(BlockPos position) { }
    }

    private static RegistryAccess registries() {
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <Value> Value allocate(Class<Value> type) throws ReflectiveOperationException {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        return type.cast(unsafe.getMethod("allocateInstance", Class.class)
                .invoke(field(unsafe, "theUnsafe").get(null), type));
    }
}
