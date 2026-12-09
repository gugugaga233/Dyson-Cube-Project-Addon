package com.gugugaga233.dysoncubeprojectaddon;

import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.IBigNumberEnergyStorage;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

/** Resolves the same typed capability exposed by the independent Flux Forge addon. */
public final class DCPFluxCapabilities {
    public static final Capability<IBigNumberEnergyStorage> BIG_NUMBER_ENERGY =
            CapabilityManager.get(new CapabilityToken<>() { });

    private DCPFluxCapabilities() { }
}
