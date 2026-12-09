package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyBuffer;
import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyTransfer;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.energy.EnergyStorage;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonHubLiveCapabilityTest {
    @Test
    void allCachedCapabilitiesReadNewGenerationBeforeTheNextSnapshotTick() {
        TestHub hub = new TestHub();
        hub.select("selected", BigNumber.valueOf(0));
        var big = hub.getBigEnergyStorage();
        var flux = hub.getFluxEnergyStorage();
        var forge = hub.getForgeEnergyStorage();
        setStoredEnergy(hub.selected(), BigNumber.valueOf(100));

        assertAmount(BigNumber.valueOf(100), big.getEnergyStored());
        assertEquals(100L, flux.getEnergyStoredL());
        assertEquals(100, forge.getEnergyStored());
        assertEquals(7L, flux.extractEnergyL(7L, true));
        assertEquals(7, forge.extractEnergy(7, true));
        assertAmount(BigNumber.valueOf(100), hub.selected().getStoredEnergy());

        assertEquals(7, forge.extractEnergy(7, false));
        assertAmount(BigNumber.valueOf(93), big.getEnergyStored());
        assertEquals(93L, flux.getEnergyStoredL());
        assertEquals(93, forge.getEnergyStored());
    }

    @Test
    void committedExtractionRefreshesTheSnapshotFromTheRealRemainingBalance() {
        TestHub hub = new TestHub();
        hub.select("selected", BigNumber.valueOf(1_000));
        setStoredEnergy(hub.selected(), BigNumber.valueOf(20));

        assertAmount(BigNumber.valueOf(7), hub.getBigEnergyStorage().extractEnergy(BigNumber.valueOf(7), false));

        CompoundTag saved = new CompoundTag();
        hub.saveAdditional(saved, null);
        assertAmount(BigNumber.valueOf(13), BigNumber.fromTag(saved.getCompound("energy")));
        assertAmount(BigNumber.valueOf(13), hub.getRawEnergy());
        assertEquals(13L, hub.getFluxEnergyStorage().getEnergyStoredL());
    }

    @Test
    void cachedCapabilitiesFollowSelectionWithoutBorrowingAnUnselectedSphere() {
        TestHub hub = new TestHub();
        hub.select("selected", BigNumber.valueOf(0));
        var big = hub.getBigEnergyStorage();
        var flux = hub.getFluxEnergyStorage();
        var forge = hub.getForgeEnergyStorage();
        setStoredEnergy(hub.selected(), BigNumber.valueOf(20));
        DysonSphereStructure other = new DysonSphereStructure();
        setStoredEnergy(other, BigNumber.scientific("7", "10000"));
        hub.data.getSpheres().put("other", other);

        assertAmount(BigNumber.valueOf(20), big.getEnergyStored());
        assertAmount(BigNumber.valueOf(20), big.extractEnergy(BigNumber.valueOf(100), false));
        assertTrue(big.getEnergyStored().isZero());
        assertEquals(0L, flux.getEnergyStoredL());
        assertEquals(0, forge.getEnergyStored());
        assertAmount(BigNumber.scientific("7", "10000"), other.getStoredEnergy());

        hub.select("other", BigNumber.valueOf(0));

        assertEquals("other", hub.getEnergySourceId());
        assertAmount(BigNumber.scientific("7", "10000"), big.getEnergyStored());
        assertEquals(Long.MAX_VALUE, flux.getEnergyStoredL());
        assertEquals(Integer.MAX_VALUE, forge.getEnergyStored());
        assertEquals(1, forge.extractEnergy(1, false));
        assertAmount(BigNumber.scientific("7", "10000"), big.getEnergyStored());
    }

    @Test
    void cachedCapabilitiesStopExposingEnergyWhenTheHubIsInactiveOrRemoved() {
        TestHub hub = new TestHub();
        hub.select("selected", BigNumber.valueOf(50));
        setStoredEnergy(hub.selected(), BigNumber.valueOf(50));
        var big = hub.getBigEnergyStorage();
        var flux = hub.getFluxEnergyStorage();
        var forge = hub.getForgeEnergyStorage();

        hub.active = false;

        assertNull(hub.getBigEnergyStorage());
        assertFalse(big.canExtract());
        assertFalse(flux.canExtract());
        assertFalse(forge.canExtract());
        assertTrue(big.getEnergyStored().isZero());
        assertEquals(0L, flux.getEnergyStoredL());
        assertEquals(0, forge.getEnergyStored());
        assertTrue(big.extractEnergy(BigNumber.valueOf(10), false).isZero());
        assertEquals(0L, flux.extractEnergyL(10, false));
        assertEquals(0, forge.extractEnergy(10, false));
        assertAmount(BigNumber.valueOf(50), hub.selected().getStoredEnergy());

        hub.active = true;
        hub.setRemoved();

        assertFalse(big.canExtract());
        assertTrue(big.getEnergyStored().isZero());
        assertEquals(0L, flux.getEnergyStoredL());
        assertEquals(0, forge.getEnergyStored());
        assertTrue(big.extractEnergy(BigNumber.valueOf(10), false).isZero());

        hub.clearRemoved();

        assertTrue(big.canExtract());
        assertEquals(50, forge.getEnergyStored());
    }

    @Test
    void fiveTickGenerationAndRealDepletionReachAllCapabilitiesImmediately() {
        TestHub hub = new TestHub();
        hub.select("selected", BigNumber.valueOf(0));
        var big = hub.getBigEnergyStorage();
        var flux = hub.getFluxEnergyStorage();
        var forge = hub.getForgeEnergyStorage();
        hub.selected().setTotalWrappedExact(AbsoluteInteger.parse("4.41E987"));
        BigNumber generated = hub.selected().getRawEnergy().multiplySmallInteger(5L);
        assertTrue(generated.signum() > 0);

        for (int tick = 0; tick < 20; tick++) {
            if (tick % 5 == 0) hub.selected().generatePower(5L);
            if (tick % 5 == 0) {
                assertAmount(generated, big.getEnergyStored());
                assertEquals(Long.MAX_VALUE, flux.getEnergyStoredL());
                assertEquals(Integer.MAX_VALUE, forge.getEnergyStored());
                assertAmount(generated, big.extractEnergy(generated, true));
                assertAmount(generated, big.getEnergyStored());
                assertAmount(generated, big.extractEnergy(generated, false));
            }
            assertTrue(big.getEnergyStored().isZero());
            assertEquals(0L, flux.getEnergyStoredL());
            assertEquals(0, forge.getEnergyStored());
        }
    }

    @Test
    void wholeBigNumberTransfersThroughThePortTrackFiveTickSourceReplenishment() {
        TestHub hub = new TestHub();
        TestPort port = new TestPort();
        port.add(hub);
        var output = port.getBigEnergyStorage();
        var flux = port.getFluxEnergyStorage();
        var forge = port.getForgeEnergyStorage();
        BigNumberEnergyBuffer target = new BigNumberEnergyBuffer(() -> { });
        hub.selected().setTotalWrappedExact(AbsoluteInteger.parse("4.41E987"));
        BigNumber generated = hub.selected().getRawEnergy().multiplySmallInteger(5L);

        for (int tick = 0; tick < 20; tick++) {
            boolean generationTick = tick % 5 == 0;
            if (generationTick) hub.selected().generatePower(5L);
            BigNumber available = generationTick ? generated.deepCopy() : BigNumber.valueOf(0);
            assertAmount(available, output.extractEnergy(generated, true));
            assertAmount(available, output.extractEnergy(generated, true));
            assertAmount(available, hub.selected().getStoredEnergy());

            assertAmount(available, BigNumberEnergyTransfer.push(output, target, null, null,
                    Long.MAX_VALUE, amount -> output.receiveEnergy(amount, false)));

            assertAmount(generated.deepCopy().multiplySmallInteger(1L + tick / 5), target.getEnergyStored());
            assertTrue(hub.selected().getStoredEnergy().isZero());
            assertTrue(output.getEnergyStored().isZero());
            assertEquals(0L, flux.getEnergyStoredL());
            assertEquals(0, forge.getEnergyStored());
        }
    }

    @Test
    void finiteForgeTransfersThroughThePortPreserveNativeFluxAbsorption() {
        TestHub hub = new TestHub();
        BigNumber huge = BigNumber.scientific("7", "10000");
        setStoredEnergy(hub.selected(), huge);
        TestPort port = new TestPort();
        port.add(hub);
        var output = port.getBigEnergyStorage();
        EnergyStorage target = new EnergyStorage(Integer.MAX_VALUE);

        for (int tick = 0; tick < 20; tick++) {
            assertEquals(Integer.MAX_VALUE,
                    port.getForgeEnergyStorage().extractEnergy(Integer.MAX_VALUE, true));
            assertAmount(huge, hub.selected().getStoredEnergy());
            assertAmount(BigNumber.valueOf(Integer.MAX_VALUE), BigNumberEnergyTransfer.push(
                    output, null, null, target, Long.MAX_VALUE, amount -> output.receiveEnergy(amount, false)));
            assertEquals(Integer.MAX_VALUE, target.getEnergyStored());
            assertEquals(Integer.MAX_VALUE, target.extractEnergy(Integer.MAX_VALUE, false));
            assertAmount(huge, hub.selected().getStoredEnergy());
            assertAmount(huge, output.getEnergyStored());
        }
    }

    @Test
    void competingSphereConsumerInvalidatesThePortQuoteUntilGenerationResumes() {
        TestHub hub = new TestHub();
        setStoredEnergy(hub.selected(), BigNumber.valueOf(25));
        TestPort port = new TestPort();
        port.add(hub);
        var output = port.getBigEnergyStorage();

        assertAmount(BigNumber.valueOf(20), output.extractEnergy(BigNumber.valueOf(20), true));
        assertAmount(BigNumber.valueOf(25), hub.selected().extractEnergy(BigNumber.valueOf(25), false));
        assertTrue(output.extractEnergy(BigNumber.valueOf(20), false).isZero());
        assertTrue(output.getEnergyStored().isZero());
        assertEquals(0L, port.getFluxEnergyStorage().getEnergyStoredL());
        assertEquals(0, port.getForgeEnergyStorage().getEnergyStored());
        hub.selected().setTotalWrappedExact(AbsoluteInteger.parse("100"));
        BigNumber generated = hub.selected().getRawEnergy().multiplySmallInteger(5L);
        hub.selected().generatePower(5L);

        assertTrue(generated.signum() > 0);
        assertAmount(generated, output.getEnergyStored());
        assertAmount(generated, output.extractEnergy(generated, false));
        assertTrue(hub.selected().getStoredEnergy().isZero());
    }

    private static void assertAmount(BigNumber expected, BigNumber actual) {
        assertEquals(0, expected.compareTo(actual));
    }

    private static void setStoredEnergy(DysonSphereStructure sphere, BigNumber amount) {
        CompoundTag tag = new CompoundTag();
        tag.put("storedEnergy", amount.toTag());
        sphere.deserializeNBT(null, tag);
    }

    private static final class TestHub extends DysonHubBlockEntity {
        private final DysonSphereProgressSavedData data = new DysonSphereProgressSavedData();
        private boolean active = true;

        private TestHub() {
            super(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
            data.getSpheres().put("selected", new DysonSphereStructure());
        }

        @Override
        public boolean isActiveHub() {
            return active;
        }

        @Override
        DysonSphereProgressSavedData energyData() {
            return data;
        }

        private void select(String sourceId, BigNumber staleSnapshot) {
            CompoundTag tag = new CompoundTag();
            tag.putString("dysonSphereId", sourceId);
            tag.put("energy", staleSnapshot.toTag());
            loadAdditional(tag, null);
        }

        private DysonSphereStructure selected() {
            return data.getSpheres().get("selected");
        }
    }

    private static final class TestPort extends BigNumberEnergyOutputPortBlockEntity {
        private final List<EnergySource> sources = new ArrayList<>();

        private TestPort() {
            super(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
        }

        private void add(DysonHubBlockEntity hub) {
            sources.add(new EnergySource("hub/selected", "hub/selected", hub.getBigEnergyStorage(), true));
        }

        @Override
        List<EnergySource> adjacentEnergySources() {
            return sources;
        }
    }
}
