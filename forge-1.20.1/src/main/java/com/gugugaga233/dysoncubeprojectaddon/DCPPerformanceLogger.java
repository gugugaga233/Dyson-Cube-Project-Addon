package com.gugugaga233.dysoncubeprojectaddon;

import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

public final class DCPPerformanceLogger {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SAMPLE_INTERVAL_TICKS = 100L;
    private static long sampleStartNanos;
    private static long sampleTick = -1L;

    private DCPPerformanceLogger() {
    }

    public static void begin(ServerLevel level) {
        if (!DCPConfig.VMP_PERFORMANCE_LOGGING.get()
                || !ModList.get().isLoaded("vmp")
                || level.getGameTime() % SAMPLE_INTERVAL_TICKS != 0L) {
            return;
        }
        sampleTick = level.getGameTime();
        sampleStartNanos = System.nanoTime();
    }

    public static void end(ServerLevel level, int sphereCount) {
        if (sampleTick != level.getGameTime()) return;
        long elapsedMicros = (System.nanoTime() - sampleStartNanos) / 1_000L;
        LOGGER.info("[VMP] Dyson tick sample: {} us, managed spheres={}, cosmic-heart-complete={}",
                elapsedMicros, sphereCount, DysonSphereStatus.isComplete(level));
        sampleTick = -1L;
    }

    private static final class DysonSphereStatus {
        private static boolean isComplete(ServerLevel level) {
            return com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData
                    .get(level).isCosmicHeartComplete();
        }
    }
}
