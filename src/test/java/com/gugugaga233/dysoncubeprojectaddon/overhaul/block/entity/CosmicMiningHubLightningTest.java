package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.AE2LightningOutputBridge;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenCosmicMiningHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.MiningStarTier;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.MiningTargetData;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetDefinition;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetDefinitionRegistry;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetType;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class CosmicMiningHubLightningTest {
    private static final PlanetaryLightningResource HIGH = PlanetaryLightningResource.HIGH_VOLTAGE;
    private static final PlanetaryLightningResource EXTREME = PlanetaryLightningResource.EXTREME_HIGH_VOLTAGE;

    @Test
    void lightningUsesMinedItemRulesAndPersistsTheirLimitWithoutAcceptingAFluidOrProductAlias() {
        TestHub hub = new TestHub(20, 30, 0);
        var settings = hub.getAE2ExportSettings();
        for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
            hub.configureAE2Rule(resource.id().toString(), OreProcessingExportSettings.Kind.MINED_ITEM,
                    true, "1e100");
            var rule = settings.rules(OreProcessingExportSettings.Kind.MINED_ITEM).get(resource.id());
            assertTrue(rule.enabled());
            assertEquals("1" + "0".repeat(100), rule.limitText());
            hub.configureAE2Rule(resource.id().toString(), OreProcessingExportSettings.Kind.FLUID,
                    true, "");
            hub.configureAE2Rule(resource.id().toString(), OreProcessingExportSettings.Kind.PROCESSED_ITEM,
                    true, "");
            assertFalse(settings.rules(OreProcessingExportSettings.Kind.FLUID).containsKey(resource.id()));
            assertFalse(settings.rules(OreProcessingExportSettings.Kind.PROCESSED_ITEM).containsKey(resource.id()));
            assertTrue(hub.configureAE2CellTarget(resource.id().toString(),
                    OreProcessingExportSettings.Kind.MINED_ITEM, ""));
        }
        CompoundTag saved = new CompoundTag();
        hub.saveAdditional(saved, null);
        TestHub restored = new TestHub(0, 0, 0);
        restored.loadAdditional(saved, null);
        for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
            var rule = restored.getAE2ExportSettings().rules(
                    OreProcessingExportSettings.Kind.MINED_ITEM).get(resource.id());
            assertTrue(rule.enabled());
            assertEquals("1" + "0".repeat(100), rule.limitText());
        }
        assertAmount(500, restored.getLocalUpgradeEnergy());
    }

    @Test
    void snapshotListsOnlyCurrentPlanetResourcesAndRetainsBothTiersInInventory() {
        TestHub hub = new TestHub(20, 30, 40);
        ClientboundOpenCosmicMiningHubPacket snapshot = new ClientboundOpenCosmicMiningHubPacket();
        for (PlanetType type : PlanetType.values()) {
            MiningTargetData target = MiningTargetData.create(PlanetDefinition.builtIn(type),
                    42L, MiningStarTier.SINGLE_PLANET);
            hub.populateLightningSnapshot(snapshot, target);

            assertEquals(type.category() == PlanetType.Category.GAS_GIANT
                    ? "ae2lt:high_voltage_lightning;ae2lt:extreme_high_voltage_lightning" : "",
                    snapshot.resourceLightning, type.id());
            assertEquals("ae2lt:high_voltage_lightning,20;ae2lt:extreme_high_voltage_lightning,30",
                    snapshot.lightningInventory, type.id());
            assertEquals("40", snapshot.legacyLightningInventory, type.id());
            assertAmount(40, hub.getLegacyStoredLightning());
            assertAmount(90, hub.getStoredLightning());
        }
        MiningTargetData configured = MiningTargetData.create(PlanetDefinitionRegistry.parse(
                "custom_gas|Custom Gas|GAS_GIANT|silicate|250|750|125|test:textures/gas.png"),
                42L, MiningStarTier.SINGLE_PLANET);
        hub.populateLightningSnapshot(snapshot, configured);
        assertEquals("ae2lt:high_voltage_lightning;ae2lt:extreme_high_voltage_lightning",
                snapshot.resourceLightning);
    }

    @Test
    void nativeOutputHandlerExtractsTheRequestedTierAndNeverConsumesOrdinaryEnergy() throws Exception {
        TestHub hub = new TestHub(20, 30, 0);
        Handler handler = handler(hub);

        assertTrue(handler.canExtract(Tier.HIGH_VOLTAGE));
        assertFalse(handler.canInsert(Tier.HIGH_VOLTAGE));
        assertEquals(0, handler.insert(Tier.HIGH_VOLTAGE, 100, false));
        assertEquals(20, handler.getStored(Tier.HIGH_VOLTAGE));
        assertEquals(30, handler.getStored(Tier.EXTREME_HIGH_VOLTAGE));
        assertEquals(12, handler.extract(Tier.HIGH_VOLTAGE, 12, true));
        assertEquals(20, handler.getStored(Tier.HIGH_VOLTAGE));
        assertEquals(12, handler.extract(Tier.HIGH_VOLTAGE, 12, false));
        assertEquals(8, handler.getStored(Tier.HIGH_VOLTAGE));
        assertEquals(30, handler.getStored(Tier.EXTREME_HIGH_VOLTAGE));
        assertEquals(0, handler.extract(Tier.UNSUPPORTED, 10, false));
        assertEquals(0, handler.extract(Tier.HIGH_VOLTAGE, -1, false));
        assertFalse(handler.canExtract(Tier.UNSUPPORTED));
        assertTrue(handler.isEmpty(Tier.UNSUPPORTED));
        assertAmount(500, hub.getLocalUpgradeEnergy());
    }

    @Test
    void existingCapabilityReferenceStopsExtractingWhenHubIsInactiveOrRemoved() throws Exception {
        TestHub hub = new TestHub(20, 30, 0);
        Handler handler = handler(hub);
        hub.active = false;

        assertFalse(handler.canExtract(Tier.HIGH_VOLTAGE));
        assertEquals(0, handler.getStored(Tier.HIGH_VOLTAGE));
        assertEquals(0, handler.extract(Tier.HIGH_VOLTAGE, 10, false));
        assertNull(hub.getLightningCapabilityHandler());
        hub.active = true;
        hub.setRemoved();

        assertFalse(handler.canExtract(Tier.HIGH_VOLTAGE));
        assertEquals(0, handler.extract(Tier.HIGH_VOLTAGE, 10, false));
        assertAmount(20, hub.getStoredLightning(HIGH));
        assertAmount(500, hub.getLocalUpgradeEnergy());
    }

    @Test
    void partialReceiverCommitRefundsTheUnacceptedLightningToTheSource() throws Exception {
        TestHub hub = new TestHub(20, 30, 0);

        assertEquals(4, transfer(hub, HIGH, (amount, simulate) -> simulate ? 15L : 4L));
        assertAmount(16, hub.getStoredLightning(HIGH));
        assertAmount(30, hub.getStoredLightning(EXTREME));
        assertAmount(500, hub.getLocalUpgradeEnergy());
        assertEquals(0, transfer(hub, EXTREME, (amount, simulate) -> {
            if (!simulate) throw new IllegalStateException("Receiver rejected commit");
            return 25L;
        }));
        assertAmount(30, hub.getStoredLightning(EXTREME));
    }

    @Test
    void sourceChangesBetweenSimulationAndCommitCannotCreateLightning() throws Exception {
        TestHub hub = new TestHub(20, 30, 0);

        assertEquals(3, transfer(hub, HIGH, (amount, simulate) -> {
            if (simulate) {
                assertAmount(17, hub.extractLightning(HIGH, BigNumber.valueOf(17), false));
                return Long.MAX_VALUE;
            }
            assertEquals(3L, amount.longValue());
            return Long.MAX_VALUE;
        }));
        assertTrue(hub.getStoredLightning(HIGH).isZero());
        assertAmount(30, hub.getStoredLightning(EXTREME));
        assertAmount(500, hub.getLocalUpgradeEnergy());
    }

    @Test
    void oldSharedLightningAndNewTiersRoundTripThroughTheRealHubWithoutDuplicatingEnergy() throws Exception {
        TestHub hub = new TestHub(20, 30, 40);
        Handler handler = handler(hub);
        assertEquals(60, handler.extract(Tier.HIGH_VOLTAGE, 60, false));
        assertAmount(30, hub.getStoredLightning());
        assertTrue(hub.getLegacyStoredLightning().isZero());

        CompoundTag saved = new CompoundTag();
        hub.saveAdditional(saved, null);
        TestHub restored = new TestHub(0, 0, 0);
        restored.loadAdditional(saved, null);

        assertTrue(restored.getStoredLightning(HIGH).isZero());
        assertAmount(30, restored.getStoredLightning(EXTREME));
        assertAmount(30, restored.getStoredLightningResource(EXTREME));
        assertAmount(30, restored.getStoredLightning());
        assertAmount(500, restored.getLocalUpgradeEnergy());
    }

    @Test
    void absentAe2ltAndAe2ClassesLeaveTheOptionalBridgeSafeToLoadAndCall() throws Exception {
        String bridgeName = AE2LightningOutputBridge.class.getName();
        ClassLoader parent = getClass().getClassLoader();
        ClassLoader withoutOptionalMods = new ClassLoader(parent) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("com.moakiee.ae2lt.") || name.startsWith("appeng.")) {
                    throw new ClassNotFoundException(name);
                }
                if (!name.equals(bridgeName) && !name.startsWith(bridgeName + "$")) {
                    return super.loadClass(name, resolve);
                }
                synchronized (getClassLoadingLock(name)) {
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) {
                        try (InputStream stream = parent.getResourceAsStream(name.replace('.', '/') + ".class")) {
                            if (stream == null) throw new ClassNotFoundException(name);
                            byte[] bytes = stream.readAllBytes();
                            loaded = defineClass(name, bytes, 0, bytes.length);
                        } catch (IOException exception) {
                            throw new ClassNotFoundException(name, exception);
                        }
                    }
                    if (resolve) resolveClass(loaded);
                    return loaded;
                }
            }
        };
        Class<?> bridge = Class.forName(bridgeName, true, withoutOptionalMods);

        assertEquals(false, bridge.getMethod("isAvailable").invoke(null));
        bridge.getMethod("register", RegisterCapabilitiesEvent.class, Block.class)
                .invoke(null, new Object[]{null, null});
        assertNull(bridge.getMethod("createHandler", CosmicMiningHubBlockEntity.class)
                .invoke(null, new Object[]{null}));
        assertEquals(false, bridge.getMethod("push", CosmicMiningHubBlockEntity.class)
                .invoke(null, new Object[]{null}));
        TestHub hub = new TestHub(20, 30, 40);
        assertAmount(90, hub.getStoredLightning());
        assertAmount(500, hub.getLocalUpgradeEnergy());
    }

    private static Handler handler(TestHub hub) throws Exception {
        Method factory = AE2LightningOutputBridge.class.getDeclaredMethod(
                "createHandler", CosmicMiningHubBlockEntity.class, Class.class);
        factory.setAccessible(true);
        return (Handler) factory.invoke(null, hub, Handler.class);
    }

    private static long transfer(TestHub hub, PlanetaryLightningResource resource,
                                 BiFunction<Long, Boolean, Long> receiver) throws Exception {
        Method transfer = Arrays.stream(AE2LightningOutputBridge.class.getDeclaredMethods())
                .filter(method -> method.getName().equals("transfer"))
                .findFirst().orElseThrow();
        transfer.setAccessible(true);
        Class<?> receiverType = transfer.getParameterTypes()[2];
        Object adapter = Proxy.newProxyInstance(receiverType.getClassLoader(), new Class<?>[]{receiverType},
                (proxy, method, args) -> receiver.apply((Long) args[0], (Boolean) args[1]));
        return (long) transfer.invoke(null, hub, resource, adapter);
    }

    private static void assertAmount(long expected, BigNumber actual) {
        assertEquals(0, BigNumber.valueOf(expected).compareTo(actual));
    }

    public enum Tier {
        HIGH_VOLTAGE,
        EXTREME_HIGH_VOLTAGE,
        UNSUPPORTED
    }

    public interface Handler {
        long getStored(Tier tier);
        long getCapacity(Tier tier);
        long insert(Tier tier, long amount, boolean simulate);
        long extract(Tier tier, long amount, boolean simulate);
        boolean canInsert(Tier tier);
        boolean canExtract(Tier tier);
        boolean isEmpty(Tier tier);
        boolean isFull(Tier tier);
    }

    private static final class TestHub extends CosmicMiningHubBlockEntity {
        private boolean active = true;

        private TestHub(long high, long extreme, long legacy) {
            super(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
            CompoundTag tag = new CompoundTag();
            tag.put("energy", BigNumber.valueOf(500).toTag());
            tag.put("gasGiantLightningBuffer", BigNumber.valueOf(legacy).toTag());
            CompoundTag tiers = new CompoundTag();
            tiers.put("high_voltage", BigNumber.valueOf(high).toTag());
            tiers.put("extreme_high_voltage", BigNumber.valueOf(extreme).toTag());
            tag.put("gasGiantLightningByTier", tiers);
            loadAdditional(tag, null);
        }

        @Override
        public boolean isActiveHub() {
            return active;
        }
    }
}
