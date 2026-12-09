package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.menu.me.common.MEStorageMenu;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.AE2ExactAmountSync;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAETerminalMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "appeng.menu.me.common.MEStorageMenu", remap = false)
public abstract class MEStorageMenuExactAmountMixin {
    @Unique
    private String dcpAddon$exactAmountSignature;

    @Inject(method = "broadcastChanges", at = @At("TAIL"), remap = false, require = 1)
    private void dcpAddon$synchronizeAmounts(CallbackInfo callback) {
        MEStorageMenu menu = (MEStorageMenu) (Object) this;
        if (!(menu instanceof DysonAETerminalMenu) && menu.getPlayer().tickCount % 10 == 0) {
            dcpAddon$exactAmountSignature = AE2ExactAmountSync.synchronize(
                    menu, dcpAddon$exactAmountSignature);
        }
    }
}
