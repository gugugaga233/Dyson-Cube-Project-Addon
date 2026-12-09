package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.api.storage.MEStorage;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.AE2ExactAmountStorageView;
import java.util.List;
import java.util.NavigableMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = "appeng.me.storage.NetworkStorage", remap = false)
public abstract class NetworkStorageExactAmountViewMixin implements AE2ExactAmountStorageView {
    @Shadow
    @Final
    private NavigableMap<Integer, List<MEStorage>> priorityInventory;

    @Override
    public List<MEStorage> dcpAddon$amountStorages() {
        return priorityInventory.values().stream().flatMap(List::stream).toList();
    }
}
