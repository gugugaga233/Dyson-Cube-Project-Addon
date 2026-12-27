package com.gugugaga233.dysonbundle;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.neoforged.neoforgespi.ILaunchContext;
import net.neoforged.neoforgespi.locating.IDiscoveryPipeline;
import net.neoforged.neoforgespi.locating.IModFileCandidateLocator;
import net.neoforged.neoforgespi.locating.IncompatibleFileReporting;
import net.neoforged.neoforgespi.locating.ModFileDiscoveryAttributes;

/** Registers the bundled Dyson mod from the early service layer. */
public final class DysonBundleLocator implements IModFileCandidateLocator {
    @Override
    public void findCandidates(ILaunchContext context, IDiscoveryPipeline pipeline) {
        try (InputStream addon = DysonBundleLocator.class.getResourceAsStream("/META-INF/dyson-bundle/dyson.jar")) {
            if (addon == null) {
                throw new IllegalStateException("Missing bundled Dyson addon");
            }
            Path jar = Files.createTempFile("dyson-bundled-addon-", ".jar");
            jar.toFile().deleteOnExit();
            Files.copy(addon, jar, StandardCopyOption.REPLACE_EXISTING);
            pipeline.addPath(jar, ModFileDiscoveryAttributes.DEFAULT, IncompatibleFileReporting.WARN_ALWAYS);
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot extract the bundled Dyson addon", exception);
        }
    }
}
