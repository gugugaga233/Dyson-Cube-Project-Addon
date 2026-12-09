package com.gugugaga233.dysoncubeprojectaddon.testsupport;

import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.DCPContent;
import com.gugugaga233.dysoncubeprojectaddon.recipe.ModRecipeSerializers;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.GameData;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforgespi.language.IModInfo;

/** Supplies the registry lifecycle needed by item and recipe codec unit tests. */
public final class TestRuntimeRegistrationContext {
    private static final String BASE_MOD_ID = "dysoncubeproject";
    private static final String ADDON_MOD_ID = "dysoncubeproject_addon";
    private static boolean initialized;

    private TestRuntimeRegistrationContext() {
    }

    public static synchronized void ensureInitializedFor(Class<?> testClass) {
        String testName = testClass.getName();
        if (!testName.equals("com.gugugaga233.dysoncubeprojectaddon.integration.jei.DCPJeiPluginTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCompressionBatchTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCellUpgradeSafetyTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CookingProcessingMachineAdapterTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.integration.ae2.OreProcessingInputReceiptIntegrationTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonOreProcessingInputIdentityTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonProcessingOutputReceiptIntegrationTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonProcessingNetworkOutputTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCookingProcessingOrdersTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CookingProcessingTerminalSessionTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CpuOrderSessionTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.integration.ae2.BiologicalAE2ReloadIntegrationTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonWorkbenchBatchPersistenceIntegrationTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.client.gui.LowEnergyUpgradeRefreshIntegrationTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.DysonCellCreativeSafetyIntegrationTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingCellBatchIntegrationTest")
                && !testName.equals("com.gugugaga233.dysoncubeprojectaddon.overhaul.AntimatterStarDataTest")) {
            return;
        }
        if (initialized) {
            return;
        }

        try {
            IEventBus baseBus = BusBuilder.builder().build();
            IEventBus addonBus = BusBuilder.builder().build();
            installModList(List.of(
                    new TestModContainer(BASE_MOD_ID, baseBus),
                    new TestModContainer(ADDON_MOD_ID, addonBus)));

            GameData.unfreezeData();
            try {
                com.buuz135.dysoncubeproject.DCPAttachments.DR.register(baseBus);
                DCPAttachments.DR.register(addonBus);
                com.buuz135.dysoncubeproject.DCPContent.Items.init();
                DCPContent.Items.init();
                Class.forName("com.gugugaga233.dysoncubeprojectaddon.integration.ae2.AE2Integration");
                com.gugugaga233.dysoncubeprojectaddon.integration.ae2.AE2Integration.BLOCKS
                        .register(addonBus);
                com.gugugaga233.dysoncubeprojectaddon.integration.ae2.AE2Integration.ITEMS
                        .register(addonBus);
                ModRecipeSerializers.DR.register(addonBus);

                postRegisterEvent(baseBus, Registries.DATA_COMPONENT_TYPE);
                postRegisterEvent(addonBus, Registries.DATA_COMPONENT_TYPE);
                postRegisterEvent(baseBus, Registries.ITEM);
                postRegisterEvent(addonBus, Registries.BLOCK);
                postRegisterEvent(addonBus, Registries.ITEM);
                postRegisterEvent(addonBus, Registries.RECIPE_SERIALIZER);
                enableItemStackNetworkCodecsForTests();
                initialized = true;
            } finally {
                freezeRegistries();
            }
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not initialize test mod registries", exception);
        }
    }

    private static void enableItemStackNetworkCodecsForTests() throws ReflectiveOperationException {
        Class<?> baseRegistryType = Class.forName("net.neoforged.neoforge.registries.BaseMappedRegistry");
        Method setSync = baseRegistryType.getDeclaredMethod("setSync", boolean.class);
        setSync.setAccessible(true);
        setSync.invoke(BuiltInRegistries.ITEM, true);
        setSync.invoke(BuiltInRegistries.DATA_COMPONENT_TYPE, true);
    }

    private static void installModList(List<ModContainer> containers)
            throws ReflectiveOperationException {
        ModList modList = ModList.of(List.of(), List.of());
        Method setLoadedMods = ModList.class.getDeclaredMethod("setLoadedMods", List.class);
        setLoadedMods.setAccessible(true);
        setLoadedMods.invoke(modList, containers);
    }

    private static void postRegisterEvent(IEventBus eventBus,
                                          ResourceKey<? extends Registry<?>> registryKey)
            throws ReflectiveOperationException {
        Registry<?> registry = BuiltInRegistries.REGISTRY.get(registryKey.location());
        if (registry == null) {
            throw new IllegalStateException("Missing built-in registry " + registryKey.location());
        }
        Constructor<RegisterEvent> constructor = RegisterEvent.class
                .getDeclaredConstructor(ResourceKey.class, Registry.class);
        constructor.setAccessible(true);
        eventBus.post(constructor.newInstance(registryKey, registry));
    }

    private static void freezeRegistries() {
        BuiltInRegistries.REGISTRY.stream()
                .filter(MappedRegistry.class::isInstance)
                .map(registry -> (MappedRegistry<?>) registry)
                .forEach(MappedRegistry::freeze);
    }

    private static IModInfo modInfo(String modId) {
        return (IModInfo) Proxy.newProxyInstance(IModInfo.class.getClassLoader(),
                new Class<?>[]{IModInfo.class}, (proxy, method, arguments) -> {
                    if (method.getName().equals("getModId")) {
                        return modId;
                    }
                    throw new UnsupportedOperationException("Unexpected test mod info call: "
                            + method.getName());
                });
    }

    private static final class TestModContainer extends ModContainer {
        private final IEventBus eventBus;

        private TestModContainer(String modId, IEventBus eventBus) {
            super(modInfo(modId));
            this.eventBus = eventBus;
        }

        @Override
        public IEventBus getEventBus() {
            return eventBus;
        }
    }
}
