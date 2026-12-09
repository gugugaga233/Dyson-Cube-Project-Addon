package com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

@Isolated("Temporarily replaces the optional native lightning key cache")
class AE2LightningResourceKeysTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void recognizesOnlyTheTwoTrustedNativeKeysIncludingTheirTypeAndIdentity() {
        try (var scope = AE2LightningTestSupport.install()) {
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                AEKey key = AE2LightningResourceKeys.key(resource);
                assertSame(AE2LightningTestSupport.key(resource), key);
                assertEquals(ResourceLocation.parse("ae2lt:lightning"), key.getType().getId());
                assertEquals(resource.id(), key.getId());
                assertSame(resource, AE2LightningResourceKeys.resource(key));
                assertSame(resource, AE2LightningResourceKeys.resource(resource.id()));
                assertNull(AE2LightningResourceKeys.resource(AE2LightningTestSupport.impostor(resource)));
                assertNull(AE2LightningResourceKeys.resource(AE2LightningTestSupport.wrongType(resource)));
            }
            assertNull(AE2LightningResourceKeys.resource(AEItemKey.of(Items.STONE)));
            assertNull(AE2LightningResourceKeys.resource(ResourceLocation.parse("other:high_voltage_lightning")));
            assertNull(AE2LightningResourceKeys.key(null));
            assertNull(AE2LightningResourceKeys.resource((AEKey) null));
        }
    }

    @Test
    void missingOptionalModLeavesIdsRecognizableWithoutMaterializingAnyKey() throws Exception {
        ClassLoader parent = getClass().getClassLoader();
        String helper = AE2LightningResourceKeys.class.getName();
        ClassLoader withoutMod = new ClassLoader(parent) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("com.moakiee.ae2lt.")) throw new ClassNotFoundException(name);
                if (!name.equals(helper)) return super.loadClass(name, resolve);
                synchronized (getClassLoadingLock(name)) {
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) {
                        try (InputStream stream = parent.getResourceAsStream(name.replace('.', '/') + ".class")) {
                            if (stream == null) throw new ClassNotFoundException(name);
                            byte[] bytes = stream.readAllBytes();
                            loaded = defineClass(name, bytes, 0, bytes.length);
                        } catch (IOException exception) {
                            throw new ClassNotFoundException(name, exception);
                        }
                    }
                    if (resolve) resolveClass(loaded);
                    return loaded;
                }
            }
        };
        Class<?> isolated = Class.forName(helper, true, withoutMod);
        for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
            assertNull(isolated.getMethod("key", PlanetaryLightningResource.class).invoke(null, resource));
            assertSame(resource, isolated.getMethod("resource", ResourceLocation.class).invoke(null, resource.id()));
        }
    }

    @Test
    void installedJarSuppliesBothKeysThroughTheActualPublicApi() throws Exception {
        Path jar = Path.of(System.getProperty("dcp.resourceAudit.modsDir",
                "F:/无限遗产2网吧落地解压/222/.minecraft/versions/AQS2/mods"))
                .resolve("ae2lt-2.1.2-beta4.jar");
        Assumptions.assumeTrue(Files.isRegularFile(jar), "Installed AE2LT audit JAR is not available");
        try (var scope = AE2LightningTestSupport.installFromJar(jar)) {
            for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
                AEKey key = AE2LightningResourceKeys.key(resource);
                assertEquals("com.moakiee.ae2lt.me.key.LightningKey", key.getClass().getName());
                assertEquals(resource.id(), key.getId());
                assertSame(resource, AE2LightningResourceKeys.resource(key));
            }
        }
    }
}
