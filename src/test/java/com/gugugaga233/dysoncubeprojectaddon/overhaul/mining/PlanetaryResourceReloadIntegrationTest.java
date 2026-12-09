package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalCatalog;
import com.hrznstudio.titanium.event.handler.EventManager;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

@Isolated("Temporarily replaces fluid tags, resource caches and Titanium's game bus supplier")
class PlanetaryResourceReloadIntegrationTest {
    private static final String PLANET_ID = PlanetType.SILICATE.id();
    private static final ResourceLocation WATER_ID = ResourceLocation.parse("minecraft:water");
    private static final ResourceLocation LAVA_ID = ResourceLocation.parse("minecraft:lava");
    private static final TagKey<Fluid> TEST_FLUID_TAG = TagKey.create(Registries.FLUID,
            ResourceLocation.parse("dysoncubeprojectaddon:reload_integration_planetary_fluids"));

    @Test
    void serverTagReloadReplacesWarmPreviewAndRollCandidatesAndIsIdempotent() throws Exception {
        try (RuntimeState state = new RuntimeState()) {
            IEventBus eventBus = productionEventBus();
            state.installConfig();
            state.bindFluidTag(List.of(Fluids.WATER, Fluids.FLOWING_WATER));
            post(eventBus, state.registries, false, false);
            assertCandidates(state.registries, List.of(WATER_ID), false);

            state.bindFluidTag(List.of(Fluids.LAVA, Fluids.FLOWING_LAVA));
            assertCandidates(state.registries, List.of(WATER_ID), false);
            post(eventBus, state.registries, false, false);

            assertCandidates(state.registries, List.of(LAVA_ID), false);
            assertRepeatedEventIsIdempotent(eventBus, state.registries, false, false, List.of(LAVA_ID));
        }
    }

    @Test
    void remoteClientTagSyncRebuildsThePoolWhenRollIsReadBeforePreview() throws Exception {
        try (RuntimeState state = new RuntimeState()) {
            IEventBus eventBus = productionEventBus();
            state.installConfig();
            state.bindFluidTag(List.of(Fluids.WATER));
            post(eventBus, state.registries, false, false);
            assertCandidates(state.registries, List.of(WATER_ID), true);

            state.bindFluidTag(List.of(Fluids.LAVA));
            assertCandidates(state.registries, List.of(WATER_ID), true);
            post(eventBus, state.registries, true, false);

            assertCandidates(state.registries, List.of(LAVA_ID), true);
            assertRepeatedEventIsIdempotent(eventBus, state.registries, true, false, List.of(LAVA_ID));
        }
    }

    @ParameterizedTest(name = "removed tag definition: {0}")
    @ValueSource(booleans = {false, true})
    void clearedOrRemovedTagsCannotKeepWarmFluidCandidates(boolean removeDefinition) throws Exception {
        try (RuntimeState state = new RuntimeState()) {
            IEventBus eventBus = productionEventBus();
            state.installConfig();
            state.bindFluidTag(List.of(Fluids.WATER));
            post(eventBus, state.registries, false, false);
            assertCandidates(state.registries, List.of(WATER_ID), false);

            state.bindFluidTag(removeDefinition ? null : List.of());
            assertEquals(0, BuiltInRegistries.FLUID.getTag(TEST_FLUID_TAG).orElseThrow().size());
            assertCandidates(state.registries, List.of(WATER_ID), false);
            post(eventBus, state.registries, false, false);

            assertCandidates(state.registries, List.of(), true);
            assertRepeatedEventIsIdempotent(eventBus, state.registries, false, false, List.of());
        }
    }

    @Test
    void integratedClientPacketDefersSharedCacheRefreshToTheServerDataLoad() throws Exception {
        try (RuntimeState state = new RuntimeState()) {
            IEventBus eventBus = productionEventBus();
            state.installConfig();
            state.bindFluidTag(List.of(Fluids.WATER));
            post(eventBus, state.registries, false, true);
            assertCandidates(state.registries, List.of(WATER_ID), false);

            state.bindFluidTag(List.of(Fluids.LAVA));
            TagsUpdatedEvent clientPacket = new TagsUpdatedEvent(state.registries, true, true);
            assertFalse(clientPacket.shouldUpdateStaticData());
            eventBus.post(clientPacket);
            assertCandidates(state.registries, List.of(WATER_ID), true);
            eventBus.post(new TagsUpdatedEvent(state.registries, true, true));
            assertCandidates(state.registries, List.of(WATER_ID), false);

            post(eventBus, state.registries, false, true);
            assertCandidates(state.registries, List.of(LAVA_ID), true);
            assertRepeatedEventIsIdempotent(eventBus, state.registries, false, true, List.of(LAVA_ID));
        }
    }

    private static void post(IEventBus eventBus, RegistryAccess registries,
                             boolean fromClientPacket, boolean integratedServer) {
        TagsUpdatedEvent event = new TagsUpdatedEvent(registries, fromClientPacket, integratedServer);
        assertTrue(event.shouldUpdateStaticData());
        eventBus.post(event);
    }

    private static void assertCandidates(RegistryAccess registries, List<ResourceLocation> expected,
                                         boolean rollFirst) {
        for (RegistryAccess access : new RegistryAccess[]{null, registries}) {
            if (rollFirst) assertRoll(access, expected);
            assertEquals(expected, PlanetaryResource.preview(PLANET_ID, access).fluids());
            if (!rollFirst) assertRoll(access, expected);
        }
    }

    private static void assertRoll(RegistryAccess registries, List<ResourceLocation> expected) {
        PlanetaryResource.Output output = PlanetaryResource.roll(PLANET_ID, new LastCandidateRandom(), registries);
        if (expected.isEmpty()) {
            assertFalse(output.isFluid());
            assertFalse(output.item().isEmpty());
        } else {
            assertTrue(output.isFluid());
            assertEquals(expected.getFirst(), BuiltInRegistries.FLUID.getKey(output.fluid().getFluid()));
        }
    }

    private static void assertRepeatedEventIsIdempotent(IEventBus eventBus, RegistryAccess registries,
                                                       boolean fromClientPacket, boolean integratedServer,
                                                       List<ResourceLocation> expected) {
        PlanetaryResource.ResourcePreview defaultPreview = PlanetaryResource.preview(PLANET_ID);
        PlanetaryResource.ResourcePreview registryPreview = PlanetaryResource.preview(PLANET_ID, registries);
        for (int repetition = 0; repetition < 2; repetition++) {
            post(eventBus, registries, fromClientPacket, integratedServer);
            assertCandidates(registries, expected, true);
            assertEquals(defaultPreview, PlanetaryResource.preview(PLANET_ID));
            assertEquals(registryPreview, PlanetaryResource.preview(PLANET_ID, registries));
        }
    }

    private static IEventBus productionEventBus() throws Exception {
        IEventBus eventBus = BusBuilder.builder().build();
        Field busSupplier = field(EventManager.Bus.class, "busSupplier");
        Object originalSupplier = busSupplier.get(EventManager.Bus.FORGE);
        try {
            busSupplier.set(EventManager.Bus.FORGE, (Supplier<IEventBus>) () -> eventBus);
            assertSame(eventBus, EventManager.Bus.FORGE.bus());
            productionRegistrationClass().getMethod("registerTagReloadListener").invoke(null);
        } finally {
            busSupplier.set(EventManager.Bus.FORGE, originalSupplier);
        }
        return eventBus;
    }

    private static Class<?> productionRegistrationClass() throws IOException {
        ClassLoader parent = PlanetaryResourceReloadIntegrationTest.class.getClassLoader();
        ClassNode production = new ClassNode();
        try (var source = parent.getResourceAsStream(
                "com/gugugaga233/dysoncubeprojectaddon/DysonCubeProject.class")) {
            assertNotNull(source, "The production mod entry point must be present");
            new ClassReader(source).accept(production, ClassReader.SKIP_DEBUG);
        }
        MethodNode constructor = production.methods.stream()
                .filter(method -> method.name.equals("<init>"))
                .findFirst().orElseThrow();
        List<LdcInsnNode> starts = new ArrayList<>();
        for (AbstractInsnNode instruction : constructor.instructions) {
            if (instruction instanceof LdcInsnNode constant
                    && Type.getType(TagsUpdatedEvent.class).equals(constant.cst)
                    && constant.getNext() instanceof MethodInsnNode call
                    && call.owner.equals(Type.getInternalName(EventManager.class))
                    && call.name.equals("forge")) {
                starts.add(constant);
            }
        }
        assertEquals(1, starts.size(), "Execute the tag listener registration from the production constructor");

        MethodNode registration = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "registerTagReloadListener", "()V", null, null);
        Map<LabelNode, LabelNode> labels = new HashMap<>();
        Handle callback = null;
        boolean subscribed = false;
        for (AbstractInsnNode instruction = starts.getFirst(); instruction != null;
             instruction = instruction.getNext()) {
            if (instruction.getOpcode() < 0) continue;
            registration.instructions.add(instruction.clone(labels));
            if (instruction instanceof InvokeDynamicInsnNode factory) {
                for (Object argument : factory.bsmArgs) {
                    if (argument instanceof Handle target && target.getOwner().equals(production.name)) {
                        assertEquals(Opcodes.H_INVOKESTATIC, target.getTag());
                        assertEquals(Type.getMethodDescriptor(Type.VOID_TYPE, Type.getType(TagsUpdatedEvent.class)),
                                target.getDesc());
                        callback = target;
                    }
                }
            }
            if (instruction instanceof MethodInsnNode call
                    && call.owner.equals(Type.getInternalName(EventManager.FilteredEventManager.class))
                    && call.name.equals("subscribe")) {
                subscribed = true;
                break;
            }
        }
        assertTrue(subscribed, "The production tag registration must subscribe to the game event bus");
        assertNotNull(callback, "Execute the production callback without replacing its invalidation logic");
        registration.instructions.add(new org.objectweb.asm.tree.InsnNode(Opcodes.RETURN));

        ClassNode fixture = new ClassNode();
        fixture.version = production.version;
        fixture.access = Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL;
        fixture.name = production.name;
        fixture.superName = "java/lang/Object";
        fixture.methods.add(registration);
        for (MethodNode method : production.methods) {
            if (method.name.equals(callback.getName()) && method.desc.equals(callback.getDesc())) {
                fixture.methods.add(method);
            }
        }
        assertEquals(2, fixture.methods.size(), "Keep the actual production callback body");
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        fixture.accept(writer);
        byte[] bytecode = writer.toByteArray();
        return new ClassLoader(parent) {
            Class<?> defineRegistration() {
                return defineClass(production.name.replace('/', '.'), bytecode, 0, bytecode.length);
            }
        }.defineRegistration();
    }

    private static Field field(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Could not preserve " + owner.getName() + "." + name, exception);
        }
    }

    private static CommentedConfig copyConfig(UnmodifiableConfig source) {
        CommentedConfig copy = CommentedConfig.inMemory();
        source.entrySet().forEach(entry -> copy.set(List.of(entry.getKey()), copyConfigValue(entry.getValue())));
        return copy;
    }

    private static Object copyConfigValue(Object value) {
        if (value instanceof UnmodifiableConfig config) return copyConfig(config);
        if (value instanceof List<?> values) {
            return values.stream().map(PlanetaryResourceReloadIntegrationTest::copyConfigValue)
                    .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    private static Runnable captureCache(String name) throws IllegalAccessException {
        Map<Object, Object> cache = (Map<Object, Object>) field(PlanetaryResource.class, name).get(null);
        Map<Object, Object> original = new WeakHashMap<>(cache);
        return () -> {
            synchronized (cache) {
                cache.clear();
                cache.putAll(original);
            }
        };
    }

    private static final class RuntimeState implements AutoCloseable {
        private final RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        private final Field registryTags = field(MappedRegistry.class, "tags");
        private final Object originalRegistryTags = registryTags.get(BuiltInRegistries.FLUID);
        private final Map<TagKey<Fluid>, List<Holder<Fluid>>> originalFluidTags = new LinkedHashMap<>();
        private final ILoadedConfig originalConfig = (ILoadedConfig) field(ModConfigSpec.class, "loadedConfig")
                .get(DCPConfig.SPEC);
        private final Runnable restorePools = captureCache("POOL_CACHE");
        private final Runnable restoreWorldgen = captureCache("WORLDGEN_RESOURCE_BLOCK_CACHE");
        private final Field definitions = field(PlanetDefinitionRegistry.class, "definitions");
        private final Object originalDefinitions = definitions.get(null);
        private final Field biologicalTargets = field(BiologicalCatalog.class, "cachedTargets");
        private final Object originalBiologicalTargets = biologicalTargets.get(null);

        private RuntimeState() throws IllegalAccessException {
            BuiltInRegistries.FLUID.getTags().forEach(pair -> {
                List<Holder<Fluid>> members = new ArrayList<>();
                pair.getSecond().forEach(members::add);
                originalFluidTags.put(pair.getFirst(), List.copyOf(members));
            });
        }

        private void installConfig() throws ReflectiveOperationException {
            CommentedConfig config = originalConfig == null
                    ? CommentedConfig.inMemory() : copyConfig(originalConfig.config());
            DCPConfig.SPEC.correct(config);
            for (String key : List.of("fluidTags", "fluidOverrides", "disabledFluids", "oreOverrides", "disabledOres",
                    "customPlanets")) {
                List<String> original = config.get(List.of("planetaryResources", key));
                List<String> rules = new ArrayList<>(original.stream()
                        .filter(rule -> !rule.startsWith(PLANET_ID + "|")).toList());
                if (key.equals("fluidTags")) rules.add(PLANET_ID + "|" + TEST_FLUID_TAG.location() + "|1000000");
                config.set(List.of("planetaryResources", key), rules);
            }
            assertTrue(DCPConfig.SPEC.isCorrect(config));
            Constructor<?> constructor = Class.forName("net.neoforged.fml.config.LoadedConfig")
                    .getDeclaredConstructor(CommentedConfig.class, Path.class,
                            Class.forName("net.neoforged.fml.config.ModConfig"));
            constructor.setAccessible(true);
            DCPConfig.SPEC.acceptConfig((ILoadedConfig) constructor.newInstance(config, null, null));
        }

        private void bindFluidTag(List<Fluid> fluids) {
            Map<TagKey<Fluid>, List<Holder<Fluid>>> tags = new LinkedHashMap<>(originalFluidTags);
            tags.remove(TEST_FLUID_TAG);
            if (fluids != null) {
                List<Holder<Fluid>> members = new ArrayList<>();
                for (Fluid fluid : fluids) {
                    members.add(BuiltInRegistries.FLUID.getHolder(BuiltInRegistries.FLUID.getKey(fluid)).orElseThrow());
                }
                tags.put(TEST_FLUID_TAG, List.copyOf(members));
            }
            BuiltInRegistries.FLUID.resetTags();
            BuiltInRegistries.FLUID.bindTags(tags);
        }

        @Override
        public void close() {
            assertAll("Restore the shared registry, config and every cache touched by the production callback",
                    () -> {
                        BuiltInRegistries.FLUID.resetTags();
                        BuiltInRegistries.FLUID.bindTags(originalFluidTags);
                    },
                    () -> registryTags.set(BuiltInRegistries.FLUID, originalRegistryTags),
                    () -> DCPConfig.SPEC.acceptConfig(originalConfig),
                    restorePools::run,
                    restoreWorldgen::run,
                    () -> definitions.set(null, originalDefinitions),
                    () -> biologicalTargets.set(null, originalBiologicalTargets));
        }
    }

    private static final class LastCandidateRandom extends Random {
        private static final long serialVersionUID = 1L;

        @Override
        public long nextLong(long bound) {
            return bound - 1;
        }

        @Override
        public int nextInt(int bound) {
            return bound - 1;
        }
    }
}
