package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

public final class BiologicalJointStructure {
    private BiologicalJointStructure() { }

    private static final int MAX_DISCOVERY_CHUNK_RADIUS = 8;
    private static final int MAX_DISCOVERY_BLOCK_RADIUS = 128;

    public static List<BlockPos> loadedPositions(ServerLevel level, BlockPos controller) {
        if (level == null || controller == null) return List.of();
        List<BlockPos> positions = new ArrayList<>();
        int chunkX = controller.getX() >> 4;
        int chunkZ = controller.getZ() >> 4;
        for (int x = chunkX - MAX_DISCOVERY_CHUNK_RADIUS; x <= chunkX + MAX_DISCOVERY_CHUNK_RADIUS; x++) {
            for (int z = chunkZ - MAX_DISCOVERY_CHUNK_RADIUS; z <= chunkZ + MAX_DISCOVERY_CHUNK_RADIUS; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (BlockEntity entity : List.copyOf(chunk.getBlockEntities().values())) {
                    BlockPos pos = entity.getBlockPos();
                    if (!entity.isRemoved()
                            && controller.distSqr(pos) <= (long) MAX_DISCOVERY_BLOCK_RADIUS * MAX_DISCOVERY_BLOCK_RADIUS) {
                        positions.add(pos.immutable());
                    }
                }
            }
        }
        positions.sort(Comparator.comparingDouble((BlockPos pos) -> controller.distSqr(pos))
                .thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getY)
                .thenComparingInt(BlockPos::getZ));
        return List.copyOf(positions);
    }

    public static BlockPos nextCandidate(List<BlockPos> candidates, BlockPos current) {
        if (candidates == null || candidates.isEmpty()) return null;
        if (current == null) return candidates.getFirst();
        int currentIndex = candidates.indexOf(current);
        return candidates.get((currentIndex + 1 + candidates.size()) % candidates.size());
    }
}
