package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.api.storage.MEStorage;
import java.util.List;
import java.util.NavigableMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(targets = "appeng.me.storage.NetworkStorage", remap = false)
public interface NetworkStorageMountsAccessor {
    @Accessor("priorityInventory")
    NavigableMap<Integer, List<MEStorage>> dyson$getMountedInventory();
}
