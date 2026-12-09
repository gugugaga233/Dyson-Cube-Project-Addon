package com.gugugaga233.dysoncubeprojectaddon.mixin.client;

import com.buuz135.dysoncubeproject.block.tile.EMRailEjectorBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.client.gui.DysonProgressGuiAddon;
import com.gugugaga233.dysoncubeprojectaddon.client.gui.DCPScreenAddonPolicy;
import com.gugugaga233.dysoncubeprojectaddon.client.gui.SubscribeDysonGuiAddon;
import com.gugugaga233.dysoncubeprojectaddon.client.gui.UnsubscribeDysonGuiAddon;
import com.hrznstudio.titanium.api.IFactory;
import com.hrznstudio.titanium.api.client.IScreenAddon;
import java.util.List;
import java.util.function.Supplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EMRailEjectorBlockEntity.class)
public abstract class EMRailEjectorScreenMixin {
    @Inject(method = "getScreenAddons", at = @At("RETURN"), cancellable = true)
    private void dcpAddon$screenAddons(
            CallbackInfoReturnable<List<IFactory<? extends IScreenAddon>>> cir) {
        EMRailEjectorBlockEntity self = (EMRailEjectorBlockEntity) (Object) this;
        dcpAddon$replaceScreenAddons(cir, self::getDysonSphereId);
    }

    @Unique
    private static void dcpAddon$replaceScreenAddons(
            CallbackInfoReturnable<List<IFactory<? extends IScreenAddon>>> cir,
            Supplier<String> dysonSphereId) {
        List<IFactory<? extends IScreenAddon>> addons = DCPScreenAddonPolicy.replaceOriginalAddons(
                cir.getReturnValue());
        addons.add(() -> new DysonProgressGuiAddon(dysonSphereId.get(),
                DysonProgressGuiAddon.STATUS_POS_X, DysonProgressGuiAddon.STATUS_POS_Y));
        addons.add(() -> new SubscribeDysonGuiAddon(dysonSphereId.get(), 9, 84));
        addons.add(() -> new UnsubscribeDysonGuiAddon(27, 84));
        cir.setReturnValue(addons);
    }
}
