package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.*;

import com.gugugaga233.dysoncubeprojectaddon.ForgeVanillaBootstrapExtension;
import com.gugugaga233.dysoncubeprojectaddon.DCPForgeCapabilities;
import com.gugugaga233.dysoncubeprojectaddon.util.RayReceiverEnergy;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.IBigNumberEnergyStorage;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.energy.IEnergyStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

@ExtendWith(ForgeVanillaBootstrapExtension.class)
class BigNumberEnergyOutputPortTest {
    @Test
    void partialReceiptsFromEachCapabilityOnlyConsumeWhatEnteredTheTarget() {
        for (Class<?> capability : new Class<?>[]{
                IBigNumberEnergyStorage.class, IFNEnergyStorage.class, IEnergyStorage.class}) {
            DysonSphereProgressSavedData data = seeded(BigNumber.valueOf(100));
            AtomicInteger commits = new AtomicInteger();
            BiFunction<BigNumber, Boolean, BigNumber> acceptFour = (offered, simulate) -> {
                assertEquals(0, BigNumber.valueOf(simulate ? 100 : 10).compareTo(offered));
                if (!simulate) commits.incrementAndGet();
                return BigNumber.valueOf(simulate ? 10 : 4);
            };
            BigNumber received = port().pushTo(
                    data,
                    capability == IBigNumberEnergyStorage.class
                            ? receiver(IBigNumberEnergyStorage.class, acceptFour) : null,
                    capability == IFNEnergyStorage.class
                            ? receiver(IFNEnergyStorage.class, acceptFour) : null,
                    capability == IEnergyStorage.class ? receiver(IEnergyStorage.class, acceptFour) : null,
                    null);
            assertEquals(0, BigNumber.valueOf(4).compareTo(received), capability.getSimpleName());
            assertEquals(1, commits.get());
            assertEquals(0, BigNumber.valueOf(96).compareTo(sphere(data).getStoredEnergy()));
            assertEquals(0, BigNumber.valueOf(4).compareTo(sphere(data).getLastConsumedEnergy()));
            assertTrue(data.isDirty());
            DysonSphereProgressSavedData reloaded = DysonSphereProgressSavedData.load(data.save(new CompoundTag()));
            assertEquals(0, BigNumber.valueOf(96).compareTo(sphere(reloaded).getStoredEnergy()));
        }
    }

    @Test
    void rejectionRestoresTheSameSphereAndDoesNotFallBackToAnotherCapability() {
        DysonSphereProgressSavedData data = seeded(BigNumber.valueOf(100));
        var big = receiver(IBigNumberEnergyStorage.class,
                (offered, simulate) -> BigNumber.valueOf(simulate ? 10 : 0));
        var flux = receiver(IFNEnergyStorage.class, (offered, simulate) -> fail("BigNumber already selected"));
        var forge = receiver(IEnergyStorage.class, (offered, simulate) -> fail("BigNumber already selected"));
        assertTrue(port().pushTo(data, big, flux, forge, null).isZero());
        assertEquals(0, BigNumber.valueOf(100).compareTo(sphere(data).getStoredEnergy()));
        assertTrue(sphere(data).getLastConsumedEnergy().isZero());
        assertEquals(0, BigNumber.valueOf(7).compareTo(port().pushTo(
                data, null, receiver(IFNEnergyStorage.class, (offered, simulate) -> BigNumber.valueOf(7)),
                forge, null)));
    }

    @Test
    void commitWithUnknownReceiptDoesNotCreditTheReservationAgain() {
        DysonSphereProgressSavedData data = seeded(BigNumber.valueOf(100));
        IllegalStateException transferFailure = new IllegalStateException("The receiver did not return a receipt");
        var big = receiver(IBigNumberEnergyStorage.class, (offered, simulate) -> {
            if (simulate) return BigNumber.valueOf(10);
            assertEquals(0, BigNumber.valueOf(90).compareTo(sphere(data).getStoredEnergy()));
            throw transferFailure;
        });
        assertSame(transferFailure, assertThrows(IllegalStateException.class,
                () -> port().pushTo(data, big, null, null, null)));
        assertEquals(0, BigNumber.valueOf(90).compareTo(sphere(data).getStoredEnergy()));
        assertTrue(data.isDirty());
    }

    @Test
    void layeredOfferUsesTheBigNumberCapabilityAndFiniteQuotesCannotDuplicateIt() {
        BigNumber layered = BigNumber.scientific("1", "1" + "0".repeat(1000));
        DysonSphereProgressSavedData data = seeded(layered);
        var flux = receiver(IFNEnergyStorage.class, (offered, simulate) -> {
            assertTrue(simulate);
            return offered;
        });
        assertTrue(port().pushTo(data, null, flux, null, null).isZero());
        assertEquals(0, layered.compareTo(sphere(data).getStoredEnergy()));
        var big = receiver(IBigNumberEnergyStorage.class, (offered, simulate) -> offered);
        assertEquals(0, layered.compareTo(port().pushTo(data, big, null, null, null)));
        assertTrue(sphere(data).getStoredEnergy().isZero());
    }

    @Test
    void energyReceivedWithoutAnAdjacentHubSurvivesReloadAndARejectedPush() {
        BigNumberEnergyOutputPortBlockEntity port = port();
        assertEquals(100, port.getFluxEnergyStorage().receiveEnergyL(100, true));
        assertEquals(0, port.getForgeEnergyStorage().getEnergyStored());
        assertEquals(100, port.getFluxEnergyStorage().receiveEnergyL(100, false));

        CompoundTag saved = new CompoundTag();
        port.saveAdditional(saved);
        BigNumberEnergyOutputPortBlockEntity reloaded = port();
        reloaded.load(saved);
        var refuses = receiver(IEnergyStorage.class,
                (offered, simulate) -> simulate ? offered : BigNumber.valueOf(0));
        assertTrue(reloaded.pushTo(null, null, null, refuses, null).isZero());
        assertEquals(100, reloaded.getForgeEnergyStorage().getEnergyStored());
        var acceptsPart = receiver(IEnergyStorage.class,
                (offered, simulate) -> BigNumber.valueOf(simulate ? 10 : 4));
        assertEquals(4L, reloaded.pushTo(null, null, null, acceptsPart, null).getEnergyStoredLong());
        assertEquals(96, reloaded.getForgeEnergyStorage().getEnergyStored());
        assertEquals(2, reloaded.getForgeEnergyStorage().extractEnergy(2, false));
        assertEquals(94, reloaded.getFluxEnergyStorage().getEnergyStoredL());
    }

    @Test
    void constructorTimeCapabilityAttachmentDoesNotResolveFieldsUntilTheyAreInitialized() throws Exception {
        class ConstructorPort extends BigNumberEnergyOutputPortBlockEntity {
            private IBigNumberEnergyStorage available;
            private final AttachCapabilitiesEvent<BlockEntity> event;

            ConstructorPort() {
                super(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
                event = new AttachCapabilitiesEvent<>(BlockEntity.class, this);
                DCPForgeCapabilities.attach(event);
                available = super.getBigEnergyStorage();
            }

            @Override public IBigNumberEnergyStorage getBigEnergyStorage() { return available; }
        }
        var port = new ConstructorPort();
        var provider = port.event.getCapabilities().values().iterator().next();
        var big = attachedStorage(provider, "bigNumber", IBigNumberEnergyStorage.class);
        assertSame(port.getBigEnergyStorage(), big);
        assertEquals(15, attachedStorage(provider, "forgeEnergy", IEnergyStorage.class).receiveEnergy(15, false));
        assertEquals(15L, port.getBigEnergyStorage().getEnergyStored().getEnergyStoredLong());
        port.event.getListeners().forEach(Runnable::run);
        assertThrows(AssertionError.class, () -> attachedStorage(provider, "bigNumber", IBigNumberEnergyStorage.class));
    }

    private static <T> T attachedStorage(Object provider, String fieldName, Class<T> type) throws Exception {
        var field = provider.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        var optional = (LazyOptional<?>) field.get(provider);
        return type.cast(optional.orElseThrow(AssertionError::new));
    }

    @Test
    void receiverAndHubShareTheSameSphereAndReconnectingDoesNotDuplicateEnergy() {
        var port = port();
        var data = seeded(BigNumber.valueOf(100));
        var ray = new RayReceiverEnergy(() -> {});
        data.chargeRayReceiver("test", ray.buffer());
        assertTrue(data.getStoredEnergy().isZero());
        var acceptsFour = receiver(IBigNumberEnergyStorage.class,
                (offered, simulate) -> BigNumber.valueOf(simulate ? 10 : 4));
        assertTrue(port.pushTo(data, acceptsFour, null, null, null).isZero());
        assertEquals(100L, ray.getEnergyStored().getEnergyStoredLong());
        assertEquals(4L, port.pushTo(data, acceptsFour, null, null, null, List.of(ray)).getEnergyStoredLong());
        assertEquals(96L, ray.getEnergyStored().getEnergyStoredLong());
        assertTrue(data.getStoredEnergy().isZero());
        data.chargeRayReceiver("test", ray.buffer());
        assertEquals(96L, ray.getEnergyStored().getEnergyStoredLong());
    }

    @Test
    void roundedPartialReceiptDoesNotRestoreAlreadyAcceptedEnergy() {
        var port = port();
        BigNumber large = BigNumber.scientific("1", "100");
        port.getBigEnergyStorage().receiveEnergy(large, false);
        var tinyReceipt = receiver(IBigNumberEnergyStorage.class,
                (offered, simulate) -> simulate ? offered : BigNumber.valueOf(1));
        assertEquals(1L, port.pushTo(null, tinyReceipt, null, null, null).getEnergyStoredLong());
        BigNumber remaining = port.getBigEnergyStorage().getEnergyStored();
        assertTrue(remaining.compareTo(large) < 0);
        assertTrue(remaining.compareTo(BigNumber.scientific("9", "99")) > 0);
    }

    private static BigNumberEnergyOutputPortBlockEntity port() {
        return new BigNumberEnergyOutputPortBlockEntity(
                BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
    }

    private static DysonSphereProgressSavedData seeded(BigNumber energy) {
        DysonSphereProgressSavedData data = new DysonSphereProgressSavedData();
        DysonSphereStructure sphere = new DysonSphereStructure();
        CompoundTag stored = sphere.serializeNBT();
        stored.put("storedEnergy", energy.toTag());
        sphere.deserializeNBT(stored);
        data.getSpheres().put("test", sphere);
        return data;
    }

    private static DysonSphereStructure sphere(DysonSphereProgressSavedData data) {
        return data.getSpheres().get("test");
    }

    private static <T> T receiver(Class<T> type, BiFunction<BigNumber, Boolean, BigNumber> accept) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "canReceive" -> true;
                    case "receiveEnergy", "receiveEnergyL" -> {
                        Object capacity = arguments[0];
                        BigNumber offered = capacity instanceof BigNumber big
                                ? big : BigNumber.valueOf(((Number) capacity).longValue());
                        BigNumber result = accept.apply(offered, (boolean) arguments[1]);
                        if (capacity instanceof Integer) yield (int) result.getEnergyStoredLong();
                        if (capacity instanceof Long) yield result.getEnergyStoredLong();
                        yield result;
                    }
                    default -> throw new AssertionError(method.getName());
                }));
    }
}
