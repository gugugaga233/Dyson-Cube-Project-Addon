package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.packs;
import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.registries;
import static com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootMatrixTestSupport.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Loads the server biological loot configuration")
class BiologicalLootConfigTest {
    private static final ResourceLocation ZOMBIE = ResourceLocation.parse("minecraft:zombie");
    private static final ResourceLocation SKELETON = ResourceLocation.parse("minecraft:skeleton");
    @TempDir Path root;
    private Path config;
    private Path pack;

    @BeforeEach
    void prepare() throws Exception {
        config = root.resolve("config").resolve(BiologicalLootConfig.FILE_NAME);
        pack = root.resolve("pack");
        write(pack, ZOMBIE, "{\"drops\":[{\"id\":\"minecraft:rotten_flesh\",\"count\":2}]}");
        write(pack, SKELETON, "{\"drops\":[{\"id\":\"minecraft:bone\",\"count\":3}]}");
        BiologicalLootMatrices.configure(config.getParent());
    }

    @AfterEach
    void reset() {
        BiologicalLootMatrices.configure(null);
        BiologicalLootMatrices.reload(ResourceManager.Empty.INSTANCE, registries());
    }

    @Test
    void createsEditableFileWithoutChangingAnyDefaultDrops() throws Exception {
        reload();

        assertTrue(Files.isRegularFile(config));
        var generated = JsonParser.parseString(Files.readString(config)).getAsJsonObject();
        assertTrue(generated.getAsJsonObject("entities").isEmpty());
        assertTrue(generated.has("_example"));
        assertDrop(ZOMBIE, Items.ROTTEN_FLESH, 2);
        assertDrop(SKELETON, Items.BONE, 3);
    }

    @Test
    void overridesOnlyConfiguredEntitiesAndCanAddOneWithoutADatapackMatrix() throws Exception {
        String contents = """
                {"format_version":1,"entities":{
                "minecraft:zombie":{"drops":[{"id":"minecraft:iron_ingot","count":7}]},
                "minecraft:enderman":{"drops":[{"id":"minecraft:diamond","count":4}]}}}
                """;
        configure(contents);
        reload();

        assertDrop(ZOMBIE, Items.IRON_INGOT, 7);
        assertDrop(SKELETON, Items.BONE, 3);
        assertDrop(ResourceLocation.parse("minecraft:enderman"), Items.DIAMOND, 4);
        assertEquals(contents, Files.readString(config));
    }

    @Test
    void explicitEmptyListDisablesOnlyItsEntityAndNeverSamplesFallbackLoot() throws Exception {
        configure("{\"format_version\":1,\"entities\":{\"minecraft:zombie\":{\"drops\":[]}}}");
        reload();

        assertFalse(BiologicalLootMatrices.predict(ZOMBIE).supported());
        assertEquals("fixed_matrix_empty", BiologicalLootMatrices.predict(ZOMBIE).reason());
        assertDrop(SKELETON, Items.BONE, 3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.5", "\"2\"", "1e100"})
    void invalidYieldDisablesItsEntityWithoutClearingOtherDefaults(String count) throws Exception {
        configure("{\"format_version\":1,\"entities\":{\"minecraft:zombie\":{\"drops\":["
                + "{\"id\":\"minecraft:iron_ingot\",\"count\":" + count + "}]}}}");
        reload();

        assertFalse(BiologicalLootMatrices.predict(ZOMBIE).supported());
        assertEquals("fixed_matrix_invalid", BiologicalLootMatrices.predict(ZOMBIE).reason());
        assertDrop(SKELETON, Items.BONE, 3);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"drops\":[{\"id\":\"missingmod:unknown\"}]}",
            "{\"drops\":[{\"id\":\"minecraft:air\"}]}",
            "{\"drops\":[{\"id\":\"minecraft:iron_ingot\"},{\"id\":\"minecraft:iron_ingot\"}]}",
            "{\"drops\":[{\"id\":\"minecraft:tipped_arrow\",\"components\":{\"minecraft:potion_contents\":false}}]}"
    })
    void invalidItemDefinitionsAreIsolatedFromOtherConfiguredEntities(String definition) throws Exception {
        configure("{\"format_version\":1,\"entities\":{\"minecraft:zombie\":" + definition
                + ",\"minecraft:skeleton\":{\"drops\":[{\"id\":\"minecraft:diamond\",\"count\":5}]}}}");
        reload();

        assertEquals("fixed_matrix_invalid", BiologicalLootMatrices.predict(ZOMBIE).reason());
        assertDrop(SKELETON, Items.DIAMOND, 5);
    }

    @Test
    void itemComponentsAndDefaultCountSurviveConfigDecoding() throws Exception {
        configure("""
                {"format_version":1,"entities":{"minecraft:skeleton":{"drops":[{
                "id":"minecraft:tipped_arrow","components":{
                "minecraft:potion_contents":{"potion":"minecraft:poison"}}}]}}}
                """);
        reload();

        assertDrop(SKELETON, Items.TIPPED_ARROW, 1);
        var drop = BiologicalLootMatrices.predict(SKELETON).drops().getFirst();
        assertEquals(ResourceLocation.parse("minecraft:poison"),
                drop.stack().get(DataComponents.POTION_CONTENTS).potion().orElseThrow().unwrapKey().orElseThrow().location());
    }

    @Test
    void unknownOrMalformedEntityIdsDoNotDisableValidEntries() throws Exception {
        configure("""
                {"format_version":1,"entities":{
                "missingmod:unknown":{"drops":[]},"not an entity":{},
                "minecraft:zombie":{"drops":[{"id":"minecraft:iron_ingot","count":7}]}}}
                """);
        reload();

        assertDrop(ZOMBIE, Items.IRON_INGOT, 7);
        assertDrop(SKELETON, Items.BONE, 3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "[]", "{\"format_version\":2,\"entities\":{}}",
            "{\"format_version\":1,\"entities\":[]}"})
    void brokenWholeFileKeepsThePreviouslyLoadedSnapshot(String contents) throws Exception {
        configure("{\"format_version\":1,\"entities\":{\"minecraft:zombie\":{\"drops\":["
                + "{\"id\":\"minecraft:iron_ingot\",\"count\":7}]}}}");
        reload();
        configure(contents);
        reload();

        assertDrop(ZOMBIE, Items.IRON_INGOT, 7);
        assertDrop(SKELETON, Items.BONE, 3);
        assertEquals(contents, Files.readString(config));
    }

    @Test
    void oversizedFileKeepsThePreviouslyLoadedSnapshotWithoutRewritingTheFile() throws Exception {
        configure("{\"format_version\":1,\"entities\":{\"minecraft:zombie\":{\"drops\":["
                + "{\"id\":\"minecraft:iron_ingot\",\"count\":7}]}}}");
        reload();
        String oversized = " ".repeat(4 * 1024 * 1024) + "{\"format_version\":1,\"entities\":{}}";
        configure(oversized);
        reload();

        assertDrop(ZOMBIE, Items.IRON_INGOT, 7);
        assertDrop(SKELETON, Items.BONE, 3);
        assertEquals(oversized, Files.readString(config));
    }

    @Test
    void removingAnOverrideRestoresDatapackDefaultsAndPredictionNeverReadsTheFile() throws Exception {
        configure("{\"format_version\":1,\"entities\":{\"minecraft:zombie\":{\"drops\":["
                + "{\"id\":\"minecraft:iron_ingot\",\"count\":7}]}}}");
        reload();
        Files.delete(config);
        for (int index = 0; index < 100; index++) assertDrop(ZOMBIE, Items.IRON_INGOT, 7);
        assertFalse(Files.exists(config));

        reload();

        assertTrue(Files.isRegularFile(config));
        assertDrop(ZOMBIE, Items.ROTTEN_FLESH, 2);
        assertDrop(SKELETON, Items.BONE, 3);
    }

    @Test
    void registeredServerReloadPipelineReadsConfigChanges() throws Exception {
        reload();
        var event = new AddReloadListenerEvent(null,
                RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        BiologicalLootMatrices.register(event);
        PreparableReloadListener.PreparationBarrier barrier = new PreparableReloadListener.PreparationBarrier() {
            @Override
            public <Value> CompletableFuture<Value> wait(Value prepared) {
                return CompletableFuture.completedFuture(prepared);
            }
        };
        configure("{\"format_version\":1,\"entities\":{\"minecraft:zombie\":{\"drops\":["
                + "{\"id\":\"minecraft:iron_ingot\",\"count\":7}]}}}");
        assertDrop(ZOMBIE, Items.ROTTEN_FLESH, 2);
        try (var resources = packs(pack)) {
            event.getListeners().getFirst().reload(barrier, resources, InactiveProfiler.INSTANCE,
                    InactiveProfiler.INSTANCE, Runnable::run, Runnable::run).join();
        }
        assertDrop(ZOMBIE, Items.IRON_INGOT, 7);
    }

    @Test
    void modInitializationConnectsTheRealConfigDirectory() throws Exception {
        try (var source = getClass().getClassLoader().getResourceAsStream(
                "com/gugugaga233/dysoncubeprojectaddon/DysonCubeProject.class")) {
            var node = new ClassNode();
            new ClassReader(source).accept(node, 0);
            boolean connected = false;
            for (var method : node.methods) {
                if (!method.name.equals("<init>")) continue;
                for (var instruction : method.instructions) {
                    if (instruction instanceof MethodInsnNode call
                            && call.owner.endsWith("/BiologicalLootMatrices") && call.name.equals("configure")
                            && call.desc.equals("(Ljava/nio/file/Path;)V")) connected = true;
                }
            }
            assertTrue(connected);
        }
    }

    private void configure(String contents) throws Exception {
        Files.createDirectories(config.getParent());
        Files.writeString(config, contents);
    }

    private void reload() throws Exception {
        try (var resources = packs(pack)) {
            BiologicalLootMatrices.reload(resources, registries());
        }
    }

    private static void assertDrop(ResourceLocation entity, net.minecraft.world.item.Item item, long count) {
        var result = BiologicalLootMatrices.predict(entity);
        assertTrue(result.supported());
        assertEquals(1, result.drops().size());
        assertTrue(result.drops().getFirst().stack().is(item));
        assertEquals(0, BigNumber.valueOf(count).compareTo(result.drops().getFirst().amountPerInput()));
    }
}
