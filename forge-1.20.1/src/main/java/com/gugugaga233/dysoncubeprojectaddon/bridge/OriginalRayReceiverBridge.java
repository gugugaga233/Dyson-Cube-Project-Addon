package com.gugugaga233.dysoncubeprojectaddon.bridge;

import net.minecraftforge.energy.IEnergyStorage;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

public interface OriginalRayReceiverBridge {
    IBigNumberEnergyStorage dcpAddon$getBigEnergyStorage();

    IFNEnergyStorage dcpAddon$getFluxEnergyStorage();

    IEnergyStorage dcpAddon$getForgeEnergyStorage();
}
