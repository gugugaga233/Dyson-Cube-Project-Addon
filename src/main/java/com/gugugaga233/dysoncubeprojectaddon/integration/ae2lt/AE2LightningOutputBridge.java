package com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class AE2LightningOutputBridge {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String CAPABILITIES_CLASS = "com.moakiee.ae2lt.api.AE2LTCapabilities";
    private static final String HANDLER_CLASS = "com.moakiee.ae2lt.api.lightning.ILightningEnergyHandler";
    private static final String TIER_CLASS = "com.moakiee.ae2lt.api.lightning.LightningTier";
    private static final String LIGHTNING_API_CLASS = "com.moakiee.ae2lt.api.lightning.LightningApi";
    private static final String ACTION_HOST_CLASS = "appeng.api.networking.security.IActionHost";

    private static volatile boolean discoveryComplete;
    private static volatile boolean available;
    private static Object lightningCapability;
    private static Class<?> handlerType;
    private static Object highVoltage;
    private static Object extremeHighVoltage;
    private static Method insertMethod;
    private static Class<?> actionHostType;
    private static Method lightningHandlerForHostMethod;

    private AE2LightningOutputBridge() {
    }

    public static boolean isAvailable() {
        discover();
        return available;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void register(RegisterCapabilitiesEvent event, Block legacyEnergyPort) {
        discover();
        if (!available) return;
        event.registerBlock((BlockCapability) lightningCapability,
                (level, pos, state, blockEntity, side) -> blockEntity instanceof CosmicMiningHubBlockEntity hub
                        ? hub.getLightningCapabilityHandler() : null,
                OverhaulContent.getCosmicMiningHubBlock());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static boolean push(CosmicMiningHubBlockEntity hub) {
        discover();
        if (!available || hub == null || hub.isRemoved() || !hub.isActiveHub()
                || hub.getLevel() == null || hub.getLevel().isClientSide) {
            return false;
        }

        Level level = hub.getLevel();
        boolean transferred = false;
        for (Direction direction : Direction.values()) {
            BlockPos targetPos = hub.getBlockPos().relative(direction);
            if (!level.hasChunkAt(targetPos)) continue;
            BlockEntity targetEntity = level.getBlockEntity(targetPos);
            if (targetEntity instanceof CosmicMiningHubBlockEntity) continue;
            Object handler = level.getCapability((BlockCapability) lightningCapability, targetPos,
                    level.getBlockState(targetPos), targetEntity, direction.getOpposite());
            if (handler == null) handler = lightningHandlerForHost(targetEntity);
            if (handler == null) continue;
            Object targetHandler = handler;
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                Object tier = tierFor(resource);
                long committed = transfer(hub, resource,
                        (amount, simulate) -> insert(targetHandler, tier, amount, simulate));
                if (committed > 0) transferred = true;
            }
        }
        return transferred;
    }

    static long transfer(CosmicMiningHubBlockEntity hub, PlanetaryLightningResource resource,
                         LightningReceiver receiver) {
        if (hub.isRemoved() || !hub.isActiveHub() || resource == null) return 0L;
        long offered = quoteLong(hub.getStoredLightning(resource));
        if (offered <= 0) return 0L;
        long accepted = Math.max(0L, Math.min(offered, receiver.insert(offered, true)));
        if (accepted <= 0) return 0L;
        long extracted = quoteLong(hub.extractLightning(resource, BigNumber.valueOf(accepted), false));
        if (extracted <= 0) return 0L;
        long committed;
        try {
            committed = Math.max(0L, Math.min(extracted, receiver.insert(extracted, false)));
        } catch (RuntimeException exception) {
            committed = 0L;
        }
        if (committed < extracted) hub.refundLightning(resource, extracted - committed);
        return committed;
    }

    @FunctionalInterface
    interface LightningReceiver {
        long insert(long amount, boolean simulate);
    }

    public static Object createHandler(CosmicMiningHubBlockEntity hub) {
        discover();
        if (!available || hub == null) return null;
        return createHandler(hub, handlerType);
    }

    static Object createHandler(CosmicMiningHubBlockEntity hub, Class<?> outputHandlerType) {
        return Proxy.newProxyInstance(outputHandlerType.getClassLoader(), new Class<?>[]{outputHandlerType},
                (proxy, method, args) -> invokeHandler(hub, proxy, method, args));
    }

    private static Object invokeHandler(CosmicMiningHubBlockEntity hub, Object proxy,
                                       Method method, Object[] args) {
        String name = method.getName();
        if (name.equals("insert")) return 0L;
        PlanetaryLightningResource resource = args == null || args.length == 0
                ? null : PlanetaryLightningResource.fromApiTier(args[0]);
        boolean active = resource != null && !hub.isRemoved() && hub.isActiveHub();
        if (name.equals("extract")) {
            if (!active || args.length != 3) return 0L;
            return quoteLong(hub.extractLightning(resource,
                    BigNumber.valueOf(((Number) args[1]).longValue()), (Boolean) args[2]));
        }
        if (name.equals("getStored")) {
            return active ? quoteLong(hub.getStoredLightning(resource)) : 0L;
        }
        if (name.equals("getCapacity")) return active ? Long.MAX_VALUE : 0L;
        if (name.equals("canInsert")) return false;
        if (name.equals("canExtract")) return active;
        if (name.equals("isEmpty")) {
            return !active || hub.getStoredLightning(resource).signum() <= 0;
        }
        if (name.equals("isFull")) {
            return active && quoteLong(hub.getStoredLightning(resource)) == Long.MAX_VALUE;
        }
        if (name.equals("toString")) return "Dyson Planetary Lightning Output";
        if (name.equals("hashCode")) return System.identityHashCode(proxy);
        if (name.equals("equals")) return proxy == (args == null ? null : args[0]);
        return method.getDefaultValue();
    }

    private static long quoteLong(BigNumber value) {
        if (value == null || value.signum() <= 0) return 0L;
        return value.compareTo(BigNumber.valueOf(Long.MAX_VALUE)) >= 0
                ? Long.MAX_VALUE : Math.max(0L, value.getEnergyStoredLong());
    }

    private static long insert(Object handler, Object tier, long amount, boolean simulate) {
        try {
            return ((Number) insertMethod.invoke(handler, tier, amount, simulate)).longValue();
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return 0L;
        }
    }

    private static Object lightningHandlerForHost(BlockEntity blockEntity) {
        if (blockEntity == null || !actionHostType.isInstance(blockEntity)) return null;
        try {
            return lightningHandlerForHostMethod.invoke(null, blockEntity);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return null;
        }
    }

    private static Object tierFor(PlanetaryLightningResource resource) {
        return resource == PlanetaryLightningResource.EXTREME_HIGH_VOLTAGE
                ? extremeHighVoltage : highVoltage;
    }

    private static void discover() {
        if (discoveryComplete) return;
        synchronized (AE2LightningOutputBridge.class) {
            if (discoveryComplete) return;
            try {
                Class<?> capabilitiesClass = Class.forName(CAPABILITIES_CLASS);
                Field capabilityField = capabilitiesClass.getField("LIGHTNING_ENERGY_BLOCK");
                lightningCapability = capabilityField.get(null);
                handlerType = Class.forName(HANDLER_CLASS);
                Class<?> tierType = Class.forName(TIER_CLASS);
                highVoltage = Enum.valueOf((Class<? extends Enum>) tierType, "HIGH_VOLTAGE");
                extremeHighVoltage = Enum.valueOf((Class<? extends Enum>) tierType, "EXTREME_HIGH_VOLTAGE");
                insertMethod = handlerType.getMethod("insert", tierType, long.class, boolean.class);
                actionHostType = Class.forName(ACTION_HOST_CLASS);
                Class<?> lightningApi = Class.forName(LIGHTNING_API_CLASS);
                lightningHandlerForHostMethod = lightningApi.getMethod("forHost", actionHostType);
                available = true;
            } catch (ReflectiveOperationException | LinkageError exception) {
                available = false;
                LOGGER.info("AE2 Lightning Technology bridge unavailable; high-voltage output disabled.");
            } finally {
                discoveryComplete = true;
            }
        }
    }
}
