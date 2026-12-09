package com.gugugaga233.dysoncubeprojectaddon.integration.botania;

import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.fml.ModList;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

public final class BotaniaManaBridge {
    private static final Direction[] DIRECTIONS = Direction.values();

    private BotaniaManaBridge() {
    }

    public static boolean available() {
        try {
            ModList mods = ModList.get();
            if (mods == null || !mods.isLoaded("botania")) return false;
            for (PoolApi api : ApiHolder.APIS) {
                if (api != null) return true;
            }
        } catch (RuntimeException | LinkageError exception) {
            return false;
        }
        return false;
    }

    public static BigNumber pushToAdjacentPools(Level level, BlockPos hubPos, BigNumber requested) {
        if (level == null || hubPos == null || level.isClientSide
                || requested == null || requested.signum() <= 0 || !available()) {
            return new BigNumber(0);
        }
        return ManaTransfer.push(requested, face -> {
            BlockPos targetPos = hubPos.relative(DIRECTIONS[face]);
            if (!level.hasChunkAt(targetPos)) return null;
            BlockEntity target = level.getBlockEntity(targetPos);
            for (PoolApi api : ApiHolder.APIS) {
                if (api == null) continue;
                ManaTransfer.Pool pool = api.bind(target);
                if (pool != null) return pool;
            }
            return null;
        });
    }

    static PoolApi resolvePoolApi(Class<?> poolType) {
        if (poolType == null || !poolType.isInterface()) return null;
        try {
            Method current = poolType.getMethod("getCurrentMana");
            Method maximum = poolType.getMethod("getMaxMana");
            Method receive = poolType.getMethod("receiveMana", int.class);
            if (current.getReturnType() != int.class || maximum.getReturnType() != int.class
                    || receive.getReturnType() != void.class) return null;
            return new PoolApi(poolType, current, maximum, receive);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            return null;
        }
    }

    private static PoolApi resolvePoolApi(String className) {
        try {
            return resolvePoolApi(Class.forName(className, false, BotaniaManaBridge.class.getClassLoader()));
        } catch (ClassNotFoundException | RuntimeException | LinkageError exception) {
            return null;
        }
    }

    private static final class ApiHolder {
        private static final PoolApi[] APIS = {
                resolvePoolApi("vazkii.botania.api.mana.ManaPool"),
                resolvePoolApi("velrondevs.botania.api.mana.ManaPool")
        };
    }

    record PoolApi(Class<?> poolType, Method current, Method maximum, Method receive) {
        ManaTransfer.Pool bind(Object candidate) {
            if (!poolType.isInstance(candidate)) return null;
            return new ManaTransfer.Pool() {
                @Override
                public int getCurrentMana() throws ReflectiveOperationException {
                    return (int) current.invoke(candidate);
                }

                @Override
                public int getMaxMana() throws ReflectiveOperationException {
                    return (int) maximum.invoke(candidate);
                }

                @Override
                public void receiveMana(int amount) throws ReflectiveOperationException {
                    receive.invoke(candidate, amount);
                }
            };
        }
    }
}
