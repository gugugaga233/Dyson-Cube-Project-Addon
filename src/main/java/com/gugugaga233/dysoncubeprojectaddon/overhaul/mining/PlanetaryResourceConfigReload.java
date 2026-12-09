package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;

public final class PlanetaryResourceConfigReload {
    private static final Set<IEventBus> REGISTERED_BUSES = Collections.newSetFromMap(new WeakHashMap<>());

    private PlanetaryResourceConfigReload() {
    }

    public static void registerOptionalListeners() {
        ModList.get().getModContainerById("mekanism").ifPresent(PlanetaryResourceConfigReload::register);
    }

    private static synchronized void register(ModContainer container) {
        IEventBus eventBus = container.getEventBus();
        if (eventBus == null || REGISTERED_BUSES.contains(eventBus)) return;
        eventBus.addListener(EventPriority.LOWEST, PlanetaryResourceConfigReload::onConfigChanged);
        REGISTERED_BUSES.add(eventBus);
    }

    private static void onConfigChanged(ModConfigEvent event) {
        if (!(event instanceof ModConfigEvent.Loading || event instanceof ModConfigEvent.Reloading
                || event instanceof ModConfigEvent.Unloading)) return;
        ModConfig config = event.getConfig();
        if (!config.getModId().equals("mekanism") || config.getType() != ModConfig.Type.SERVER) return;
        try {
            Path fileName = Path.of(config.getFileName().replace('\\', '/')).normalize();
            if (fileName.equals(Path.of("Mekanism", "world.toml"))) {
                PlanetaryResource.invalidateRuntimeCaches();
            }
        } catch (InvalidPathException ignored) {
        }
    }
}
