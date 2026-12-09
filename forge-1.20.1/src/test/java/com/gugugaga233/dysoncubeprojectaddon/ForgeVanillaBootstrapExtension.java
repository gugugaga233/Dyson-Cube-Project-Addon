package com.gugugaga233.dysoncubeprojectaddon;

import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.AEKeyTypes;
import appeng.api.stacks.AEKeyTypesInternal;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.RegistryBuilder;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/** Boots vanilla registries before any Forge-backed unit test touches item classes. */
public final class ForgeVanillaBootstrapExtension implements BeforeAllCallback {
    private static boolean bootstrapped;
    private static boolean aeKeyTypesBootstrapped;

    public static synchronized void ensureAeKeyTypes() throws ReflectiveOperationException {
        ensureBootstrapped();
        if (aeKeyTypesBootstrapped) return;
        var builder = new RegistryBuilder<AEKeyType>().setName(new ResourceLocation("dcp_test", "ae_key_types"))
                .disableSaving().disableSync();
        var create = RegistryBuilder.class.getDeclaredMethod("create");
        create.setAccessible(true);
        @SuppressWarnings("unchecked")
        var registry = (IForgeRegistry<AEKeyType>) create.invoke(builder);
        AEKeyTypesInternal.setRegistry(() -> registry);
        AEKeyTypes.register(AEKeyType.items());
        AEKeyTypes.register(AEKeyType.fluids());
        aeKeyTypesBootstrapped = true;
    }

    public static synchronized void ensureBootstrapped() throws ReflectiveOperationException {
        if (bootstrapped) return;
        SharedConstants.tryDetectVersion();
        // Forge's bootstrap finishes the vanilla registries before plain JUnit
        // workers fail in NetworkHooks, which needs the Forge game launcher.
        try {
            Bootstrap.bootStrap();
        } catch (Throwable failure) {
            if (BuiltInRegistries.REGISTRY.keySet().isEmpty()) throw failure;
        }
        bootstrapped = true;
    }

    @Override
    public void beforeAll(ExtensionContext context) throws Exception {
        ensureBootstrapped();
    }
}
