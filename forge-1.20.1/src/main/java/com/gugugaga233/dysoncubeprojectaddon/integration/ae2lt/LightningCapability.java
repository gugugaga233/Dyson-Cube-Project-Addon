package com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightning;
import com.mojang.logging.LogUtils;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fml.ModList;

public final class LightningCapability {
    private LightningCapability() {
    }

    public static boolean available() {
        var mods = ModList.get();
        return mods != null && mods.isLoaded("ae2lt") && OptionalApi.BRIDGE != null;
    }

    public static void push(CosmicMiningHubBlockEntity hub) {
        if (!available() || !hub.isActiveHub() || hub.getLevel() == null) return;
        var level = hub.getLevel();
        Bridge bridge = OptionalApi.BRIDGE;
        for (Direction direction : Direction.values()) {
            var position = hub.getBlockPos().relative(direction);
            if (!level.hasChunkAt(position)) continue;
            var neighbor = level.getBlockEntity(position);
            if (neighbor == null || neighbor instanceof CosmicMiningHubBlockEntity) continue;
            Object receiver = neighbor.getCapability(bridge.capability(), direction.getOpposite()).orElse(null);
            if (receiver == null) continue;
            for (PlanetaryLightning.Tier tier : PlanetaryLightning.Tier.values()) {
                try {
                    hub.lightningInventory().export(tier, Long.MAX_VALUE,
                            (count, simulate) -> bridge.insert(receiver, tier, count, simulate));
                } catch (RuntimeException failure) {
                    LogUtils.getLogger().warn("Lightning output failed for {} at {}", tier.id(), position, failure);
                }
            }
        }
    }

    private static final class OptionalApi {
        static final Bridge BRIDGE = Bridge.resolve();
    }

    private record Bridge(Capability<?> capability, Method insertMethod, Map<PlanetaryLightning.Tier, Object> tiers) {
        static Bridge resolve() {
            try {
                String api = "com.moakiee.ae2lt.api.";
                Class<?> capabilities = Class.forName(api + "AE2LTCapabilities");
                Class<?> handler = Class.forName(api + "lightning.ILightningEnergyHandler");
                Class<?> tierType = Class.forName(api + "lightning.LightningTier");
                var tiers = new EnumMap<PlanetaryLightning.Tier, Object>(PlanetaryLightning.Tier.class);
                for (PlanetaryLightning.Tier tier : PlanetaryLightning.Tier.values()) {
                    tiers.put(tier, tierType.getField(tier.name()).get(null));
                }
                return new Bridge((Capability<?>) capabilities.getField("LIGHTNING_ENERGY_BLOCK").get(null),
                        handler.getMethod("insert", tierType, long.class, boolean.class), Map.copyOf(tiers));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                LogUtils.getLogger().warn("Cannot resolve Forge AE2 Lightning Tech capabilities", failure);
                return null;
            }
        }

        long insert(Object receiver, PlanetaryLightning.Tier tier, long amount, boolean simulate) {
            try {
                return (Long) insertMethod.invoke(receiver, tiers.get(tier), amount, simulate);
            } catch (IllegalAccessException | InvocationTargetException failure) {
                throw new IllegalStateException("AE2 Lightning Tech receiver failed", failure);
            }
        }
    }
}
