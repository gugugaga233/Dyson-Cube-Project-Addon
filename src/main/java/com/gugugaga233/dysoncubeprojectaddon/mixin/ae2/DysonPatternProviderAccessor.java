package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEKey;
import appeng.helpers.patternprovider.PatternProviderLogic;
import java.util.List;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(value = PatternProviderLogic.class, remap = false)
public interface DysonPatternProviderAccessor {
    @Accessor("patterns")
    List<IPatternDetails> dcpAddon$getPatterns();

    @Accessor("patternInputs")
    Set<AEKey> dcpAddon$getPatternInputs();
}
