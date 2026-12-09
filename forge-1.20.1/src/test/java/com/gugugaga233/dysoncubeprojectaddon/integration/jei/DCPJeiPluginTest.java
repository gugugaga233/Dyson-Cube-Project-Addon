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
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.constants.VanillaTypes;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.core.NonNullList;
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
    private static final Item COMPRESSED = com.gugugaga233.dysoncubeprojectaddon.TestItems.compressed("jei_compressed");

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
    void compressionRecipeTypePointsAtRecipes() {
        RecipeType<CompressionRecipe> type = DCPJeiPlugin.COMPRESSION;

        assertEquals("dysoncubeproject_addon", type.getUid().getNamespace());
        assertEquals("compression", type.getUid().getPath());
        assertEquals(CompressionRecipe.class, type.getRecipeClass());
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
                CraftingBookCategory.MISC, COMPRESSED);

        assertFalse(recipe.baseOnly());
        assertEquals(null, recipe.baseItem());
    }

    /** The lookup helper must find compression recipes among unrelated ones. */
    @Test
    void lookupFindsCompressionRecipesAndIgnoresOthers() {
        CompressionRecipe compression = compressionRecipe(false);
        var unrelated = new ShapelessRecipe(new ResourceLocation("test", "unrelated"), "",
                CraftingBookCategory.MISC, new ItemStack(Items.DIAMOND),
                NonNullList.of(Ingredient.EMPTY, Ingredient.of(Items.COAL)));
        RecipeManager manager = new RecipeManager();
        manager.replaceRecipes(List.of(unrelated, compression));

        // A null manager is the "no world loaded" case and must yield an empty list, not a throw.
        assertTrue(CompressionRecipeLookup.collect(null).isEmpty());
        assertEquals(List.of(compression), CompressionRecipeLookup.collect(manager));
        org.junit.jupiter.api.Assertions.assertSame(compression, CompressionRecipeLookup.collect(manager).get(0));
    }

    @Test
    void jeiFocusFollowsExactHighLevelInBothDirectionsAndStopsAfterRecipeRemoval() {
        var first = new CompressionRecipe(new ResourceLocation("test", "first"), CraftingBookCategory.MISC,
                COMPRESSED, Optional.of(Items.IRON_BLOCK), true);
        var next = compressionRecipe(false);
        var manager = new RecipeManager();
        manager.replaceRecipes(List.of(first, next));
        var plugin = new CompressionRecipeManagerPlugin(() -> CompressionRecipeLookup.collect(manager));
        var high = CompressedItem.withLevel(COMPRESSED, BigInteger.valueOf(1000));
        assertEquals(List.of(DCPJeiPlugin.COMPRESSION), plugin.getRecipeTypes(focus(high, RecipeIngredientRole.OUTPUT)));
        assertEquals(List.of(DCPJeiPlugin.COMPRESSION), plugin.getRecipeTypes(focus(high, RecipeIngredientRole.INPUT)));
        assertFalse(CompressionRecipeFocus.matches(first, high, RecipeIngredientRole.OUTPUT));
        assertTrue(CompressionRecipeFocus.matches(first, first.getResultItem(null), RecipeIngredientRole.OUTPUT));
        assertFalse(CompressionRecipeFocus.matches(next, first.getResultItem(null), RecipeIngredientRole.OUTPUT));

        var input = CompressionRecipeFocus.input(next, high, RecipeIngredientRole.OUTPUT);
        assertEquals(BigInteger.valueOf(999), CompressedItem.getLevel(input));
        assertTrue(ItemStack.matches(high, CompressionRecipeFocus.output(next, input)));
        assertEquals(BigInteger.valueOf(1001), CompressedItem.getLevel(CompressionRecipeFocus.output(next, high)));

        manager.replaceRecipes(List.of(first));
        assertTrue(plugin.getRecipeTypes(focus(high, RecipeIngredientRole.OUTPUT)).isEmpty());
        assertEquals(List.of(DCPJeiPlugin.COMPRESSION),
                plugin.getRecipeTypes(focus(first.getResultItem(null), RecipeIngredientRole.OUTPUT)));
    }

    private static IFocus<ItemStack> focus(ItemStack stack, RecipeIngredientRole role) {
        return new IFocus<>() {
            @Override
            public RecipeIngredientRole getRole() {
                return role;
            }

            @Override
            public ITypedIngredient<ItemStack> getTypedValue() {
                return new ITypedIngredient<>() {
                    @Override
                    public IIngredientType<ItemStack> getType() {
                        return VanillaTypes.ITEM_STACK;
                    }

                    @Override
                    public ItemStack getIngredient() {
                        return stack;
                    }
                };
            }

            @Override
            public <Type> Optional<IFocus<Type>> checkedCast(IIngredientType<Type> type) {
                return Optional.empty();
            }
        };
    }

    private static CompressionRecipe compressionRecipe(boolean baseOnly) {
        return baseOnly
                ? new CompressionRecipe(CraftingBookCategory.MISC,
                        COMPRESSED,
                        Optional.of(Items.IRON_BLOCK), true)
                : new CompressionRecipe(CraftingBookCategory.MISC,
                        COMPRESSED);
    }

    private static List<Path> compressionJsonFiles() throws Exception {
        Path dir = projectDir().resolve(Path.of(
                "src", "main", "resources", "data", "dysoncubeproject", "recipes", "compression"));
        assertTrue(Files.isDirectory(dir), "compression recipe directory should exist: " + dir.toAbsolutePath());
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(path -> path.toString().endsWith(".json")).sorted().toList();
        }
    }

    /** Decodes one recipe JSON through the registered recipe codec, as the recipe manager does. */
    private static CompressionRecipe decode(Path file) throws Exception {
        var json = com.google.gson.JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        var serializer = new ModRecipeSerializers.CompressionRecipeSerializer(id ->
                id.getNamespace().equals("dysoncubeproject") && id.getPath().startsWith("compressed_")
                        ? COMPRESSED : net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id));
        return serializer.fromJson(new ResourceLocation("test", file.getFileName().toString().replace(".json", "")), json);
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
