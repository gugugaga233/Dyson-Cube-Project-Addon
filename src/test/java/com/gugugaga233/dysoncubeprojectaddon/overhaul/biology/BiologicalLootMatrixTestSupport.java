package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;

public final class BiologicalLootMatrixTestSupport {
    private BiologicalLootMatrixTestSupport() {
    }

    public static HolderLookup.Provider registries() {
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    public static CloseableResourceManager packs(Path... roots) {
        return new MultiPackResourceManager(PackType.SERVER_DATA, Arrays.stream(roots)
                .map(root -> new PathPackResources(new PackLocationInfo(root.toString(),
                        Component.literal("Biological matrix test"), PackSource.BUILT_IN, Optional.empty()), root))
                .map(net.minecraft.server.packs.PackResources.class::cast).toList());
    }

    public static void write(Path root, ResourceLocation entity, String json) throws IOException {
        Path file = root.resolve("data").resolve(entity.getNamespace())
                .resolve(BiologicalLootMatrices.DIRECTORY).resolve(entity.getPath() + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, json);
    }
}
