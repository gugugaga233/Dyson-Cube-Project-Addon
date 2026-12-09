package com.gugugaga233.dysoncubeprojectaddon.world;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

public final class HubOwnershipSavedData extends SavedData {
    private static final String ID = "dyson_hub_ownership_addon";
    private static final String ACTIVE_HUBS = "activeHubs";
    private static final String ACTIVE_HUB_LOCATIONS = "activeHubLocations";

    private final Map<String, GlobalPos> activeHubPositions = new HashMap<>();
    private final Map<String, Long> legacyHubPositions = new HashMap<>();

    public static HubOwnershipSavedData get(Level level) {
        if (level == null || level.getServer() == null) return null;
        ServerLevel overworld = level.getServer().getLevel(Level.OVERWORLD);
        if (overworld == null) return null;
        return overworld.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(HubOwnershipSavedData::new,
                        (compoundTag, provider) -> HubOwnershipSavedData.load(provider, compoundTag)), ID);
    }

    public static HubOwnershipSavedData getExisting(Level level) {
        if (level == null || level.getServer() == null) return null;
        ServerLevel overworld = level.getServer().getLevel(Level.OVERWORLD);
        if (overworld == null) return null;
        return overworld.getDataStorage().get(
                new SavedData.Factory<>(HubOwnershipSavedData::new,
                        (compoundTag, provider) -> HubOwnershipSavedData.load(provider, compoundTag)), ID);
    }

    public boolean claim(String hubType, UUID owner, ResourceKey<Level> dimension, BlockPos position) {
        if (hubType == null || owner == null || dimension == null || position == null) return false;
        String key = key(hubType, owner);
        GlobalPos requested = GlobalPos.of(dimension, position);
        GlobalPos activePosition = activeHubPositions.get(key);
        if (activePosition == null) {
            Long legacyPosition = legacyHubPositions.get(key);
            if (legacyPosition != null && legacyPosition != position.asLong()) return false;
            legacyHubPositions.remove(key);
            activeHubPositions.put(key, requested);
            setDirty();
            return true;
        }
        return activePosition.equals(requested);
    }

    public boolean isActive(String hubType, UUID owner, ResourceKey<Level> dimension, BlockPos position) {
        if (hubType == null || owner == null || dimension == null || position == null) return false;
        return GlobalPos.of(dimension, position).equals(activeHubPositions.get(key(hubType, owner)));
    }

    public boolean releaseIfKnownMissing(String hubType, UUID owner, Predicate<GlobalPos> knownMissing) {
        if (hubType == null || owner == null || knownMissing == null) return false;
        String key = key(hubType, owner);
        GlobalPos activePosition = activeHubPositions.get(key);
        if (activePosition == null || !knownMissing.test(activePosition)) return false;
        activeHubPositions.remove(key);
        setDirty();
        return true;
    }

    public void release(String hubType, UUID owner, ResourceKey<Level> dimension, BlockPos position) {
        if (hubType == null || owner == null || dimension == null || position == null) return;
        String key = key(hubType, owner);
        if (GlobalPos.of(dimension, position).equals(activeHubPositions.get(key))) {
            activeHubPositions.remove(key);
            setDirty();
        } else if (!activeHubPositions.containsKey(key)
                && legacyHubPositions.getOrDefault(key, Long.MIN_VALUE) == position.asLong()) {
            legacyHubPositions.remove(key);
            setDirty();
        }
    }

    public static HubOwnershipSavedData load(HolderLookup.Provider provider, CompoundTag tag) {
        HubOwnershipSavedData data = new HubOwnershipSavedData();
        CompoundTag activeHubs = tag.getCompound(ACTIVE_HUBS);
        for (String key : activeHubs.getAllKeys()) {
            if (activeHubs.contains(key, Tag.TAG_LONG)) {
                data.legacyHubPositions.put(key, activeHubs.getLong(key));
            }
        }
        CompoundTag activeLocations = tag.getCompound(ACTIVE_HUB_LOCATIONS);
        for (String key : activeLocations.getAllKeys()) {
            CompoundTag location = activeLocations.getCompound(key);
            if (!location.contains("dimension", Tag.TAG_STRING)
                    || !location.contains("position", Tag.TAG_LONG)) continue;
            ResourceLocation dimension = ResourceLocation.tryParse(location.getString("dimension"));
            if (dimension == null) continue;
            data.activeHubPositions.put(key, GlobalPos.of(
                    ResourceKey.create(Registries.DIMENSION, dimension),
                    BlockPos.of(location.getLong("position"))));
            data.legacyHubPositions.remove(key);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        CompoundTag activeHubs = new CompoundTag();
        legacyHubPositions.forEach(activeHubs::putLong);
        tag.put(ACTIVE_HUBS, activeHubs);
        CompoundTag activeLocations = new CompoundTag();
        activeHubPositions.forEach((key, position) -> {
            CompoundTag location = new CompoundTag();
            location.putString("dimension", position.dimension().location().toString());
            location.putLong("position", position.pos().asLong());
            activeLocations.put(key, location);
        });
        tag.put(ACTIVE_HUB_LOCATIONS, activeLocations);
        return tag;
    }

    private static String key(String hubType, UUID owner) {
        return hubType + "|" + owner;
    }
}
