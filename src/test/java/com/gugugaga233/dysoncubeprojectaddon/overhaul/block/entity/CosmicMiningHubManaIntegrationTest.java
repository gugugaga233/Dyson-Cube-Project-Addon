package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.gugugaga233.dysoncubeprojectaddon.integration.botania.BotaniaManaBridge;
import com.gugugaga233.dysoncubeprojectaddon.integration.botania.ManaOutputBuffer;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.LaserPowerSystem;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.MiningStarTier;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.MiningTargetData;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetDefinition;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetDefinitionRegistry;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryResource;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforgespi.language.IModInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Temporarily installs a mana contract, optional-mod list and mining configuration")
@Timeout(10)
class CosmicMiningHubManaIntegrationTest {
    private static final BlockPos HUB_POS = new BlockPos(0, 64, 0);
    private static final UUID OWNER = UUID.fromString("593ff5b5-b2c2-44a5-9841-a73ed79b51ad");
    private static final UUID OTHER_OWNER = UUID.fromString("1d0e1c3a-5539-4dfa-a1c5-87fd2fc8ae33");
    private ILoadedConfig originalConfig;
    private Object originalModList;
    private Object originalDefinitions;
    private Object[] poolApis;
    private Object[] originalPoolApis;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void installMemoryConfigurationAndPoolContract() throws Exception {
        originalConfig = (ILoadedConfig) field(ModConfigSpec.class, "loadedConfig").get(DCPConfig.SPEC);
        originalModList = field(ModList.class, "INSTANCE").get(null);
        originalDefinitions = field(PlanetDefinitionRegistry.class, "definitions").get(null);
        Class<?> holder = Class.forName(BotaniaManaBridge.class.getName() + "$ApiHolder");
        poolApis = (Object[]) field(holder, "APIS").get(null);
        originalPoolApis = poolApis.clone();
        var resolve = BotaniaManaBridge.class.getDeclaredMethod("resolvePoolApi", Class.class);
        resolve.setAccessible(true);
        poolApis[0] = resolve.invoke(null, PoolContract.class);
        poolApis[1] = null;
        assertNotNull(poolApis[0]);
        setBotaniaLoaded(true);
        CommentedConfig config = CommentedConfig.inMemory();
        DCPConfig.SPEC.correct(config);
        config.set(List.of("botaniaMana", "maxManaOutputPerCycle"), 50);
        config.set(List.of("botaniaMana", "manaPerResourceUnit"), 3);
        config.set(List.of("planetaryResources", "customPlanets"), List.of(
                "custom_mana|Mana test|SPECIAL|symbiotic|500|5000|220|test:textures/mana.png"));
        config.set(List.of("planetaryResources", "fluidOverrides"),
                List.of("symbiotic|minecraft:water|100", "custom_mana|minecraft:water|100"));
        Constructor<?> constructor = Class.forName("net.neoforged.fml.config.LoadedConfig")
                .getDeclaredConstructor(CommentedConfig.class, Path.class,
                        Class.forName("net.neoforged.fml.config.ModConfig"));
        constructor.setAccessible(true);
        DCPConfig.SPEC.acceptConfig((ILoadedConfig) constructor.newInstance(config, null, null));
        PlanetDefinitionRegistry.invalidate();
        PlanetaryResource.invalidateRuntimeCaches();
    }

    @AfterEach
    void restoreRuntime() throws ReflectiveOperationException {
        DCPConfig.SPEC.acceptConfig(originalConfig);
        PlanetaryResource.invalidateRuntimeCaches();
        field(PlanetDefinitionRegistry.class, "definitions").set(null, originalDefinitions);
        if (poolApis != null && originalPoolApis != null) {
            System.arraycopy(originalPoolApis, 0, poolApis, 0, poolApis.length);
        }
        field(ModList.class, "INSTANCE").set(null, originalModList);
    }

    @ParameterizedTest
    @CsvSource({"510,false", "511,false", "512,false", "510,true", "511,true", "512,true"})
    void incompleteOrAmbiguousPortGraphsCannotSpendMana(int portCount, boolean otherHub) throws Exception {
        Fixture fixture = new Fixture();
        for (int index = 1; index <= portCount; index++) fixture.port(HUB_POS.east(index));
        if (otherHub) {
            CosmicMiningHubBlockEntity other = fixture.hub(HUB_POS.east(portCount + 1), OTHER_OWNER);
            assertTrue(other.isActiveHub());
        }
        MemoryPool pool = fixture.pool(HUB_POS.east(2).north(), 100);
        fixture.addMana(100);
        boolean authorized = portCount <= 511 && !otherHub;

        Set<ManaOutputPortBlockEntity> discovered = MiningConnectionResolver.findManaOutputPorts(fixture.hub);

        fixture.tick(5);
        assertAll(
                () -> assertEquals(authorized ? portCount : 0, discovered.size()),
                () -> assertEquals(authorized ? 50 : 0, pool.stored),
                () -> assertAmount(authorized ? 50 : 100, fixture.hub.getStoredMana()));
    }

    @ParameterizedTest
    @CsvSource({
            "false,true,symbiotic,3,true,21",
            "true,true,symbiotic,3,true,21",
            "false,false,symbiotic,3,true,0",
            "false,true,empty,3,true,0",
            "false,true,iron_planet,3,true,0",
            "false,true,symbiotic,0,true,0",
            "false,true,symbiotic,3,false,0",
            "false,true,custom_mana,3,true,21"
    })
    void productionCreditsOnlySuccessfulMassLimitedResources(boolean fluid, boolean enabled, String eligible,
                                                            int rate, boolean loaded, long expectedMana)
            throws Exception {
        DCPConfig.BOTANIA_MANA_ENABLED.set(enabled);
        DCPConfig.BOTANIA_MANA_PLANETS.set(eligible.equals("empty") ? List.of() : List.of(eligible));
        DCPConfig.BOTANIA_MANA_PER_RESOURCE.set(rate);
        setBotaniaLoaded(loaded);
        Fixture fixture = new Fixture();
        String planetId = eligible.equals("custom_mana") ? eligible : "symbiotic";
        PlanetDefinition definition = PlanetDefinitionRegistry.byId(planetId);
        assertEquals(planetId, definition.id());
        long seed = seedForOutput(planetId, fluid);
        PlanetaryResource.Output expected = PlanetaryResource.roll(planetId,
                new Random(seed ^ 20L ^ HUB_POS.asLong()), registries());
        assertEquals(fluid, expected.isFluid());
        CompoundTag targetData = MiningTargetData.create(definition, seed, MiningStarTier.SINGLE_PLANET).save();
        BigNumber remaining = BigNumber.valueOf(expected.massKind().milliKgPerUnit() * 7L);
        targetData.put("initialMassMilliKgBigNumber", remaining.deepCopy().multiplySmallInteger(2L).toTag());
        targetData.put("remainingMassMilliKgBigNumber", remaining.toTag());
        MiningTargetData target = MiningTargetData.load(targetData);
        assertAmount(expected.massKind().milliKgPerUnit() * 7L, target.remainingMass());
        DysonSphereProgressSavedData progress = DysonSphereProgressSavedData.get(fixture.level);
        assertNotNull(progress);
        String targetKey = "minecraft:overworld:" + HUB_POS.asLong() + ":0";
        assertTrue(target.hasMiningStarted());
        assertSame(target, progress.persistMiningTarget(targetKey, target));
        assertSame(target, progress.getMiningTarget(targetKey));
        fixture.hub.setLaserPower("101");
        LaserPowerSystem power = (LaserPowerSystem) field(CosmicMiningHubBlockEntity.class, "laserPower")
                .get(fixture.hub);
        assertAmount(100, CosmicMiningHubBlockEntity.floorBigNumber(power.effectiveOutput()));
        field(CosmicMiningHubBlockEntity.class, "cycle").setLong(fixture.hub, 19L);
        field(CosmicMiningHubBlockEntity.class, "running").setBoolean(fixture.hub, true);
        field(CosmicMiningHubBlockEntity.class, "energy").set(fixture.hub, BigNumber.valueOf(1_000_000));

        fixture.tick(1);

        ResourceLocation outputId = fluid ? BuiltInRegistries.FLUID.getKey(expected.fluid().getFluid())
                : BuiltInRegistries.ITEM.getKey(expected.item().getItem());
        assertAmount(7, fluid ? fixture.hub.getAbsoluteMiningInventory().getFluidAmount(outputId)
                : fixture.hub.getAbsoluteMiningInventory().getItemAmount(outputId));
        assertAmount(expectedMana, fixture.hub.getStoredMana());
        assertTrue(target.depleted());
        assertTrue(target.remainingMass().isZero());
        fixture.reloadHub();
        assertAmount(expectedMana, fixture.hub.getStoredMana());
        assertAmount(7, fluid ? fixture.hub.getAbsoluteMiningInventory().getFluidAmount(outputId)
                : fixture.hub.getAbsoluteMiningInventory().getItemAmount(outputId));
    }

    @Test
    void stoppedHubSharesOneFiveTickBudgetWithPortsAndContinuesAfterHostReload() throws Exception {
        Fixture fixture = new Fixture();
        fixture.port(HUB_POS.east());
        MemoryPool direct = fixture.pool(HUB_POS.north(), 20);
        MemoryPool remote = fixture.pool(HUB_POS.east().north(), 100);
        fixture.addMana(100);
        int notifications = fixture.level.changedNotifications;

        fixture.tick(4);

        assertEquals(0, direct.stored);
        assertEquals(0, remote.stored);
        assertAmount(100, fixture.hub.getStoredMana());
        fixture.tick(1);
        assertEquals(20, direct.stored);
        assertEquals(30, remote.stored);
        assertAmount(50, fixture.hub.getStoredMana());
        assertTrue(fixture.level.changedNotifications >= notifications + 2);
        fixture.reloadHub();
        assertAmount(50, fixture.hub.getStoredMana());
        fixture.tick(4);
        assertEquals(30, remote.stored);
        fixture.tick(1);
        assertEquals(20, direct.stored);
        assertEquals(80, remote.stored);
        assertTrue(fixture.hub.getStoredMana().isZero());
        assertTrue(fixture.hub.getAbsoluteMiningInventory().itemEntries().isEmpty());
        assertTrue(fixture.hub.getAbsoluteMiningInventory().fluidEntries().isEmpty());
    }

    @Test
    void fullDisconnectedAndUnloadedPoolsLeaveTheHostBufferIntact() throws Exception {
        Fixture fixture = new Fixture();
        fixture.port(HUB_POS.east());
        MemoryPool full = fixture.pool(HUB_POS.north(), 20);
        full.stored = 20;
        MemoryPool unloaded = fixture.pool(HUB_POS.east().north(), 100);
        fixture.level.unloaded.add(unloaded.getBlockPos());
        fixture.addMana(100);

        fixture.tick(5);

        assertAmount(100, fixture.hub.getStoredMana());
        assertEquals(20, full.stored);
        assertEquals(0, unloaded.stored);
        assertFalse(fixture.level.lookups.contains(unloaded.getBlockPos()));
        fixture.level.entities.remove(full.getBlockPos());
        fixture.tick(5);
        assertAmount(100, fixture.hub.getStoredMana());
        fixture.level.unloaded.clear();
        fixture.tick(5);
        assertEquals(50, unloaded.stored);
        assertAmount(50, fixture.hub.getStoredMana());
    }

    private static long seedForOutput(String planetId, boolean fluid) {
        for (long seed = 1; seed <= 10_000; seed++) {
            if (PlanetaryResource.roll(planetId, new Random(seed ^ 20L ^ HUB_POS.asLong()), registries())
                    .isFluid() == fluid) return seed;
        }
        throw new AssertionError("No deterministic source for the requested mining output kind");
    }

    private static void setBotaniaLoaded(boolean loaded) throws ReflectiveOperationException {
        ModList mods = ModList.of(List.of(), List.of());
        var setLoaded = ModList.class.getDeclaredMethod("setLoadedMods", List.class);
        setLoaded.setAccessible(true);
        setLoaded.invoke(mods, loaded ? List.of(new ManaContainer()) : List.of());
        assertEquals(loaded, BotaniaManaBridge.available());
    }

    private static final class ManaContainer extends ModContainer {
        private final IEventBus eventBus = BusBuilder.builder().build();

        private ManaContainer() {
            super((IModInfo) Proxy.newProxyInstance(IModInfo.class.getClassLoader(),
                    new Class<?>[]{IModInfo.class}, (proxy, method, arguments) -> switch (method.getName()) {
                        case "getModId" -> "botania";
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == arguments[0];
                        case "toString" -> "ManaContractFixture";
                        default -> throw new UnsupportedOperationException(method.getName());
                    }));
        }

        @Override public IEventBus getEventBus() { return eventBus; }
    }

    private static final class Fixture {
        private final MemoryLevel level;
        private CosmicMiningHubBlockEntity hub;

        private Fixture() throws ReflectiveOperationException {
            level = allocate(MemoryLevel.class);
            level.entities = new HashMap<>();
            level.unloaded = new HashSet<>();
            level.lookups = new HashSet<>();
            level.storage = new MemoryDataStorage();
            level.server = allocate(MemoryServer.class);
            level.server.world = level;
            hub = hub(HUB_POS, OWNER);
            field(CosmicMiningHubBlockEntity.class, "running").setBoolean(hub, false);
        }

        private CosmicMiningHubBlockEntity hub(BlockPos position, UUID owner) {
            CosmicMiningHubBlockEntity created = new CosmicMiningHubBlockEntity(
                    BlockEntityType.CHEST, position, Blocks.CHEST.defaultBlockState());
            level.place(created);
            created.setOwner(owner);
            assertTrue(created.isActiveHub());
            return created;
        }

        private void port(BlockPos position) throws ReflectiveOperationException {
            ManaOutputPortBlockEntity port = allocate(ManaOutputPortBlockEntity.class);
            field(BlockEntity.class, "worldPosition").set(port, position);
            field(BlockEntity.class, "blockState").set(port, Blocks.IRON_BLOCK.defaultBlockState());
            field(ManaOutputPortBlockEntity.class, "hubCache").set(port, new MiningHubLookupCache<>());
            level.place(port);
        }

        private MemoryPool pool(BlockPos position, int capacity) {
            MemoryPool pool = new MemoryPool(position, capacity);
            level.place(pool);
            return pool;
        }

        private void addMana(long amount) throws ReflectiveOperationException {
            ((ManaOutputBuffer) field(CosmicMiningHubBlockEntity.class, "manaOutputBuffer").get(hub))
                    .add(BigNumber.valueOf(amount));
        }

        private void tick(int count) {
            for (int tick = 0; tick < count; tick++) {
                level.gameTime++;
                hub.tick();
            }
        }

        private void reloadHub() throws Exception {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            NbtIo.write(hub.saveWithoutMetadata(registries()), new DataOutputStream(bytes));
            CompoundTag saved = NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
            assertNotNull(saved);
            hub = new CosmicMiningHubBlockEntity(BlockEntityType.CHEST, HUB_POS, Blocks.CHEST.defaultBlockState());
            hub.loadWithComponents(saved, registries());
            level.place(hub);
            assertTrue(hub.isActiveHub());
        }
    }

    public interface PoolContract {
        int getCurrentMana();
        int getMaxMana();
        void receiveMana(int amount);
    }

    public static final class MemoryPool extends BlockEntity implements PoolContract {
        private final int capacity;
        private int stored;

        private MemoryPool(BlockPos position, int capacity) {
            super(BlockEntityType.CHEST, position, Blocks.CHEST.defaultBlockState());
            this.capacity = capacity;
        }

        @Override public int getCurrentMana() { return stored; }
        @Override public int getMaxMana() { return capacity; }
        @Override public void receiveMana(int amount) { stored += Math.min(amount, capacity - stored); }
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

        private MemoryDataStorage() { super(null, null, registries()); }

        @Override
        @SuppressWarnings("unchecked")
        public <Value extends SavedData> Value get(SavedData.Factory<Value> factory, String name) {
            return (Value) values.get(name);
        }

        @Override public void set(String name, SavedData value) { values.put(name, value); }
        @Override public void save() { throw new AssertionError("Fixture must not save a world"); }
    }

    private static final class MemoryLevel extends ServerLevel {
        private Map<BlockPos, BlockEntity> entities;
        private Set<BlockPos> unloaded;
        private Set<BlockPos> lookups;
        private MemoryServer server;
        private MemoryDataStorage storage;
        private int changedNotifications;
        private long gameTime;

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
        @Override public RegistryAccess registryAccess() { return registries(); }
        @Override public long getGameTime() { return gameTime; }
        @Override public long getSeed() { return 73L; }
        @Override
        @SuppressWarnings("deprecation")
        public boolean hasChunkAt(BlockPos position) { return !unloaded.contains(position); }

        @Override
        public BlockEntity getBlockEntity(BlockPos position) {
            assertTrue(hasChunkAt(position), "Must not query unloaded positions");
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

    private static void assertAmount(long expected, BigNumber actual) {
        assertEquals(0, BigNumber.valueOf(expected).compareTo(actual),
                () -> "Expected " + expected + ", actual " + actual.toScientificString());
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
