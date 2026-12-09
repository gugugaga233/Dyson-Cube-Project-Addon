package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

public record AE2StorageCellTarget(String dimension, long position, int slot,
                                   String itemId, String identity) {
    public AE2StorageCellTarget {
        BlockPos pos = BlockPos.of(position);
        if (dimension == null || itemId == null || ResourceLocation.tryParse(dimension) == null
                || ResourceLocation.tryParse(itemId) == null || slot < 0 || slot > 4095
                || Math.abs((long) pos.getX()) > 30_000_000
                || Math.abs((long) pos.getZ()) > 30_000_000
                || pos.getY() < -2048 || pos.getY() > 2048 || identity == null) {
            throw new IllegalArgumentException("Invalid storage cell target");
        }
        if (!identity.isEmpty()) UUID.fromString(identity);
    }

    public String encode() {
        return dimension + "@" + position + "@" + slot + "@" + itemId + "@" + identity;
    }

    public static AE2StorageCellTarget decode(String encoded) {
        if (encoded == null || encoded.isEmpty() || encoded.length() > 1024) return null;
        String[] parts = encoded.split("@", -1);
        if (parts.length != 5) return null;
        try {
            return new AE2StorageCellTarget(parts[0], Long.parseLong(parts[1]),
                    Integer.parseInt(parts[2]), parts[3], parts[4]);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
