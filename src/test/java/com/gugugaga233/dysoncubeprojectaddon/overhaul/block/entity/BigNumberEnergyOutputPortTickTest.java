package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.bridge.OriginalRayReceiverBridge;
import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyBuffer;
import com.gugugaga233.dysoncubeprojectaddon.util.RayReceiverEnergySource;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.IBlockCapabilityProvider;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import sonar.fluxnetworks.api.FluxCapabilities;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

class BigNumberEnergyOutputPortTickTest {
    @Test
    void everyAdjacentReceiverGetsOneBoundedTransferOnEveryTick() throws Exception {
        try (PortFixture fixture = new PortFixture()) {
            fixture.port.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(10_000), false);
            List<Receiver> receivers = new ArrayList<>();
            EnergyKind[] kinds = EnergyKind.values();
            for (Direction direction : Direction.values()) {
                receivers.add(fixture.receiver(direction, kinds[direction.ordinal() % kinds.length],
                        BigNumber.valueOf(direction.ordinal() + 1)));
            }

            for (int tick = 0; tick < 20; tick++) {
                fixture.level.tick = tick;
                fixture.port.tick();

                for (Receiver receiver : receivers) assertAmount(receiver.limit, receiver.drain());
            }

            for (Receiver receiver : receivers) {
                assertEquals(20, receiver.simulations);
                assertEquals(20, receiver.commits);
                for (EnergyKind kind : EnergyKind.values()) {
                    assertEquals(20, receiver.queries.get(kind));
                }
            }
            assertAmount(9_580, fixture.port.getBigEnergyStorage().getEnergyStored());
            assertTrue(fixture.port.getEnergySourceDiagnostics().getString().contains("passiveExtract=0 FE@never"));
        }
    }

    @Test
    void finiteFacesKeepTheirOwnLongAndIntBudgetsWithoutRepeatedTransfers() throws Exception {
        try (PortFixture fixture = new PortFixture()) {
            BigNumber huge = BigNumber.scientific("7", "10000");
            fixture.port.getBigEnergyStorage().receiveEnergy(huge, false);
            Receiver flux = fixture.receiver(Direction.DOWN, EnergyKind.FLUX, null);
            Receiver forge = fixture.receiver(Direction.UP, EnergyKind.FORGE, null);

            for (int tick = 0; tick < 20; tick++) {
                fixture.level.tick = tick;
                fixture.port.tick();

                assertAmount(BigNumber.valueOf(Long.MAX_VALUE), flux.lastOffer);
                assertAmount(BigNumber.valueOf(Long.MAX_VALUE), flux.drain());
                assertAmount(BigNumber.valueOf(Integer.MAX_VALUE), forge.lastOffer);
                assertAmount(BigNumber.valueOf(Integer.MAX_VALUE), forge.drain());
                assertAmount(huge, fixture.port.getBigEnergyStorage().getEnergyStored());
            }
            assertEquals(20, flux.commits);
            assertEquals(20, forge.commits);
        }
    }

    @Test
    void emptyLocalBufferDrawsFromTheActualAdjacentHubForEveryReceiver() throws Exception {
        try (PortFixture fixture = new PortFixture()) {
            TestHub hub = fixture.hub(BigNumber.valueOf(1_000));
            Receiver first = fixture.receiver(Direction.DOWN, EnergyKind.FORGE, BigNumber.valueOf(7));
            Receiver second = fixture.receiver(Direction.UP, EnergyKind.FORGE, BigNumber.valueOf(9));

            for (int tick = 0; tick < 20; tick++) {
                fixture.level.tick = tick;
                assertTrue(fixture.localBuffer().isZero());
                fixture.port.tick();

                assertAmount(7, first.drain());
                assertAmount(9, second.drain());
                assertTrue(fixture.localBuffer().isZero());
                assertAmount(1_000 - 16L * (tick + 1), hub.sphere.getStoredEnergy());
            }
        }
    }

    @Test
    void wholeBigNumberOutputTracksFiveTickGenerationWithoutInventingContinuousEnergy() throws Exception {
        try (PortFixture fixture = new PortFixture()) {
            TestHub hub = fixture.hub(BigNumber.valueOf(0));
            BigNumber generated = hub.generationBatch();
            Receiver receiver = fixture.receiver(Direction.DOWN, EnergyKind.BIG, null);
            int generationTicks = 0;

            for (int tick = 0; tick < 20; tick++) {
                fixture.level.tick = tick;
                boolean generationTick = tick % 5 == 0;
                if (generationTick) {
                    hub.sphere.generatePower(5L);
                    generationTicks++;
                }
                assertAmount(generationTick ? generated : BigNumber.valueOf(0),
                        fixture.port.getBigEnergyStorage().getEnergyStored());
                fixture.port.tick();

                assertAmount(generationTick ? generated : BigNumber.valueOf(0), receiver.drain());
                assertTrue(hub.sphere.getStoredEnergy().isZero());
                assertTrue(fixture.localBuffer().isZero());
            }
            assertEquals(4, generationTicks);
            assertEquals(4, receiver.commits);
        }
    }

    @Test
    void depletedFiveTickBatchesRotateBetweenWholeBigNumberReceivers() throws Exception {
        try (PortFixture fixture = new PortFixture()) {
            TestHub hub = fixture.hub(BigNumber.valueOf(0));
            BigNumber generated = hub.generationBatch();
            Receiver first = fixture.receiver(Direction.DOWN, EnergyKind.BIG, null);
            Receiver second = fixture.receiver(Direction.UP, EnergyKind.BIG, null);

            for (int tick = 0; tick < 20; tick++) {
                fixture.level.tick = tick;
                boolean generationTick = tick % 5 == 0;
                if (generationTick) hub.sphere.generatePower(5L);
                fixture.port.tick();

                boolean firstTurn = generationTick && (tick / 5) % 2 == 0;
                boolean secondTurn = generationTick && !firstTurn;
                assertAmount(firstTurn ? generated : BigNumber.valueOf(0), first.drain());
                assertAmount(secondTurn ? generated : BigNumber.valueOf(0), second.drain());
                assertTrue(hub.sphere.getStoredEnergy().isZero());
            }
            assertEquals(2, first.commits);
            assertEquals(2, second.commits);
        }
    }

    @Test
    void remoteRayStyleDrainBeforePortTickCanTakeEverySharedGenerationBatch() throws Exception {
        assertRemoteRayOrdering(true);
    }

    @Test
    void remoteRayStyleDrainAfterPortTickLeavesOnlyTheGenerationTickDelivery() throws Exception {
        assertRemoteRayOrdering(false);
    }

    @ParameterizedTest
    @CsvSource({"true,false", "false,false", "true,true", "false,true"})
    void demandDrivenRemoteRayCannotStarveThePortWhenItsTargetIsAbsentOrRejecting(
            boolean rayFirst, boolean rejectingTarget) throws Exception {
        try (PortFixture fixture = new PortFixture()) {
            TestHub hub = fixture.hub(BigNumber.valueOf(1_000));
            Receiver target = fixture.receiver(Direction.DOWN, EnergyKind.FORGE, BigNumber.valueOf(7));
            DemandRayReceiver ray = new DemandRayReceiver(new BlockPos(32, 64, 32), hub.sphere, 0);
            fixture.level.place(ray);
            Receiver rejecting = null;
            if (rejectingTarget) {
                rejecting = new Receiver(ray.getBlockPos().below(), Direction.UP, EnergyKind.BIG,
                        BigNumber.valueOf(0));
                fixture.level.place(rejecting);
            }

            for (int tick = 0; tick < 20; tick++) {
                fixture.level.tick = tick;
                if (rayFirst) ray.source.tick(fixture.level, ray.getBlockPos(), 50);
                fixture.port.tick();
                if (!rayFirst) ray.source.tick(fixture.level, ray.getBlockPos(), 50);

                assertAmount(7, target.drain());
                assertAmount(1_000 - (tick + 1) * 7L, hub.sphere.getStoredEnergy());
                assertTrue(ray.buffer.getEnergyStored().isZero());
                assertTrue(fixture.localBuffer().isZero());
            }
            assertEquals(20, target.commits);
            assertAmount(140, hub.sphere.getLastConsumedEnergy());
            if (rejecting != null) {
                assertEquals(20, rejecting.simulations);
                assertEquals(0, rejecting.commits);
            }
        }
    }

    @Test
    void actualAdjacentRayAndHubCountTheirSharedSphereOnceButKeepTheOldRayBuffer() throws Exception {
        try (PortFixture fixture = new PortFixture()) {
            TestHub hub = fixture.hub(BigNumber.valueOf(100));
            DemandRayReceiver ray = new DemandRayReceiver(fixture.port.getBlockPos().above(), hub.sphere, 12);
            fixture.level.place(ray);

            assertAmount(112, fixture.port.getBigEnergyStorage().getEnergyStored());
            assertAmount(112, fixture.port.getBigEnergyStorage().extractEnergy(BigNumber.valueOf(1_000), true));
            assertAmount(100, hub.sphere.getStoredEnergy());
            assertAmount(12, ray.buffer.getEnergyStored());
            assertAmount(112, fixture.port.getBigEnergyStorage().extractEnergy(BigNumber.valueOf(1_000), false));
            assertTrue(hub.sphere.getStoredEnergy().isZero());
            assertTrue(ray.buffer.getEnergyStored().isZero());
        }
    }

    @Test
    void portPartialCommitRefundsToOriginalSharedSphereAndRayBufferNotThePort() throws Exception {
        try (PortFixture fixture = new PortFixture()) {
            TestHub hub = fixture.hub(BigNumber.valueOf(100));
            DemandRayReceiver ray = new DemandRayReceiver(fixture.port.getBlockPos().above(), hub.sphere, 12);
            fixture.level.place(ray);
            Receiver target = fixture.receiver(Direction.DOWN, EnergyKind.BIG, BigNumber.valueOf(110));
            target.commitLimit = BigNumber.valueOf(3);

            fixture.port.tick();

            assertAmount(3, target.drain());
            assertAmount(97, hub.sphere.getStoredEnergy());
            assertAmount(3, hub.sphere.getLastConsumedEnergy());
            assertAmount(12, ray.buffer.getEnergyStored());
            assertTrue(fixture.localBuffer().isZero());
        }
    }

    @Test
    void rejectedBigCapabilityDoesNotRetryOrFallBackBeforeTryingAnotherFace() throws Exception {
        try (PortFixture fixture = new PortFixture()) {
            fixture.port.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(100), false);
            Receiver rejecting = fixture.receiver(Direction.DOWN, EnergyKind.BIG, BigNumber.valueOf(0));
            rejecting.capabilities.addAll(EnumSet.allOf(EnergyKind.class));
            Receiver accepting = fixture.receiver(Direction.UP, EnergyKind.FORGE, BigNumber.valueOf(7));

            fixture.port.tick();

            assertEquals(1, rejecting.simulations);
            assertEquals(0, rejecting.commits);
            assertAmount(7, accepting.drain());
            assertAmount(93, fixture.port.getBigEnergyStorage().getEnergyStored());
        }
    }

    @Test
    void partialCommitRefundRemainsAvailableToTheNextFaceWithoutRetryingTheFirst() throws Exception {
        try (PortFixture fixture = new PortFixture()) {
            fixture.port.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(100), false);
            Receiver partial = fixture.receiver(Direction.DOWN, EnergyKind.BIG, BigNumber.valueOf(10));
            partial.commitLimit = BigNumber.valueOf(3);
            Receiver next = fixture.receiver(Direction.UP, EnergyKind.FORGE, BigNumber.valueOf(7));

            fixture.port.tick();

            assertAmount(3, partial.drain());
            assertAmount(7, next.drain());
            assertAmount(90, fixture.port.getBigEnergyStorage().getEnergyStored());
            assertEquals(1, partial.simulations);
            assertEquals(1, partial.commits);
            assertEquals(1, next.commits);
        }
    }

    private static void assertRemoteRayOrdering(boolean rayFirst) throws Exception {
        try (PortFixture fixture = new PortFixture()) {
            TestHub hub = fixture.hub(BigNumber.valueOf(0));
            BigNumber generated = hub.generationBatch();
            Receiver target = fixture.receiver(Direction.DOWN, EnergyKind.FORGE, BigNumber.valueOf(7));
            RemoteRayDrain ray = new RemoteRayDrain(new BlockPos(32, 64, 32), hub.sphere);
            fixture.level.place(ray);

            for (int tick = 0; tick < 20; tick++) {
                fixture.level.tick = tick;
                boolean generationTick = tick % 5 == 0;
                if (generationTick) {
                    hub.sphere.generatePower(5L);
                    assertAmount(generated, fixture.port.getBigEnergyStorage().getEnergyStored());
                }
                if (rayFirst) ray.captureWholeSphere();
                fixture.port.tick();
                if (!rayFirst) ray.captureWholeSphere();

                assertAmount(!rayFirst && generationTick ? 7 : 0, target.drain());
                assertTrue(hub.sphere.getStoredEnergy().isZero());
                assertTrue(fixture.localBuffer().isZero());
                var arguments = ((net.minecraft.network.chat.contents.TranslatableContents)
                        fixture.port.getEnergySourceDiagnostics().getContents()).getArgs();
                assertEquals("0", arguments[1]);
                assertEquals("0", arguments[2]);
                assertEquals("0", arguments[3]);
                assertEquals("0", arguments[4]);
            }
            assertTrue(ray.buffer.getEnergyStored().signum() > 0);
            assertEquals(rayFirst ? 0 : 4, target.commits);
            assertTrue(fixture.port.getEnergySourceDiagnostics().getString().contains("passiveExtract=0 FE@never"));
        }
    }

    private static void assertAmount(long expected, BigNumber actual) {
        assertAmount(BigNumber.valueOf(expected), actual);
    }

    private static void assertAmount(BigNumber expected, BigNumber actual) {
        assertEquals(0, expected.compareTo(actual));
    }

    private enum EnergyKind {
        BIG, FLUX, FORGE
    }

    private static final class PortFixture implements AutoCloseable {
        private final List<Runnable> restorers = new ArrayList<>();
        private final PortLevel level;
        private final BigNumberEnergyOutputPortBlockEntity port;
        private final RegisterCapabilitiesEvent registration;

        private PortFixture() throws ReflectiveOperationException {
            Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
            Field singleton = unsafeType.getDeclaredField("theUnsafe");
            singleton.setAccessible(true);
            level = (PortLevel) unsafeType.getMethod("allocateInstance", Class.class)
                    .invoke(singleton.get(null), PortLevel.class);
            level.entities = new HashMap<>();
            port = new BigNumberEnergyOutputPortBlockEntity(BlockEntityType.CHEST,
                    new BlockPos(0, 64, 0), Blocks.CHEST.defaultBlockState());
            level.place(port);
            var constructor = RegisterCapabilitiesEvent.class.getDeclaredConstructor();
            constructor.setAccessible(true);
            registration = constructor.newInstance();
            register(FluxCapabilities.BIG_NUMBER_BLOCK, (world, position, state, entity, side) ->
                    world == level && entity instanceof Receiver receiver && receiver.query(EnergyKind.BIG, side)
                            ? receiver.big : null);
            register(FluxCapabilities.BLOCK, (world, position, state, entity, side) ->
                    world == level && entity instanceof Receiver receiver && receiver.query(EnergyKind.FLUX, side)
                            ? receiver.flux : null);
            register(Capabilities.EnergyStorage.BLOCK, (world, position, state, entity, side) ->
                    world == level && entity instanceof Receiver receiver && receiver.query(EnergyKind.FORGE, side)
                            ? receiver.forge : null);
        }

        @SuppressWarnings("unchecked")
        private <Storage> void register(BlockCapability<Storage, Direction> capability,
                                        IBlockCapabilityProvider<Storage, Direction> provider)
                throws ReflectiveOperationException {
            Field field = BlockCapability.class.getDeclaredField("providers");
            field.setAccessible(true);
            var providers = (Map<Block, List<IBlockCapabilityProvider<Storage, Direction>>>) field.get(capability);
            var previous = providers.get(Blocks.CHEST);
            providers.put(Blocks.CHEST, new ArrayList<>(previous == null ? List.of() : previous));
            restorers.add(() -> {
                if (previous == null) providers.remove(Blocks.CHEST);
                else providers.put(Blocks.CHEST, previous);
            });
            registration.registerBlock(capability, provider, Blocks.CHEST);
        }

        private Receiver receiver(Direction direction, EnergyKind kind, BigNumber limit) {
            Receiver receiver = new Receiver(port.getBlockPos().relative(direction), direction.getOpposite(), kind, limit);
            level.place(receiver);
            return receiver;
        }

        private TestHub hub(BigNumber stored) {
            TestHub hub = new TestHub(port.getBlockPos().south(), stored);
            level.place(hub);
            return hub;
        }

        private BigNumber localBuffer() {
            CompoundTag tag = new CompoundTag();
            port.saveAdditional(tag, null);
            return BigNumber.fromTag(tag.getCompound("EnergyBuffer"));
        }

        @Override
        public void close() {
            for (int index = restorers.size() - 1; index >= 0; index--) restorers.get(index).run();
        }
    }

    private static final class PortLevel extends ServerLevel {
        private Map<BlockPos, BlockEntity> entities;
        private long tick;

        private PortLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("fixture must not start a game world");
        }

        private void place(BlockEntity entity) {
            entities.put(entity.getBlockPos(), entity);
            entity.setLevel(this);
        }

        @Override public BlockEntity getBlockEntity(BlockPos position) { return entities.get(position); }
        @Override public BlockState getBlockState(BlockPos position) {
            BlockEntity entity = entities.get(position);
            return entity == null ? Blocks.AIR.defaultBlockState() : entity.getBlockState();
        }
        @Override public boolean hasChunkAt(BlockPos position) { return true; }
        @Override public long getGameTime() { return tick; }
        @Override public ResourceKey<Level> dimension() { return Level.OVERWORLD; }
        @Override public void blockEntityChanged(BlockPos position) { }
        @Override public void updateNeighbourForOutputSignal(BlockPos position, Block block) { }
    }

    private static final class TestHub extends DysonHubBlockEntity {
        private final DysonSphereProgressSavedData data = new DysonSphereProgressSavedData();
        private final DysonSphereStructure sphere = new DysonSphereStructure();

        private TestHub(BlockPos position, BigNumber stored) {
            super(BlockEntityType.CHEST, position, Blocks.CHEST.defaultBlockState());
            data.getSpheres().put("selected", sphere);
            CompoundTag selected = new CompoundTag();
            selected.putString("dysonSphereId", "selected");
            loadAdditional(selected, null);
            CompoundTag energy = new CompoundTag();
            energy.put("storedEnergy", stored.toTag());
            sphere.deserializeNBT(null, energy);
        }

        private BigNumber generationBatch() {
            sphere.setTotalWrappedExact(AbsoluteInteger.parse("4.41E987"));
            BigNumber batch = sphere.getRawEnergy().multiplySmallInteger(5L);
            assertTrue(batch.signum() > 0);
            return batch;
        }

        @Override public boolean isActiveHub() { return true; }
        @Override DysonSphereProgressSavedData energyData() { return data; }
    }

    private static final class RemoteRayDrain extends BlockEntity implements OriginalRayReceiverBridge {
        private final DysonSphereStructure sphere;
        private final BigNumberEnergyBuffer buffer = new BigNumberEnergyBuffer(() -> { });

        private RemoteRayDrain(BlockPos position, DysonSphereStructure sphere) {
            super(BlockEntityType.CHEST, position, Blocks.CHEST.defaultBlockState());
            this.sphere = sphere;
        }

        private void captureWholeSphere() {
            buffer.receiveEnergy(sphere.extractEnergy(sphere.getStoredEnergy(), false), false);
        }

        @Override public IBigNumberEnergyStorage dcpAddon$getBigEnergyStorage() { return buffer; }
        @Override public IFNEnergyStorage dcpAddon$getFluxEnergyStorage() { return null; }
        @Override public IEnergyStorage dcpAddon$getForgeEnergyStorage() { return null; }
    }

    private static final class DemandRayReceiver extends BlockEntity implements OriginalRayReceiverBridge {
        private final BigNumberEnergyBuffer buffer = new BigNumberEnergyBuffer(() -> { });
        private final RayReceiverEnergySource source;

        private DemandRayReceiver(BlockPos position, DysonSphereStructure sphere, long legacyEnergy) {
            super(BlockEntityType.CHEST, position, Blocks.CHEST.defaultBlockState());
            buffer.receiveEnergy(BigNumber.valueOf(legacyEnergy), false);
            source = new RayReceiverEnergySource(buffer,
                    () -> RayReceiverEnergySource.sphereSource("hub/selected", sphere, () -> { }));
        }

        @Override public List<RayReceiverEnergySource.Source> dcpAddon$getOutputSources(Direction side) {
            return side == Direction.DOWN ? source.outputSources(this) : List.of();
        }
        @Override public IBigNumberEnergyStorage dcpAddon$getBigEnergyStorage() { return source; }
        @Override public IFNEnergyStorage dcpAddon$getFluxEnergyStorage() { return null; }
        @Override public IEnergyStorage dcpAddon$getForgeEnergyStorage() { return null; }
    }

    private static final class Receiver extends BlockEntity {
        private final Direction inputSide;
        private final EnumSet<EnergyKind> capabilities;
        private final Map<EnergyKind, Integer> queries = new EnumMap<>(EnergyKind.class);
        private final BigNumberEnergyBuffer buffer = new BigNumberEnergyBuffer(() -> { });
        private final BigNumber limit;
        private BigNumber commitLimit;
        private BigNumber lastOffer = BigNumber.valueOf(0);
        private int simulations;
        private int commits;

        private final IBigNumberEnergyStorage big = new IBigNumberEnergyStorage() {
            @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) { return accept(maximum, simulate); }
            @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) { return BigNumber.valueOf(0); }
            @Override public BigNumber getEnergyStored() { return buffer.getEnergyStored(); }
            @Override public boolean canExtract() { return false; }
            @Override public boolean canReceive() { return true; }
        };
        private final IFNEnergyStorage flux = new IFNEnergyStorage() {
            @Override public long receiveEnergyL(long maximum, boolean simulate) {
                return accept(BigNumber.valueOf(maximum), simulate).getEnergyStoredLong();
            }
            @Override public long extractEnergyL(long maximum, boolean simulate) { return 0; }
            @Override public long getEnergyStoredL() { return buffer.getEnergyStored().getEnergyStoredLong(); }
            @Override public long getMaxEnergyStoredL() { return Long.MAX_VALUE; }
            @Override public boolean canExtract() { return false; }
            @Override public boolean canReceive() { return true; }
        };
        private final IEnergyStorage forge = new IEnergyStorage() {
            @Override public int receiveEnergy(int maximum, boolean simulate) {
                return (int) accept(BigNumber.valueOf(maximum), simulate).getEnergyStoredLong();
            }
            @Override public int extractEnergy(int maximum, boolean simulate) { return 0; }
            @Override public int getEnergyStored() {
                return (int) Math.min(Integer.MAX_VALUE, buffer.getEnergyStored().getEnergyStoredLong());
            }
            @Override public int getMaxEnergyStored() { return Integer.MAX_VALUE; }
            @Override public boolean canExtract() { return false; }
            @Override public boolean canReceive() { return true; }
        };

        private Receiver(BlockPos position, Direction inputSide, EnergyKind kind, BigNumber limit) {
            super(BlockEntityType.CHEST, position, Blocks.CHEST.defaultBlockState());
            this.inputSide = inputSide;
            this.capabilities = EnumSet.of(kind);
            this.limit = limit;
        }

        private boolean query(EnergyKind kind, Direction side) {
            assertEquals(inputSide, side);
            queries.merge(kind, 1, Integer::sum);
            return capabilities.contains(kind);
        }

        private BigNumber accept(BigNumber maximum, boolean simulate) {
            if (simulate) simulations++;
            else commits++;
            lastOffer = maximum.deepCopy();
            BigNumber accepted = limit == null ? maximum.deepCopy() : limit.quote(maximum.deepCopy());
            if (!simulate && commitLimit != null) accepted = commitLimit.quote(accepted);
            return buffer.receiveEnergy(accepted, simulate);
        }

        private BigNumber drain() {
            return buffer.extractEnergy(buffer.getEnergyStored(), false);
        }
    }
}
