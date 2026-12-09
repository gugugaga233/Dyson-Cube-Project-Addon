package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.crafting.ICraftingCPU;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.menu.guisync.PacketWritable;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;

public record DysonCpuListFlags(Map<Integer, Integer> entries) implements PacketWritable {
    public static final int CRAFTING = 1;
    public static final int PARALLEL = 2;
    public static final int SYNC_ID = 32000;
    public static final DysonCpuListFlags EMPTY = new DysonCpuListFlags(Map.of());
    private static final int MAX_ENTRIES = 32768;
    private static final int MASK = CRAFTING | PARALLEL;

    public DysonCpuListFlags {
        entries = Map.copyOf(entries);
    }

    public DysonCpuListFlags(FriendlyByteBuf buffer) {
        this(read(buffer));
    }

    public int get(int serial) {
        return entries.getOrDefault(serial, 0);
    }

    public static int forCpu(ICraftingCPU cpu) {
        if (!(cpu instanceof CraftingCPUCluster cluster) || cluster.isDestroyed()) return 0;
        int flags = 0;
        var members = cluster.getBlockEntities();
        while (members.hasNext() && flags != MASK) {
            var unit = members.next();
            if (unit.isRemoved() || unit.getCluster() != cluster) continue;
            var state = unit.getBlockState();
            if (DysonCraftingUnitBlock.isSymbolicCraftingUnit(state)) flags |= CRAFTING;
            if (DysonCraftingUnitBlock.isSymbolicParallelUnit(state)) flags |= PARALLEL;
        }
        return flags;
    }

    @Override
    public void writeToPacket(FriendlyByteBuf buffer) {
        buffer.writeVarInt(entries.size());
        entries.forEach((serial, flags) -> {
            buffer.writeVarInt(serial);
            buffer.writeByte(flags);
        });
    }

    private static Map<Integer, Integer> read(FriendlyByteBuf buffer) {
        int size = buffer.readVarInt();
        if (size < 0 || size > MAX_ENTRIES) throw new IllegalArgumentException("Invalid Dyson CPU list size");
        Map<Integer, Integer> result = new HashMap<>();
        for (int index = 0; index < size; index++) {
            int serial = buffer.readVarInt();
            int flags = buffer.readUnsignedByte();
            if (serial < 0 || flags == 0 || (flags & ~MASK) != 0 || result.putIfAbsent(serial, flags) != null) {
                throw new IllegalArgumentException("Invalid Dyson CPU flags");
            }
        }
        return result;
    }

    public interface View {
        int dcpAddon$getCpuFlags(int serial);
    }
}
