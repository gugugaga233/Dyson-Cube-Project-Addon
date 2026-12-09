package com.gugugaga233.dysoncubeprojectaddon.mixin.aelis;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAelisReservationCompat;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.function.Supplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.appliedenhancements.runtime.ManualCraftingInventoryLock$Reservation", remap = false)
public abstract class ManualCraftingReservationSubmitMixin {
    @WrapMethod(method = "submit", remap = false, require = 1)
    private Object dcpAddon$finiteSubmission(Supplier<?> action, Operation<Object> original) {
        return DysonAelisReservationCompat.submission(() -> original.call(action));
    }
}
