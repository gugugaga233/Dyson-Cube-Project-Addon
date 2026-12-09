package com.gugugaga233.dysoncubeprojectaddon.mixin.aelis;

import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAelisReservationCompat;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.appliedenhancements.storage.InfiniteStorageSupport", remap = false)
public abstract class InfiniteStorageSupportReservationMixin {
    @WrapMethod(method = "physicalAvailable", remap = false, require = 1)
    private static long dcpAddon$finiteAvailability(MEStorage storage, AEKey key, IActionSource source,
                                                   Operation<Long> original) {
        return DysonAelisReservationCompat.availability(() -> original.call(storage, key, source));
    }
}
