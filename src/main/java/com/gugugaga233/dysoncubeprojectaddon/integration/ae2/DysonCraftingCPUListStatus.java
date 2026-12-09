package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.menu.guisync.PacketWritable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.network.RegistryFriendlyByteBuf;

public record DysonCraftingCPUListStatus(Map<Integer, DysonCraftingCPUStatus> cpus) implements PacketWritable {
    public static final DysonCraftingCPUListStatus EMPTY = new DysonCraftingCPUListStatus(Map.of());
    public static final short SYNC_ID = 32000;
    private static final int MAX_ENTRIES = 32768;

    public DysonCraftingCPUListStatus {
        cpus = Collections.unmodifiableMap(new TreeMap<>(cpus));
        if (cpus.size() > MAX_ENTRIES || cpus.keySet().stream().anyMatch(serial -> serial <= 0)) {
            throw new IllegalArgumentException("Invalid Dyson CPU metadata list");
        }
    }

    public DysonCraftingCPUListStatus(RegistryFriendlyByteBuf buffer) {
        this(read(buffer));
    }

    public DysonCraftingCPUStatus get(int serial) {
        return cpus.getOrDefault(serial, DysonCraftingCPUStatus.NONE);
    }

    @Override
    public void writeToPacket(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(1);
        buffer.writeVarInt(cpus.size());
        for (var entry : cpus.entrySet()) {
            buffer.writeVarInt(entry.getKey());
            buffer.writeByte(entry.getValue().flags());
        }
    }

    private static Map<Integer, DysonCraftingCPUStatus> read(RegistryFriendlyByteBuf buffer) {
        if (buffer.readVarInt() != 1) {
            throw new IllegalArgumentException("Unsupported Dyson CPU metadata version");
        }
        int count = buffer.readVarInt();
        if (count < 0 || count > MAX_ENTRIES) {
            throw new IllegalArgumentException("Invalid Dyson CPU metadata count: " + count);
        }
        var cpus = new HashMap<Integer, DysonCraftingCPUStatus>();
        for (int index = 0; index < count; index++) {
            int serial = buffer.readVarInt();
            DysonCraftingCPUStatus status = DysonCraftingCPUStatus.fromFlags(buffer.readUnsignedByte());
            if (serial <= 0 || cpus.putIfAbsent(serial, status) != null) {
                throw new IllegalArgumentException("Invalid or duplicate Dyson CPU serial: " + serial);
            }
        }
        return cpus;
    }
}
