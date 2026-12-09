package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Blocked;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Kind;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Phase;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Source;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyTransactions;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Action;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import com.gugugaga233.dysoncubeprojectaddon.world.HubOwnershipSavedData;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sonar.fluxnetworks.api.energy.BigNumber;

class OreProcessingHubEnergySourcesTest {
    private static final UUID OWNER = UUID.fromString("22e36c55-c06a-4232-a8da-fc414598a49c");
    private static final BlockPos HUB = new BlockPos(0, 64, 0);
    private static final BlockPos PORT = HUB.north();

    @Test
    void usesSphereThenLocalThenAdjacentPortAndPreparationDoesNotCharge() throws Exception {
        var fixture = new Fixture(3, 4, 5);
        CompoundTag beforeData = fixture.data.save(new CompoundTag(), null);
        UUID id = fixture.hub.prepareOreProcessingEnergy(BigNumber.valueOf(10));
        assertNotNull(id);
        assertEquals(beforeData, fixture.data.save(new CompoundTag(), null));
        assertAmount(4, fixture.hub.getLocalUpgradeEnergy());
        assertAmount(5, fixture.port.getStoredEnergy());
        assertEquals(List.of(Kind.SPHERE, Kind.HUB, Kind.PORT), fixture.hub.processingEnergyReservation(id)
                .allocations().stream().map(allocation -> allocation.source().kind()).toList());
        assertTrue(fixture.hub.applyOreProcessingEnergyReservation(id, Action.DEBIT).reserved());
        assertTrue(fixture.hub.applyOreProcessingEnergyReservation(id, Action.DEBIT).reserved());
        assertAmount(0, fixture.data.getStoredEnergy("first"));
        assertAmount(0, fixture.hub.getLocalUpgradeEnergy());
        assertAmount(2, fixture.port.getStoredEnergy());
        assertEquals(Phase.COMPLETED, fixture.hub.applyOreProcessingEnergyReservation(id, Action.COMPLETE).phase());
        assertEquals(Blocked.INVALID_TRANSITION, fixture.hub.applyOreProcessingEnergyReservation(id, Action.REFUND).blocked());
    }

    @Test
    void refundsToTheCapturedSphereEvenAfterTheSelectedSphereChangesAndAllSourcesReload() throws Exception {
        var fixture = new Fixture(3, 4, 5);
        fixture.data.getSpheres().put("second", sphere(BigNumber.valueOf(50)));
        UUID id = fixture.hub.prepareOreProcessingEnergy(BigNumber.valueOf(10));
        assertTrue(fixture.hub.applyOreProcessingEnergyReservation(id, Action.DEBIT).reserved());
        fixture.hub.setEnergySource("second");
        fixture.hub.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(20), false);
        fixture.port.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(30), false);
        fixture.reload();
        assertEquals(Phase.REFUNDED, fixture.hub.applyOreProcessingEnergyReservation(id, Action.REFUND).phase());
        assertAmount(3, fixture.data.getStoredEnergy("first"));
        assertAmount(50, fixture.data.getStoredEnergy("second"));
        assertAmount(24, fixture.hub.getLocalUpgradeEnergy());
        assertAmount(35, fixture.port.getStoredEnergy());
    }

    @ParameterizedTest
    @ValueSource(strings = {"sphere", "port"})
    void replacingASourceAtItsOldLocatorCannotReceiveARefund(String kind) throws Exception {
        var fixture = new Fixture(3, 4, 5);
        UUID id = fixture.hub.prepareOreProcessingEnergy(BigNumber.valueOf(10));
        assertTrue(fixture.hub.applyOreProcessingEnergyReservation(id, Action.DEBIT).reserved());
        DysonSphereStructure originalSphere = fixture.data.getSpheres().get("first");
        TestPort originalPort = fixture.port;
        if (kind.equals("sphere")) {
            fixture.data.getSpheres().put("first", sphere(BigNumber.valueOf(99)));
        } else {
            fixture.port = new TestPort();
            fixture.level.place(fixture.port);
            fixture.port.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(99), false);
        }
        assertEquals(Blocked.SOURCE_UNAVAILABLE, fixture.hub.applyOreProcessingEnergyReservation(id, Action.REFUND).blocked());
        if (kind.equals("sphere")) {
            assertAmount(99, fixture.data.getStoredEnergy("first"));
            fixture.data.getSpheres().put("first", originalSphere);
        } else {
            assertAmount(99, fixture.port.getStoredEnergy());
            fixture.port = originalPort;
            fixture.level.place(originalPort);
        }
        assertEquals(Phase.REFUNDED, fixture.hub.applyOreProcessingEnergyReservation(id, Action.REFUND).phase());
        assertAmount(3, fixture.data.getStoredEnergy("first"));
        assertAmount(4, fixture.hub.getLocalUpgradeEnergy());
        assertAmount(5, fixture.port.getStoredEnergy());
    }

    @Test
    void aPortSaveNotificationFailureCanResumeAfterReloadWithoutDoubleCharging() throws Exception {
        var fixture = new Fixture(3, 4, 5);
        UUID id = fixture.hub.prepareOreProcessingEnergy(BigNumber.valueOf(10));
        fixture.port.fail = true;
        assertThrows(IllegalStateException.class, () -> fixture.hub.applyOreProcessingEnergyReservation(id, Action.DEBIT));
        assertAmount(2, fixture.port.getStoredEnergy());
        fixture.reload();
        assertTrue(fixture.hub.applyOreProcessingEnergyReservation(id, Action.DEBIT).reserved());
        assertAmount(0, fixture.data.getStoredEnergy("first"));
        assertAmount(0, fixture.hub.getLocalUpgradeEnergy());
        assertAmount(2, fixture.port.getStoredEnergy());
    }

    @Test
    void sourceDrainBetweenPrepareAndApplyRefundsAlreadyPaidSources() throws Exception {
        var fixture = new Fixture(3, 4, 5);
        UUID id = fixture.hub.prepareOreProcessingEnergy(BigNumber.valueOf(10));
        assertAmount(5, fixture.port.extractForHub(BigNumber.valueOf(5), false));
        assertEquals(Phase.REFUNDED, fixture.hub.applyOreProcessingEnergyReservation(id, Action.DEBIT).phase());
        assertAmount(3, fixture.data.getStoredEnergy("first"));
        assertAmount(4, fixture.hub.getLocalUpgradeEnergy());
        assertAmount(0, fixture.port.getStoredEnergy());
    }

    @Test
    void missingSphereDataIsNotCreatedAndUnloadedPortsAreNeverReadOrCounted() throws Exception {
        var fixture = new Fixture(3, 4, 5);
        fixture.level.storage.values.remove("dyson_sphere_progress_addon");
        assertNull(DysonSphereProgressSavedData.getExisting(fixture.level));
        fixture.level.unloaded.add(PORT);
        int storedBefore = fixture.level.storage.values.size();
        assertNull(fixture.hub.prepareOreProcessingEnergy(BigNumber.valueOf(5)));
        assertNotNull(fixture.hub.prepareOreProcessingEnergy(BigNumber.valueOf(4)));
        assertEquals(storedBefore, fixture.level.storage.values.size());
        assertNull(DysonSphereProgressSavedData.getExisting(fixture.level));
        assertAmount(4, fixture.hub.getLocalUpgradeEnergy());
        assertAmount(5, fixture.port.getStoredEnergy());
    }

    @Test
    void anInactiveHubCannotClaimItselfThroughTheNewPrepareEntry() throws Exception {
        var fixture = new Fixture(3, 4, 5);
        HubOwnershipSavedData ownership = HubOwnershipSavedData.getExisting(fixture.level);
        ownership.release("cosmic_mining_hub", OWNER, Level.OVERWORLD, HUB);
        CompoundTag before = ownership.save(new CompoundTag(), null);
        assertNull(fixture.hub.prepareOreProcessingEnergy(BigNumber.valueOf(1)));
        assertEquals(before, ownership.save(new CompoundTag(), null));
        assertFalse(ownership.isActive("cosmic_mining_hub", OWNER, Level.OVERWORLD, HUB));
    }

    @Test
    void malformedOwnerReservationsArePreservedAndDoNotBreakOrdinaryEnergyStorage() throws Exception {
        var fixture = new Fixture(3, 4, 5);
        CompoundTag saved = fixture.hub.saveWithoutMetadata(registries());
        saved.put(OreProcessingEnergyReservations.NBT_KEY, StringTag.valueOf("unreadable reservations"));
        fixture.hub.loadAdditional(saved, registries());
        assertNull(fixture.hub.prepareOreProcessingEnergy(BigNumber.valueOf(1)));
        assertEquals(Blocked.UNREADABLE, fixture.hub.applyOreProcessingEnergyReservation(UUID.randomUUID(), Action.DEBIT).blocked());
        fixture.hub.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(20), false);
        assertAmount(24, fixture.hub.getLocalUpgradeEnergy());
        assertEquals(saved.get(OreProcessingEnergyReservations.NBT_KEY), fixture.hub.saveWithoutMetadata(registries())
                .get(OreProcessingEnergyReservations.NBT_KEY));
    }

    @Test
    void theSourceResolverRejectsWrongDimensionNonAdjacentPortAndCorruptSourceIdentity() throws Exception {
        var fixture = new Fixture(3, 4, 5);
        UUID portAccount = fixture.port.processingEnergyAccountId();
        assertNull(OreProcessingHubEnergySources.resolve(fixture.hub, new Source(Kind.PORT,
                Level.NETHER.location(), PORT.asLong(), "", portAccount)));
        assertNull(OreProcessingHubEnergySources.resolve(fixture.hub, new Source(Kind.PORT,
                Level.OVERWORLD.location(), HUB.north(2).asLong(), "", portAccount)));
        CompoundTag corrupt = fixture.port.saveWithoutMetadata(registries());
        corrupt.put(OreProcessingEnergyTransactions.NBT_KEY, new CompoundTag());
        fixture.port.loadAdditional(corrupt, registries());
        assertNull(OreProcessingHubEnergySources.resolve(fixture.hub, new Source(Kind.PORT,
                Level.OVERWORLD.location(), PORT.asLong(), "", portAccount)));
    }

    @Test
    void fractionalSphereAndLocalBuffersPayAWholeFeeTogether() throws Exception {
        var fixture = new Fixture(0, 0, 0);
        fixture.data.getSpheres().put("first", sphere(new BigNumber(0.5)));
        fixture.hub.getBigEnergyStorage().receiveEnergy(new BigNumber(0.5), false);
        UUID id = fixture.hub.prepareOreProcessingEnergy(BigNumber.valueOf(1));
        assertNotNull(id);
        assertTrue(fixture.hub.applyOreProcessingEnergyReservation(id, Action.DEBIT).reserved());
        assertAmount(0, fixture.data.getStoredEnergy("first"));
        assertAmount(0, fixture.hub.getLocalUpgradeEnergy());
        assertEquals(Phase.REFUNDED, fixture.hub.applyOreProcessingEnergyReservation(id, Action.REFUND).phase());
        assertEquals(0, new BigNumber(0.5).compareTo(fixture.data.getStoredEnergy("first")));
        assertEquals(0, new BigNumber(0.5).compareTo(fixture.hub.getLocalUpgradeEnergy()));
    }

    @Test
    void allSixLoadedDirectionsAreBoundedAndIncludedExactlyOnce() throws Exception {
        var fixture = new Fixture(0, 0, 0);
        for (Direction direction : Direction.values()) {
            var port = new LaserEnergyInputPortBlockEntity(BlockEntityType.FURNACE,
                    HUB.relative(direction), Blocks.FURNACE.defaultBlockState());
            fixture.level.place(port);
            port.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(1), false);
        }
        assertEquals(8, OreProcessingHubEnergySources.capture(fixture.hub).size());
        UUID id = fixture.hub.prepareOreProcessingEnergy(BigNumber.valueOf(6));
        assertNotNull(id);
        assertEquals(6, fixture.hub.processingEnergyReservation(id).allocations().size());
        assertTrue(fixture.hub.applyOreProcessingEnergyReservation(id, Action.DEBIT).reserved());
        for (Direction direction : Direction.values()) {
            assertAmount(0, ((LaserEnergyInputPortBlockEntity) fixture.level.getBlockEntity(HUB.relative(direction))).getStoredEnergy());
        }
    }

    @Test
    void callerOwnedEnergyRequestsKeepTheirSourceAllocationAcrossHubReloadAndRetries() throws Exception {
        var fixture = new Fixture(4, 3, 5);
        UUID request = UUID.randomUUID();
        assertTrue(fixture.hub.prepareOreProcessingEnergy(request, BigNumber.valueOf(10)));
        var original = fixture.hub.processingEnergyReservation(request);
        assertNotNull(original);
        fixture.reload();
        assertTrue(fixture.hub.prepareOreProcessingEnergy(request, BigNumber.valueOf(10)));
        assertEquals(original, fixture.hub.processingEnergyReservation(request));
        assertFalse(fixture.hub.prepareOreProcessingEnergy(request, BigNumber.valueOf(9)));
        assertTrue(fixture.hub.applyOreProcessingEnergyReservation(request, Action.DEBIT).reserved());
        assertTrue(fixture.hub.prepareOreProcessingEnergy(request, BigNumber.valueOf(10)));
        assertAmount(0, fixture.data.getStoredEnergy("first"));
        assertAmount(0, fixture.hub.getLocalUpgradeEnergy());
        assertAmount(2, fixture.port.getStoredEnergy());
        assertEquals(Phase.COMPLETED, fixture.hub.applyOreProcessingEnergyReservation(request, Action.COMPLETE).phase());
        assertFalse(fixture.hub.prepareOreProcessingEnergy(request, BigNumber.valueOf(10)));
    }

    private static final class Fixture {
        private final MemoryLevel level;
        private CosmicMiningHubBlockEntity hub;
        private TestPort port;
        private DysonSphereProgressSavedData data;

        private Fixture(long sphereEnergy, long localEnergy, long portEnergy) throws ReflectiveOperationException {
            level = allocate(MemoryLevel.class);
            level.entities = new HashMap<>();
            level.unloaded = new HashSet<>();
            level.storage = new MemoryDataStorage();
            level.server = allocate(MemoryServer.class);
            level.server.world = level;
            hub = new CosmicMiningHubBlockEntity(BlockEntityType.FURNACE, HUB, Blocks.FURNACE.defaultBlockState());
            port = new TestPort();
            level.place(hub);
            level.place(port);
            hub.setOwner(OWNER);
            assertTrue(hub.isActiveHub());
            data = DysonSphereProgressSavedData.get(level);
            data.getSpheres().put("first", sphere(BigNumber.valueOf(sphereEnergy)));
            hub.setEnergySource("first");
            hub.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(localEnergy), false);
            port.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(portEnergy), false);
        }
        private void reload() {
            CompoundTag hubTag = hub.saveWithoutMetadata(registries());
            CompoundTag portTag = port.saveWithoutMetadata(registries());
            data = DysonSphereProgressSavedData.load(null, data.save(new CompoundTag(), null));
            level.storage.set("dyson_sphere_progress_addon", data);
            hub = new CosmicMiningHubBlockEntity(BlockEntityType.FURNACE, HUB, Blocks.FURNACE.defaultBlockState());
            port = new TestPort();
            hub.loadAdditional(hubTag, registries());
            port.loadAdditional(portTag, registries());
            level.place(hub);
            level.place(port);
        }
    }

    private static final class TestPort extends LaserEnergyInputPortBlockEntity {
        private boolean fail;
        private TestPort() { super(BlockEntityType.FURNACE, PORT, Blocks.FURNACE.defaultBlockState()); }
        @Override public void setChanged() {
            if (fail) throw new IllegalStateException("injected port save notification");
            super.setChanged();
        }
    }

    private static final class MemoryServer extends DedicatedServer {
        private MemoryLevel world;
        private MemoryServer() {
            super(null, null, null, null, null, null, null, null);
            throw new AssertionError("must not start a server");
        }
        @Override public ServerLevel getLevel(ResourceKey<Level> dimension) {
            return Level.OVERWORLD.equals(dimension) ? world : null;
        }
    }

    private static final class MemoryDataStorage extends DimensionDataStorage {
        private final Map<String, SavedData> values = new HashMap<>();
        private MemoryDataStorage() { super(null, null, registries()); }
        @Override @SuppressWarnings("unchecked")
        public <Value extends SavedData> Value get(SavedData.Factory<Value> factory, String name) { return (Value) values.get(name); }
        @Override public void set(String name, SavedData value) { values.put(name, value); }
        @Override public void save() { throw new AssertionError("must not save a world"); }
    }

    private static final class MemoryLevel extends ServerLevel {
        private Map<BlockPos, BlockEntity> entities;
        private Set<BlockPos> unloaded;
        private MemoryDataStorage storage;
        private MemoryServer server;
        private MemoryLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("must not start a world");
        }
        private void place(BlockEntity entity) { entities.put(entity.getBlockPos(), entity); entity.setLevel(this); }
        @Override public MinecraftServer getServer() { return server; }
        @Override public DimensionDataStorage getDataStorage() { return storage; }
        @Override public RegistryAccess registryAccess() { return registries(); }
        @Override public ResourceKey<Level> dimension() { return Level.OVERWORLD; }
        @Override public boolean hasChunkAt(BlockPos position) { return !unloaded.contains(position); }
        @Override public BlockEntity getBlockEntity(BlockPos position) {
            assertTrue(hasChunkAt(position), "must not load chunks to resolve a fee source");
            return entities.get(position);
        }
        @Override public BlockState getBlockState(BlockPos position) {
            BlockEntity entity = getBlockEntity(position);
            return entity == null ? Blocks.AIR.defaultBlockState() : entity.getBlockState();
        }
        @Override public void updateNeighbourForOutputSignal(BlockPos position, Block block) { }
        @Override public void blockEntityChanged(BlockPos position) { }
        @Override public void invalidateCapabilities(BlockPos position) { }
        @Override public void updateNeighborsAt(BlockPos position, Block block) { }
    }

    private static DysonSphereStructure sphere(BigNumber energy) {
        var sphere = new DysonSphereStructure();
        CompoundTag tag = sphere.serializeNBT(null);
        tag.put("storedEnergy", energy.toTag());
        sphere.deserializeNBT(null, tag);
        return sphere;
    }

    private static RegistryAccess registries() { return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY); }
    private static void assertAmount(long expected, BigNumber actual) { assertEquals(0, BigNumber.valueOf(expected).compareTo(actual)); }
    private static <Value> Value allocate(Class<Value> type) throws ReflectiveOperationException {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field singleton = unsafe.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), type));
    }
}
