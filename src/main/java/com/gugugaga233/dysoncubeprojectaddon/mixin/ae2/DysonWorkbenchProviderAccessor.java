package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.api.networking.IManagedGridNode;
import appeng.api.crafting.IPatternDetails;
import appeng.helpers.patternprovider.PatternProviderLogic;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import java.util.Set;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Pseudo
@Mixin(value = PatternProviderLogic.class, remap = false)
public interface DysonWorkbenchProviderAccessor {
    @Accessor("host")
    PatternProviderLogicHost dcpAddon$getHost();

    @Accessor("mainNode")
    IManagedGridNode dcpAddon$getNode();

    @Invoker("getActiveSides")
    Set<Direction> dcpAddon$getActiveSides();

    @Invoker("onPushPatternSuccess")
    void dcpAddon$onPushPatternSuccess(IPatternDetails pattern);
}
