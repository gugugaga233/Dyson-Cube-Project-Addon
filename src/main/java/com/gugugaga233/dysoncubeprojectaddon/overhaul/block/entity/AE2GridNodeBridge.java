package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import net.minecraft.nbt.CompoundTag;

public interface AE2GridNodeBridge {
    Object capability();

    CompoundTag save();

    void load(CompoundTag tag);

    void onLoad();

    void onChunkUnloaded();

    void setRemoved();

    void clearRemoved();

    void refreshStorage();
}
