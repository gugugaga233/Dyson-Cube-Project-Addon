package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.mojang.serialization.Lifecycle;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.DeferredWorkQueue;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.registries.GameData;
import net.neoforged.neoforgespi.language.IModInfo;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

@Isolated("Temporarily installs two FML owner buses, planetary settings and the loaded mod list")
class PlanetaryConfigReloadIntegrationTest {
    private static final String PLANET = PlanetType.SUPER_EARTH.id();
    private static final ResourceLocation ORE = ResourceLocation.parse("dyson_config_test:diamond_ore");

    @ParameterizedTest
    @EnumSource(Change.class)
    void fmlOwnerDispatchRebuildsWarmPreviewAndRollAfterEachConfigEvent(Change change) throws Exception {
        try (RuntimeState state = new RuntimeState(true)) {
            state.setup();
            state.dispatch(state.mekanism, ModConfig.Type.SERVER, "Mekanism/world.toml", Change.LOADING, true);
            state.assertResource(true);
            AtomicInteger ownEvents = new AtomicInteger();
            state.dyson.getEventBus().addListener((ModConfigEvent event) -> ownEvents.incrementAndGet());

            state.dispatch(state.mekanism, ModConfig.Type.SERVER, "Mekanism/world.toml", change, false);

            assertFalse(state.enabled.get(), "The configuration owner's NORMAL callback must have run");
            state.assertResource(false);
            assertEquals(0, ownEvents.get(), "FML must not broadcast the optional mod's event to the Dyson bus");
            state.dispatch(state.mekanism, ModConfig.Type.SERVER, "Mekanism/world.toml", Change.LOADING, true);
            state.assertResource(true);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Mekanism/world.toml", "Mekanism\\world.toml", "Mekanism/./world.toml"})
    void optionalRefreshRunsAfterNormalOwnerCacheUpdates(String fileName) throws Exception {
        try (RuntimeState state = new RuntimeState(true, true)) {
            state.setup();
            state.installOwnerListener();
            state.dispatch(state.mekanism, ModConfig.Type.SERVER, fileName, Change.LOADING, true);
            state.assertResource(true);

            state.dispatch(state.mekanism, ModConfig.Type.SERVER, fileName, Change.RELOADING, false);

            state.assertResource(false);
            state.dispatch(state.mekanism, ModConfig.Type.SERVER, fileName, Change.RELOADING, true);
            state.assertResource(true);
        }
    }

    @Test
    void otherOwnersFilesAndTypesDoNotDiscardWarmPools() throws Exception {
        try (RuntimeState state = new RuntimeState(true)) {
            state.setup();
            state.dispatch(state.mekanism, ModConfig.Type.SERVER, "Mekanism/world.toml", Change.LOADING, true);
            state.assertResource(true);
            Object warm = state.poolToken();
            for (String fileName : List.of("world.toml", "Mekanism/common.toml", "Other/world.toml",
                    "Mekanism/world.toml.backup", "Mekanism/../../world.toml", "invalid\u0000file")) {
                state.dispatch(state.mekanism, ModConfig.Type.SERVER, fileName, Change.RELOADING, false);
                assertSame(warm, state.poolToken(), fileName);
            }
            for (ModConfig.Type type : List.of(ModConfig.Type.COMMON, ModConfig.Type.CLIENT)) {
                state.dispatch(state.mekanism, type, "Mekanism/world.toml", Change.RELOADING, false);
                assertSame(warm, state.poolToken(), type.toString());
            }
            state.dispatch(new ConfigContainer("other_mod", state.mekanism.getEventBus()), ModConfig.Type.SERVER,
                    "Mekanism/world.toml", Change.RELOADING, false);
            assertSame(warm, state.poolToken(), "An unrelated owner sharing the same bus must still be rejected");
        }
    }

    @Test
    void missingOptionalModLeavesOwnConfigReloadWorking() throws Exception {
        try (RuntimeState state = new RuntimeState(false)) {
            state.setup();
            state.assertResource(true);
            Object warm = state.poolToken();
            state.dispatch(state.dyson, ModConfig.Type.COMMON, "unrelated.toml", Change.RELOADING, false);
            assertSame(warm, state.poolToken());

            state.dispatchOwn(List.of(PLANET + "|" + ORE));

            state.assertResource(false);
            assertNotSame(warm, state.poolToken());
            state.dispatchOwn(List.of());
            state.assertResource(true);
        }
    }

    @Test
    void repeatedSetupRegistersOneOptionalCallbackAndDoesNotClearRebuiltPoolsTwice() throws Exception {
        try (RuntimeState state = new RuntimeState(true)) {
            state.setup();
            AtomicReference<Object> observedPool = new AtomicReference<>();
            state.mekanism.getEventBus().addListener(EventPriority.LOWEST, (ModConfigEvent event) -> {
                PlanetaryResource.preview(PLANET, state.registries);
                try {
                    observedPool.set(state.poolToken());
                } catch (ReflectiveOperationException exception) {
                    throw new AssertionError(exception);
                }
            });
            state.setup();
            state.dispatch(state.mekanism, ModConfig.Type.SERVER, "Mekanism/world.toml", Change.LOADING, false);

            assertNotNull(observedPool.get());
            assertSame(observedPool.get(), state.poolToken(), "A duplicate callback must not clear the observer's pool");
            state.assertResource(false);
        }
    }

    @Test
    void optionalListenerIsAttachedOnlyWhenCommonSetupWorkRuns() throws Exception {
        try (RuntimeState state = new RuntimeState(true)) {
            state.assertResource(true);
            Object warm = state.poolToken();
            DeferredWorkQueue queue = new DeferredWorkQueue("planetary-config-test");
            state.dyson.acceptEvent(new FMLCommonSetupEvent(state.dyson, queue));
            state.dispatch(state.mekanism, ModConfig.Type.SERVER, "Mekanism/world.toml", Change.LOADING, false);
            assertSame(warm, state.poolToken(), "Parallel common setup must not attach to another mod's bus yet");

            queue.runTasks();
            state.dispatch(state.mekanism, ModConfig.Type.SERVER, "Mekanism/world.toml", Change.RELOADING, false);

            state.assertResource(false);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void actualWorldConfigAndOwnerCacheCallbackRefreshWarmResources(boolean veinSwitch, @TempDir Path directory)
            throws Exception {
        try (ConfigPaths paths = new ConfigPaths(directory); RuntimeState state = new RuntimeState(true, true)) {
            Class<?> worldType = Class.forName("mekanism.common.config.WorldConfig", true, state.loader);
            var constructor = worldType.getDeclaredConstructor();
            constructor.setAccessible(true);
            Object world = constructor.newInstance();
            ModConfigSpec spec = (ModConfigSpec) worldType.getMethod("getConfigSpec").invoke(world);
            Class<?> helper = Class.forName("mekanism.common.config.MekanismConfigHelper", true, state.loader);
            Class<?> configType = Class.forName("mekanism.common.config.IMekanismConfig", true, state.loader);
            Map<IConfigSpec, Object> known = new HashMap<>();
            helper.getMethod("registerConfig", Map.class, ModContainer.class, configType)
                    .invoke(null, known, state.mekanism, world);
            assertSame(world, known.get(spec));
            assertEquals(1, state.mekanism.configs.size());
            ConfigRegistration registration = state.mekanism.configs.getFirst();
            assertSame(spec, registration.spec());
            assertEquals(ModConfig.Type.SERVER, registration.type());
            assertEquals("Mekanism/world.toml", registration.fileName().replace('\\', '/'));
            assertTrue(paths.contains((Path) helper.getField("CONFIG_DIR").get(null)),
                    "The real helper must only create configuration directories under this test's temporary root");

            Class<?> oreType = Class.forName("mekanism.common.resource.ore.OreType", true, state.loader);
            Object fluorite = oreType.getField("FLUORITE").get(null);
            Class<?> veinType = Class.forName("mekanism.common.resource.ore.OreType$OreVeinType", true, state.loader);
            Object vein = veinType.getConstructor(oreType, int.class).newInstance(fluorite, 0);
            Object veinConfig = worldType.getMethod("getVeinConfig", veinType).invoke(world, vein);
            BooleanSupplier supplier = (BooleanSupplier) veinConfig.getClass().getMethod("shouldGenerate")
                    .invoke(veinConfig);
            PlacementModifier gate = (PlacementModifier) Class.forName(
                    "mekanism.common.world.DisableableFeaturePlacement", true, state.loader)
                    .getConstructor(veinType, BooleanSupplier.class, boolean.class)
                    .newInstance(vein, supplier, false);
            Block block = RuntimeState.registerResourceBlock();
            var feature = new ConfiguredFeature<>(Feature.ORE, new OreConfiguration(List.of(OreConfiguration.target(
                    new BlockMatchTest(Blocks.STONE), block.defaultBlockState())), 8));
            RegistryAccess registries = registryFor(new PlacedFeature(Holder.direct(feature), List.of(gate)));

            Map<?, ?> ores = (Map<?, ?>) field(worldType, "ores").get(world);
            Object ore = ores.get(fluorite);
            Object globalSwitch = field(ore.getClass(), "shouldGenerate").get(ore);
            Class<?> cachedValueType = Class.forName("mekanism.common.config.value.CachedValue", true, state.loader);
            ModConfigSpec.ConfigValue<?> globalValue = (ModConfigSpec.ConfigValue<?>) field(cachedValueType, "internal")
                    .get(globalSwitch);
            List<String> togglePath = globalValue.getPath();
            if (veinSwitch) {
                Class<?> baseType = Class.forName("mekanism.common.config.BaseMekanismConfig", true, state.loader);
                List<?> cached = (List<?>) field(baseType, "cachedConfigValues").get(world);
                for (Object value : cached) {
                    ModConfigSpec.ConfigValue<?> internal = (ModConfigSpec.ConfigValue<?>)
                            field(cachedValueType, "internal").get(value);
                    List<String> path = internal.getPath();
                    if (path.size() == togglePath.size() + 1 && path.getLast().equals("shouldGenerate")
                            && path.subList(0, togglePath.size() - 1)
                                    .equals(togglePath.subList(0, togglePath.size() - 1))) {
                        togglePath = path;
                        break;
                    }
                }
                assertEquals(globalValue.getPath().size() + 1, togglePath.size());
            }
            state.setup();
            var actualCallback = helper.getMethod("onConfigLoad", ModConfigEvent.class, String.class, Map.class);
            state.mekanism.getEventBus().addListener(EventPriority.NORMAL, (ModConfigEvent event) -> {
                PlanetaryResource.preview(PLANET, registries);
                try {
                    actualCallback.invoke(null, event, "mekanism", known);
                } catch (ReflectiveOperationException exception) {
                    throw new AssertionError("The real Mekanism configuration cache callback failed", exception);
                }
            });
            ModConfig config = config(state.mekanism, registration.type(), registration.fileName(), spec);
            CommentedConfig enabled = CommentedConfig.inMemory();
            spec.correct(enabled);
            dispatch(config, enabled, Change.LOADING);
            assertTrue(supplier.getAsBoolean());
            RuntimeState.assertResource(registries, true);

            CommentedConfig disabled = CommentedConfig.inMemory();
            spec.correct(disabled);
            disabled.set(togglePath, false);
            dispatch(config, disabled, Change.RELOADING);
            assertFalse(supplier.getAsBoolean(), "The actual ore/vein cache must see the reloaded value");
            RuntimeState.assertResource(registries, false);

            dispatch(config, null, Change.UNLOADING);
            assertEquals(null, config.getLoadedConfig());
            dispatch(config, enabled, Change.LOADING);
            assertTrue(supplier.getAsBoolean());
            RuntimeState.assertResource(registries, true);
        }
    }

    private static RegistryAccess registryFor(PlacedFeature placed) {
        var generation = new BiomeGenerationSettings.PlainBuilder().addFeature(
                GenerationStep.Decoration.UNDERGROUND_ORES, Holder.direct(placed)).build();
        var biome = new Biome.BiomeBuilder().hasPrecipitation(false).temperature(0.5F).downfall(0.0F)
                .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0).waterFogColor(0)
                        .skyColor(0).build())
                .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(generation).build();
        MappedRegistry<Biome> biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        Registry.register(biomes, ResourceLocation.parse("dyson_config_test:biome"), biome);
        List<Registry<?>> all = new ArrayList<>(BuiltInRegistries.REGISTRY.stream().toList());
        all.add(biomes);
        return new RegistryAccess.ImmutableRegistryAccess(all);
    }

    private static Class<?> productionRegistrationClass() throws Exception {
        ClassLoader parent = PlanetaryConfigReloadIntegrationTest.class.getClassLoader();
        ClassNode production = new ClassNode();
        try (var stream = parent.getResourceAsStream(
                "com/gugugaga233/dysoncubeprojectaddon/DysonCubeProject.class")) {
            assertNotNull(stream);
            new ClassReader(stream).accept(production, ClassReader.SKIP_DEBUG);
        }
        MethodNode constructor = production.methods.stream().filter(method -> method.name.equals("<init>"))
                .findFirst().orElseThrow();
        MethodNode registration = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "registerConfigLifecycle",
                Type.getMethodDescriptor(Type.VOID_TYPE, Type.getType(IEventBus.class)), null, null);
        Set<String> callbacks = new HashSet<>();
        for (AbstractInsnNode instruction : constructor.instructions) {
            if (!(instruction instanceof InvokeDynamicInsnNode factory)) continue;
            for (Object argument : factory.bsmArgs) {
                if (!(argument instanceof Handle callback) || !callback.getOwner().equals(production.name)
                        || !(callback.getDesc().equals(Type.getMethodDescriptor(Type.VOID_TYPE,
                                Type.getType(ModConfigEvent.class)))
                        || callback.getDesc().equals(Type.getMethodDescriptor(Type.VOID_TYPE,
                                Type.getType(FMLCommonSetupEvent.class))))) continue;
                assertEquals(Opcodes.H_INVOKESTATIC, callback.getTag());
                AbstractInsnNode previous = previousCode(instruction);
                assertTrue(previous instanceof VarInsnNode variable && variable.getOpcode() == Opcodes.ALOAD
                        && variable.var == 2, "Register the listener on the actual constructor's mod bus");
                AbstractInsnNode next = instruction.getNext();
                while (next != null && next.getOpcode() < 0) next = next.getNext();
                assertTrue(next instanceof MethodInsnNode call && call.owner.equals(Type.getInternalName(IEventBus.class))
                        && call.name.equals("addListener"));
                registration.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
                registration.instructions.add(factory.clone(Map.of()));
                registration.instructions.add(next.clone(Map.of()));
                callbacks.add(callback.getName() + callback.getDesc());
            }
        }
        assertFalse(callbacks.isEmpty(), "Execute the production entry point's real config/lifecycle callbacks");
        registration.instructions.add(new InsnNode(Opcodes.RETURN));
        ClassNode fixture = new ClassNode();
        fixture.version = production.version;
        fixture.access = Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL;
        fixture.name = production.name;
        fixture.superName = "java/lang/Object";
        fixture.methods.add(registration);
        production.methods.stream().filter(method -> callbacks.contains(method.name + method.desc))
                .forEach(fixture.methods::add);
        assertEquals(callbacks.size() + 1, fixture.methods.size());
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        fixture.accept(writer);
        byte[] bytecode = writer.toByteArray();
        return new ClassLoader(parent) {
            Class<?> defineRegistration() {
                return defineClass(production.name.replace('/', '.'), bytecode, 0, bytecode.length);
            }
        }.defineRegistration();
    }

    private static AbstractInsnNode previousCode(AbstractInsnNode instruction) {
        AbstractInsnNode previous = instruction.getPrevious();
        while (previous != null && previous.getOpcode() < 0) previous = previous.getPrevious();
        return previous;
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static ModConfig config(ModContainer owner, ModConfig.Type type, String fileName, IConfigSpec spec)
            throws ReflectiveOperationException {
        var constructor = ModConfig.class.getDeclaredConstructor(ModConfig.Type.class, IConfigSpec.class,
                ModContainer.class, String.class, ReentrantLock.class);
        constructor.setAccessible(true);
        return constructor.newInstance(type, spec, owner, fileName, new ReentrantLock());
    }

    private static void dispatch(ModConfig config, CommentedConfig values, Change change)
            throws ReflectiveOperationException {
        Class<?> loadedClass = Class.forName("net.neoforged.fml.config.LoadedConfig");
        Object loaded = null;
        if (change != Change.UNLOADING) {
            var constructor = loadedClass.getDeclaredConstructor(CommentedConfig.class, Path.class, ModConfig.class);
            constructor.setAccessible(true);
            loaded = constructor.newInstance(values, null, config);
        }
        var setter = ModConfig.class.getDeclaredMethod("setConfig", loadedClass, Function.class);
        setter.setAccessible(true);
        setter.invoke(config, loaded, (Function<ModConfig, ModConfigEvent>) change::event);
    }

    private enum Change {
        LOADING, RELOADING, UNLOADING;

        private ModConfigEvent event(ModConfig config) {
            return switch (this) {
                case LOADING -> new ModConfigEvent.Loading(config);
                case RELOADING -> new ModConfigEvent.Reloading(config);
                case UNLOADING -> new ModConfigEvent.Unloading(config);
            };
        }
    }

    private static final class RuntimeState implements AutoCloseable {
        private final Object originalModList = field(ModList.class, "INSTANCE").get(null);
        private final ILoadedConfig originalConfig = (ILoadedConfig) field(ModConfigSpec.class, "loadedConfig")
                .get(DCPConfig.SPEC);
        private final Object definitions = field(PlanetDefinitionRegistry.class, "definitions").get(null);
        private final ConfigContainer dyson = new ConfigContainer("dysoncubeproject_addon");
        private final ConfigContainer mekanism = new ConfigContainer("mekanism");
        private final AtomicBoolean enabled = new AtomicBoolean(true);
        private final URLClassLoader loader;
        private final RegistryAccess registries;
        private final ModConfigSpec worldSpec;
        private final ModConfigSpec.BooleanValue configEnabled;

        private RuntimeState(boolean optionalLoaded) throws Exception {
            this(optionalLoaded, false);
        }

        private RuntimeState(boolean optionalLoaded, boolean deferOwnerListener) throws Exception {
            Path jar = Path.of(System.getProperty("dyson.mekanism.audit.jar",
                    "../analysis-temp/runtime-verification-1.2.15/mods/Mekanism-1.21.1-10.7.19.85.jar"));
            if (optionalLoaded) {
                Assumptions.assumeTrue(Files.isRegularFile(jar), "The archived Mekanism audit JAR is unavailable");
            }
            loader = new URLClassLoader(optionalLoaded ? new URL[]{jar.toUri().toURL()} : new URL[0],
                    getClass().getClassLoader());
            ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
            configEnabled = builder.define("enabled", true);
            worldSpec = builder.build();
            try {
                ModList modList = ModList.of(List.of(), List.of());
                var setLoaded = ModList.class.getDeclaredMethod("setLoadedMods", List.class);
                setLoaded.setAccessible(true);
                setLoaded.invoke(modList, optionalLoaded ? List.of(dyson, mekanism) : List.of(dyson));
                dispatchOwn(List.of());
                List<PlacementModifier> modifiers = List.of();
                if (optionalLoaded) {
                    PlacementModifier gate = (PlacementModifier) Class.forName(
                            "mekanism.common.world.DisableableFeaturePlacement", true, loader).getConstructor(
                            Class.forName("mekanism.common.resource.ore.OreType$OreVeinType", true, loader),
                            BooleanSupplier.class, boolean.class).newInstance(null, (BooleanSupplier) enabled::get, false);
                    modifiers = List.of(gate);
                }
                Block resourceBlock = registerResourceBlock();
                var ore = new ConfiguredFeature<>(Feature.ORE, new OreConfiguration(List.of(OreConfiguration.target(
                        new BlockMatchTest(Blocks.STONE), resourceBlock.defaultBlockState())), 8));
                var placed = new PlacedFeature(Holder.direct(ore), modifiers);
                registries = registryFor(placed);
                productionRegistrationClass().getMethod("registerConfigLifecycle", IEventBus.class)
                        .invoke(null, dyson.getEventBus());
                if (!deferOwnerListener) installOwnerListener();
                PlanetaryResource.invalidateRuntimeCaches();
            } catch (Exception | Error exception) {
                close();
                throw exception;
            }
        }

        private void setup() {
            DeferredWorkQueue queue = new DeferredWorkQueue("planetary-config-test");
            dyson.acceptEvent(new FMLCommonSetupEvent(dyson, queue));
            queue.runTasks();
        }

        private static Block registerResourceBlock() {
            if (BuiltInRegistries.BLOCK.containsKey(ORE)) return BuiltInRegistries.BLOCK.get(ORE);
            GameData.unfreezeData();
            try {
                Block block = Registry.register(BuiltInRegistries.BLOCK, ORE,
                        new Block(Block.Properties.ofFullCopy(Blocks.STONE)));
                BlockItem item = new BlockItem(block, new Item.Properties());
                item.registerBlocks(Item.BY_BLOCK, item);
                Registry.register(BuiltInRegistries.ITEM, ORE, item);
                return block;
            } finally {
                BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                        .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
            }
        }

        private void installOwnerListener() {
            mekanism.getEventBus().addListener(EventPriority.NORMAL, (ModConfigEvent event) -> {
                PlanetaryResource.preview(PLANET, registries);
                enabled.set(!(event instanceof ModConfigEvent.Unloading) && configEnabled.get());
            });
        }

        private void dispatch(ModContainer owner, ModConfig.Type type, String fileName, Change change,
                              boolean enabled) throws ReflectiveOperationException {
            CommentedConfig values = CommentedConfig.inMemory();
            worldSpec.correct(values);
            values.set("enabled", enabled);
            PlanetaryConfigReloadIntegrationTest.dispatch(config(owner, type, fileName, worldSpec), values, change);
        }

        private void dispatchOwn(List<String> disabled) throws ReflectiveOperationException {
            CommentedConfig defaults = CommentedConfig.inMemory();
            DCPConfig.SPEC.correct(defaults);
            defaults.set(List.of("planetaryResources", "disabledOres"), disabled);
            PlanetaryConfigReloadIntegrationTest.dispatch(config(dyson, ModConfig.Type.COMMON,
                    "dysoncubeproject-addon-common.toml", DCPConfig.SPEC), defaults, Change.RELOADING);
        }

        private void assertResource(boolean expected) {
            assertResource(registries, expected);
        }

        private static void assertResource(RegistryAccess registries, boolean expected) {
            var preview = PlanetaryResource.preview(PLANET, registries);
            assertEquals(expected, preview.items().contains(ORE), "Warm preview must reflect the owner config");
            Set<ResourceLocation> rolled = new HashSet<>();
            AtomicInteger totalWeight = new AtomicInteger(1);
            for (int index = 0; index < totalWeight.get(); index++) {
                int candidate = index;
                var output = PlanetaryResource.roll(PLANET, new Random() {
                    @Override
                    public int nextInt(int bound) {
                        return candidate % bound;
                    }

                    @Override
                    public long nextLong(long bound) {
                        totalWeight.set(Math.toIntExact(bound));
                        return candidate;
                    }
                }, registries);
                if (!output.item().isEmpty()) rolled.add(BuiltInRegistries.ITEM.getKey(output.item().getItem()));
            }
            assertEquals(expected, rolled.contains(ORE), "The roll path must use the refreshed pool too");
        }

        private Object poolToken() throws ReflectiveOperationException {
            Map<?, ?> cache = (Map<?, ?>) field(PlanetaryResource.class, "POOL_CACHE").get(null);
            synchronized (cache) {
                return cache.get(registries);
            }
        }

        @Override
        public void close() throws ReflectiveOperationException, IOException {
            try {
                DCPConfig.SPEC.acceptConfig(originalConfig);
                field(ModList.class, "INSTANCE").set(null, originalModList);
                PlanetaryResource.invalidateRuntimeCaches();
                field(PlanetDefinitionRegistry.class, "definitions").set(null, definitions);
            } finally {
                loader.close();
            }
        }
    }

    private static final class ConfigContainer extends ModContainer {
        private final IEventBus eventBus;
        private final List<ConfigRegistration> configs = new ArrayList<>();

        private ConfigContainer(String modId) {
            this(modId, BusBuilder.builder().build());
        }

        private ConfigContainer(String modId, IEventBus eventBus) {
            super((IModInfo) Proxy.newProxyInstance(IModInfo.class.getClassLoader(), new Class<?>[]{IModInfo.class},
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "getModId" -> modId;
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == arguments[0];
                        case "toString" -> "ConfigOwner[" + modId + "]";
                        default -> throw new UnsupportedOperationException(method.getName());
                    }));
            this.eventBus = eventBus;
        }

        @Override
        public IEventBus getEventBus() {
            return eventBus;
        }

        @Override
        public void registerConfig(ModConfig.Type type, IConfigSpec spec, String fileName) {
            configs.add(new ConfigRegistration(type, spec, fileName));
        }
    }

    private record ConfigRegistration(ModConfig.Type type, IConfigSpec spec, String fileName) {
    }

    private static final class ConfigPaths implements AutoCloseable {
        private final Map<FMLPaths, Path> originals = new HashMap<>();
        private final Path root;

        private ConfigPaths(Path root) throws ReflectiveOperationException {
            this.root = root.toAbsolutePath().normalize();
            Field absolutePath = field(FMLPaths.class, "absolutePath");
            for (FMLPaths path : FMLPaths.values()) originals.put(path, (Path) absolutePath.get(path));
            FMLPaths.loadAbsolutePaths(this.root);
        }

        private boolean contains(Path path) {
            return path.toAbsolutePath().normalize().startsWith(root);
        }

        @Override
        public void close() throws ReflectiveOperationException {
            Field absolutePath = field(FMLPaths.class, "absolutePath");
            for (var entry : originals.entrySet()) absolutePath.set(entry.getKey(), entry.getValue());
        }
    }
}
