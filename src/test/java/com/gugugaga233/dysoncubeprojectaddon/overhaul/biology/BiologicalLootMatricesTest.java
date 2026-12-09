package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.packs;
import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.registries;
import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potions;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Reloads the global fixed biological loot matrices")
class BiologicalLootMatricesTest {
    private static final ResourceLocation ZOMBIE = ResourceLocation.parse("minecraft:zombie");
    @TempDir Path root;

    @AfterEach
    void resetMatrices() {
        BiologicalLootMatrices.reload(ResourceManager.Empty.INSTANCE, registries());
    }

    @Test
    void configuredWholeYieldsAndComponentsAreDecodedWithoutSampling() {
        var drops = BiologicalLootMatrices.decode(JsonParser.parseString("""
                {"drops":[{"id":"minecraft:rotten_flesh","count":3},
                {"id":"minecraft:tipped_arrow","count":2,
                "components":{"minecraft:potion_contents":{"potion":"minecraft:poison"}}}]}
                """), registries());

        assertEquals(2, drops.size());
        assertTrue(drops.getFirst().stack().is(Items.ROTTEN_FLESH));
        assertEquals(0, BigNumber.valueOf(3).compareTo(drops.getFirst().amountPerInput()));
        assertEquals(1, drops.getFirst().stack().getCount());
        assertEquals(Potions.POISON, drops.getLast().stack().get(DataComponents.POTION_CONTENTS)
                .potion().orElseThrow());
        assertEquals(0, BigNumber.valueOf(2).compareTo(drops.getLast().amountPerInput()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.5", "\"2\"", "1e100", "true"})
    void invalidCountsCannotTurnIntoPartialOrRandomYields(String count) {
        assertThrows(RuntimeException.class, () -> BiologicalLootMatrices.decode(JsonParser.parseString(
                "{\"drops\":[{\"id\":\"minecraft:rotten_flesh\",\"count\":" + count + "}]}"), registries()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"drops\":{}}", "{\"drops\":[{}]}",
            "{\"drops\":[{\"id\":\"minecraft:air\"}]}",
            "{\"drops\":[{\"id\":\"minecraft:missing_fixed_item\"}]}",
            "{\"drops\":[{\"id\":\"minecraft:bone\"},{\"id\":\"minecraft:bone\",\"count\":2}]}"})
    void invalidOrDuplicateIdentitiesAreRejectedAsAWhole(String json) {
        assertThrows(RuntimeException.class, () -> BiologicalLootMatrices.decode(
                JsonParser.parseString(json), registries()));
    }

    @Test
    void realPackPriorityOverridesTheSameEntityAndRemovalDoesNotKeepStaleData() throws Exception {
        Path base = root.resolve("base");
        Path override = root.resolve("override");
        write(base, ZOMBIE, "{\"drops\":[{\"id\":\"minecraft:rotten_flesh\",\"count\":2}]}");
        write(override, ZOMBIE, "{\"drops\":[{\"id\":\"minecraft:iron_ingot\",\"count\":7}]}");
        try (var resources = packs(base, override)) {
            BiologicalLootMatrices.reload(resources, registries());
        }

        var chosen = BiologicalLootMatrices.predict(ZOMBIE);
        assertTrue(chosen.supported());
        assertEquals(1, chosen.drops().size());
        assertTrue(chosen.drops().getFirst().stack().is(Items.IRON_INGOT));
        assertEquals(0, BigNumber.valueOf(7).compareTo(chosen.drops().getFirst().amountPerInput()));

        try (var resources = packs(base)) {
            BiologicalLootMatrices.reload(resources, registries());
        }
        assertTrue(BiologicalLootMatrices.predict(ZOMBIE).drops().getFirst().stack().is(Items.ROTTEN_FLESH));
        BiologicalLootMatrices.reload(ResourceManager.Empty.INSTANCE, registries());
        assertEquals("fixed_matrix_missing", BiologicalLootMatrices.predict(ZOMBIE).reason());
    }

    @Test
    void registeredProductionListenerRefreshesTheMatrixThroughTheNeoForgeReloadPipeline() throws Exception {
        write(root, ZOMBIE, "{\"drops\":[{\"id\":\"minecraft:rotten_flesh\",\"count\":2}]}");
        var event = new AddReloadListenerEvent(null,
                RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        BiologicalLootMatrices.register(event);
        assertEquals(1, event.getListeners().size());
        PreparableReloadListener.PreparationBarrier barrier = new PreparableReloadListener.PreparationBarrier() {
            @Override
            public <T> CompletableFuture<T> wait(T prepared) {
                return CompletableFuture.completedFuture(prepared);
            }
        };
        try (var resources = packs(root)) {
            event.getListeners().getFirst().reload(barrier, resources, InactiveProfiler.INSTANCE,
                    InactiveProfiler.INSTANCE, Runnable::run, Runnable::run).join();
        }
        assertTrue(BiologicalLootMatrices.predict(ZOMBIE).drops().getFirst().stack().is(Items.ROTTEN_FLESH));
        write(root, ZOMBIE, "{\"drops\":[{\"id\":\"minecraft:iron_ingot\",\"count\":7}]}");
        try (var resources = packs(root)) {
            event.getListeners().getFirst().reload(barrier, resources, InactiveProfiler.INSTANCE,
                    InactiveProfiler.INSTANCE, Runnable::run, Runnable::run).join();
        }
        var reloaded = BiologicalLootMatrices.predict(ZOMBIE).drops().getFirst();
        assertTrue(reloaded.stack().is(Items.IRON_INGOT));
        assertEquals(0, BigNumber.valueOf(7).compareTo(reloaded.amountPerInput()));
    }

    @Test
    void invalidOverrideAndAnExplicitEmptyMatrixNeverFallBackToPreviousOrRandomDrops() throws Exception {
        write(root, ZOMBIE, "{\"drops\":[{\"id\":\"minecraft:iron_ingot\",\"count\":7}]}");
        try (var resources = packs(root)) {
            BiologicalLootMatrices.reload(resources, registries());
        }
        assertTrue(BiologicalLootMatrices.predict(ZOMBIE).supported());
        write(root, ZOMBIE, "{\"drops\":[{\"id\":\"minecraft:iron_ingot\",\"count\":0}]}");
        try (var resources = packs(root)) {
            BiologicalLootMatrices.reload(resources, registries());
        }
        assertEquals("fixed_matrix_invalid", BiologicalLootMatrices.predict(ZOMBIE).reason());
        assertTrue(BiologicalLootMatrices.predict(ZOMBIE).drops().isEmpty());
        write(root, ZOMBIE, "{\"drops\":[]}");
        try (var resources = packs(root)) {
            BiologicalLootMatrices.reload(resources, registries());
        }
        assertEquals("fixed_matrix_empty", BiologicalLootMatrices.predict(ZOMBIE).reason());
    }

    @Test
    void predictionViewsCannotMutateTheFixedRegistry() throws Exception {
        write(root, ZOMBIE, "{\"drops\":[{\"id\":\"minecraft:iron_ingot\",\"count\":7}]}");
        try (var resources = packs(root)) {
            BiologicalLootMatrices.reload(resources, registries());
        }
        var first = BiologicalLootMatrices.predict(ZOMBIE);
        first.drops().getFirst().stack().shrink(1);
        first.drops().getFirst().amountPerInput().add(BigNumber.valueOf(100));

        var second = BiologicalLootMatrices.predict(ZOMBIE);
        assertTrue(second.drops().getFirst().stack().is(Items.IRON_INGOT));
        assertEquals(0, BigNumber.valueOf(7).compareTo(second.drops().getFirst().amountPerInput()));
    }

    @Test
    void shippedDataCoversEveryVanillaCaptureTargetAndIncludesRareChoicesExplicitly() {
        try (var resources = packs(Path.of("src/main/resources"))) {
            assertEquals(80, resources.listResources(BiologicalLootMatrices.DIRECTORY,
                    id -> id.getPath().endsWith(".json")).size());
            BiologicalLootMatrices.reload(resources, registries());
        }
        for (BiologicalTarget target : BiologicalCatalog.targets()) {
            if (!target.id().getNamespace().equals("minecraft")) continue;
            String reason = BiologicalLootMatrices.predict(target.id()).reason();
            assertFalse(reason.equals("fixed_matrix_missing") || reason.equals("fixed_matrix_invalid"),
                    target.id() + ": " + reason);
        }
        var zombie = BiologicalLootMatrices.predict(ZOMBIE);
        assertTrue(zombie.drops().stream().anyMatch(drop -> drop.stack().is(Items.IRON_INGOT)));
        assertTrue(BiologicalLootMatrices.predict(ResourceLocation.parse("minecraft:wither_skeleton"))
                .drops().stream().anyMatch(drop -> drop.stack().is(Items.WITHER_SKELETON_SKULL)));
        assertEquals(17, BiologicalLootMatrices.predict(ResourceLocation.parse("minecraft:sheep")).drops().size());
    }

    @Test
    void predictionAdapterDoesNotCreateEntitiesOrReadRandomLootTables() throws Exception {
        try (var source = BiologicalLootSimulator.class.getResourceAsStream("BiologicalLootSimulator.class")) {
            ClassNode node = new ClassNode();
            new ClassReader(source).accept(node, 0);
            for (var method : node.methods) {
                for (var instruction : method.instructions) {
                    if (!(instruction instanceof MethodInsnNode call)) continue;
                    assertFalse(call.owner.startsWith("net/minecraft/world/level/storage/loot/"), call.owner);
                    assertFalse(call.owner.equals("net/minecraft/world/entity/EntityType"), call.owner);
                }
            }
        }
    }

    @Test
    void modStartupRetainsTheProductionMatrixReloadRegistration() throws Exception {
        try (var source = BiologicalLootMatricesTest.class.getClassLoader().getResourceAsStream(
                "com/gugugaga233/dysoncubeprojectaddon/DysonCubeProject.class")) {
            ClassNode node = new ClassNode();
            new ClassReader(source).accept(node, 0);
            boolean registered = false;
            for (var method : node.methods) {
                for (var instruction : method.instructions) {
                    if (instruction instanceof MethodInsnNode call
                            && call.owner.equals("com/gugugaga233/dysoncubeprojectaddon/overhaul/biology/BiologicalLootMatrices")
                            && call.name.equals("register")
                            && call.desc.equals("(Lnet/neoforged/neoforge/event/AddReloadListenerEvent;)V")) {
                        registered = true;
                    }
                }
            }
            assertTrue(registered);
        }
    }
}
