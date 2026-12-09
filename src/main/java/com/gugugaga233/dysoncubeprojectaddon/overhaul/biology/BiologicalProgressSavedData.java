package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class BiologicalProgressSavedData extends SavedData {
    private static final String ID = "dyson_biological_progress";
    private static final String PLAYERS = "players";

    private final Map<UUID, Progress> players = new HashMap<>();

    public static BiologicalProgressSavedData get(Level level) {
        if (level == null || level.getServer() == null) return null;
        ServerLevel overworld = level.getServer().getLevel(Level.OVERWORLD);
        if (overworld == null) return null;
        return overworld.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(BiologicalProgressSavedData::new,
                        (tag, provider) -> load(provider, tag)), ID);
    }

    public BigNumber captured(UUID owner) {
        Progress progress = players.get(owner);
        return progress == null ? new BigNumber(0) : progress.captured.deepCopy();
    }

    public BigNumber processed(UUID owner) {
        Progress progress = players.get(owner);
        return progress == null ? new BigNumber(0) : progress.processed.deepCopy();
    }

    public boolean isUnlocked(UUID owner) {
        return owner != null && BiologicalUpgradeMath.unlocked(captured(owner), processed(owner));
    }

    public void recordCapture(UUID owner, BigNumber amount) {
        record(owner, amount, true);
    }

    public void recordProcessing(UUID owner, BigNumber amount) {
        record(owner, amount, false);
    }

    public void mergeLegacyProgress(UUID owner, BigNumber captured, BigNumber processed) {
        if (owner == null) return;
        Progress progress = players.computeIfAbsent(owner, ignored -> new Progress());
        boolean changed = false;
        if (captured != null && captured.signum() >= 0 && captured.compareTo(progress.captured) > 0) {
            progress.captured = captured.deepCopy();
            changed = true;
        }
        if (processed != null && processed.signum() >= 0 && processed.compareTo(progress.processed) > 0) {
            progress.processed = processed.deepCopy();
            changed = true;
        }
        if (changed) setDirty();
    }

    private void record(UUID owner, BigNumber amount, boolean capture) {
        if (owner == null || amount == null || amount.signum() <= 0) return;
        Progress progress = players.computeIfAbsent(owner, ignored -> new Progress());
        (capture ? progress.captured : progress.processed).add(amount.deepCopy());
        setDirty();
    }

    public static BiologicalProgressSavedData load(HolderLookup.Provider provider, CompoundTag tag) {
        BiologicalProgressSavedData data = new BiologicalProgressSavedData();
        CompoundTag savedPlayers = tag.getCompound(PLAYERS);
        for (String encodedOwner : savedPlayers.getAllKeys()) {
            UUID owner;
            try {
                owner = UUID.fromString(encodedOwner);
            } catch (IllegalArgumentException ignored) {
                continue;
            }
            CompoundTag savedProgress = savedPlayers.getCompound(encodedOwner);
            data.players.put(owner, new Progress(
                    readCount(savedProgress, "captured"), readCount(savedProgress, "processed")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        CompoundTag savedPlayers = new CompoundTag();
        players.forEach((owner, progress) -> {
            CompoundTag savedProgress = new CompoundTag();
            savedProgress.put("captured", progress.captured.toTag());
            savedProgress.put("processed", progress.processed.toTag());
            savedPlayers.put(owner.toString(), savedProgress);
        });
        tag.put(PLAYERS, savedPlayers);
        return tag;
    }

    private static BigNumber readCount(CompoundTag tag, String key) {
        BigNumber count = BigNumberNbt.read(tag, key, new BigNumber(0));
        return count.signum() < 0 ? new BigNumber(0) : count;
    }

    private static final class Progress {
        private BigNumber captured;
        private BigNumber processed;

        private Progress() {
            this(new BigNumber(0), new BigNumber(0));
        }

        private Progress(BigNumber captured, BigNumber processed) {
            this.captured = captured;
            this.processed = processed;
        }
    }
}
