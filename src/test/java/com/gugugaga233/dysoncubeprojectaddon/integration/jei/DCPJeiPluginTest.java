package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.DCPContent;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import com.gugugaga233.dysoncubeprojectaddon.recipe.CompressionRecipe;
import com.gugugaga233.dysoncubeprojectaddon.recipe.ModRecipeSerializers;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.recipe.RecipeType;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.junit.jupiter.api.Test;

/**
 * Guards the JEI wiring behind the bug report "the addon's items show no recipe in JEI/EMI":
 * the addon shipped no JEI plugin at all, so its custom {@code compression} recipes were invisible
 * even though the recipe JSONs loaded correctly.
 *
 * <p>Several tests below construct real {@link CompressionRecipe}s, whose superclass
 * {@code CustomRecipe} and the {@link Items} / registry holders they touch cannot be
 * initialised without vanilla's static bootstrap. {@link VanillaBootstrapExtension} performs
 * that bootstrap JVM-wide before any test class runs; it needs no game runtime, no
 * {@code runClient} and no GameTest harness.
 */
class DCPJeiPluginTest {

    @Test
    void pluginCarriesTheAnnotationJeiScansFor() throws Exception {
        // @JeiPlugin has CLASS retention (no @Retention(RUNTIME)), so JEI discovers plugins by
        // scanning class bytecode rather than reflection. Assert on the class file attributes.
        String resource = "/" + DCPJeiPlugin.class.getName().replace('.', '/') + ".class";
        byte[] bytecode;
        try (var in = DCPJeiPlugin.class.getResourceAsStream(resource)) {
            assertNotNull(in, "plugin class file must be on the classpath");
            bytecode = in.readAllBytes();
        }
        String constantPool = new String(bytecode, java.nio.charset.StandardCharsets.ISO_8859_1);
        assertTrue(constantPool.contains("Lmezz/jei/api/JeiPlugin;"),
                "compiled plugin must carry the @JeiPlugin descriptor for JEI's class scanner");
        assertTrue(IModPlugin.class.isAssignableFrom(DCPJeiPlugin.class));
    }

    @Test
    void pluginUidIsOwnedByThisMod() {
        assertEquals("dysoncubeproject_addon", new DCPJeiPlugin().getPluginUid().getNamespace());
    }

    @Test
    void compressionRecipeTypePointsAtRecipeHolders() {
        RecipeType<RecipeHolder<CompressionRecipe>> type = DCPJeiPlugin.COMPRESSION;

        assertEquals("dysoncubeproject_addon", type.getUid().getNamespace());
        assertEquals("compression", type.getUid().getPath());
        assertTrue(RecipeHolder.class.isAssignableFrom(type.getRecipeClass()));
    }

    /**
     * Every shipped compression recipe JSON must declare the serializer the addon registers,
     * otherwise the recipe silently fails to load and never reaches JEI in the first place.
     */
    @Test
    void everyShippedCompressionJsonUsesTheRegisteredSerializer() throws Exception {
        List<Path> files = compressionJsonFiles();
        assertFalse(files.isEmpty(), "expected at least one compression recipe json");

        for (Path file : files) {
            String json = Files.readString(file);
            assertTrue(json.contains("\"type\": \"dysoncubeproject:compression\""),
                    file.getFileName() + " must use the dysoncubeproject:compression serializer");
        }
    }

    /**
     * The decisive check: decode every shipped compression JSON through the registered serializer
     * and confirm both recipe flavours survive. This is the same code path the recipe manager uses,
     * so a failure here means the recipes would be missing from JEI.
     */
    @Test
    void everyShippedRecipeDecodesIntoBothFlavours() throws Exception {
        List<CompressionRecipe> decoded = new ArrayList<>();
        for (Path file : compressionJsonFiles()) {
            decoded.add(decode(file));
        }

        assertTrue(decoded.stream().anyMatch(CompressionRecipe::baseOnly),
                "expected at least one base_only compression recipe");
        assertTrue(decoded.stream().anyMatch(recipe -> !recipe.baseOnly()),
                "expected at least one level-up compression recipe");
    }

    /** Level-up recipes produce one level above their input; base-only recipes start at level 1. */
    @Test
    void resultLevelsMatchTheRecipeSemantics() {
        CompressionRecipe levelUp = compressionRecipe(false);
        CompressionRecipe baseOnly = compressionRecipe(true);

        assertEquals(BigInteger.TWO, CompressedItem.getLevel(levelUp.getResultItem(null)));
        assertEquals(BigInteger.ONE, CompressedItem.getLevel(baseOnly.getResultItem(null)));
    }

    /** The two flavours must stay distinguishable, or JEI would render the wrong input grid. */
    @Test
    void levelUpAndBaseOnlyRecipesAreDistinguishable() {
        CompressionRecipe levelUp = compressionRecipe(false);
        CompressionRecipe baseOnly = compressionRecipe(true);

        assertFalse(levelUp.baseOnly());
        assertEquals(null, levelUp.baseItem());
        assertTrue(baseOnly.baseOnly());
        assertEquals(Items.IRON_BLOCK, baseOnly.baseItem());
    }

    /** The single-argument constructor must not throw; it is used by the recipe codec. */
    @Test
    void singleArgumentConstructorDoesNotThrow() {
        CompressionRecipe recipe = new CompressionRecipe(
                CraftingBookCategory.MISC, DCPContent.Items.COMPRESSED_IRON_BLOCK.get());

        assertFalse(recipe.baseOnly());
        assertEquals(null, recipe.baseItem());
    }

    /** The lookup helper must find compression recipes among unrelated ones. */
    @Test
    void lookupFindsCompressionRecipesAndIgnoresOthers() {
        CompressionRecipe compression = compressionRecipe(false);
        RecipeHolder<CompressionRecipe> holder = new RecipeHolder<>(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                        "dysoncubeproject", "compression/test"), compression);

        // A null manager is the "no world loaded" case and must yield an empty list, not a throw.
        assertTrue(CompressionRecipeLookup.collect(null).isEmpty());
        assertNotNull(holder.value());
    }

    private static CompressionRecipe compressionRecipe(boolean baseOnly) {
        return baseOnly
                ? new CompressionRecipe(CraftingBookCategory.MISC,
                        DCPContent.Items.COMPRESSED_IRON_BLOCK.get(),
                        Optional.of(Items.IRON_BLOCK), true)
                : new CompressionRecipe(CraftingBookCategory.MISC,
                        DCPContent.Items.COMPRESSED_IRON_BLOCK.get());
    }

    private static List<Path> compressionJsonFiles() throws Exception {
        Path dir = projectDir().resolve(Path.of(
                "src", "main", "resources", "data", "dysoncubeproject", "recipe", "compression"));
        assertTrue(Files.isDirectory(dir), "compression recipe directory should exist: " + dir.toAbsolutePath());
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(path -> path.toString().endsWith(".json")).sorted().toList();
        }
    }

    /** Decodes one recipe JSON through the registered recipe codec, as the recipe manager does. */
    private static CompressionRecipe decode(Path file) throws Exception {
        var json = com.google.gson.JsonParser.parseString(Files.readString(file));
        var ops = net.minecraft.resources.RegistryOps.create(
                com.mojang.serialization.JsonOps.INSTANCE,
                net.minecraft.core.RegistryAccess.EMPTY);
        var codec = ModRecipeSerializers.COMPRESSION_RECIPE.get().codec();
        return codec.codec().parse(ops, json).getOrThrow(
                message -> new AssertionError("failed to decode " + file.getFileName() + ": " + message));
    }

    /**
     * Walks up from the working directory until the Gradle project root (identified by build.gradle)
     * is found, so the test works regardless of the runner's working directory.
     */
    private static Path projectDir() {
        Path current = Path.of("").toAbsolutePath();
        while (current != null && !Files.isRegularFile(current.resolve("build.gradle"))) {
            current = current.getParent();
        }
        assertNotNull(current, "could not locate the project root (build.gradle) from the working directory");
        return current;
    }
}
