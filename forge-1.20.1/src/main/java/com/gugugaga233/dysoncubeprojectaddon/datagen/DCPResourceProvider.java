package com.gugugaga233.dysoncubeprojectaddon.datagen;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;

/** Preserves hand-authored resources alongside the registry-backed generators. */
public final class DCPResourceProvider implements DataProvider {
    private static final Set<String> BASE_RECIPES = Set.of("beam", "beam_package", "solar_sail",
            "solar_sail_package", "em_railejector_controller", "ray_receiver_controller");
    private static final Set<String> BASE_BLOCKS = Set.of("multiblock_structure",
            "em_railejector_controller", "ray_receiver_controller");
    private static final Set<String> REGISTERED_BLOCKS = Set.of("multiblock_structure",
            "em_railejector_controller", "ray_receiver_controller", "dyson_hub", "black_hole_amplifier",
            "cosmic_mining_hub", "laser_energy_input_port", "bignumber_energy_output_port",
            "mining_item_output_port", "mining_fluid_output_port", "ore_processing_hub");
    private final Path source;
    private final Path output;

    public DCPResourceProvider(PackOutput output, Path source) {
        this.source = source.toAbsolutePath().normalize();
        this.output = output.getOutputFolder();
    }

    @Override
    public CompletableFuture<?> run(CachedOutput cache) {
        List<CompletableFuture<?>> tasks = new ArrayList<>();
        try (var files = Files.walk(source)) {
            for (Path file : files.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".json")).toList()) {
                Path relative = source.relativize(file);
                String key = relative.toString().replace('\\', '/');
                if (!(key.startsWith("data/") || key.startsWith("assets/")) || generatedElsewhere(key)) continue;
                var json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
                tasks.add(DataProvider.saveStable(cache, json, output.resolve(relative)));
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot read datagen resource templates: " + source, exception);
        }
        return CompletableFuture.allOf(tasks.toArray(CompletableFuture<?>[]::new));
    }

    private static boolean generatedElsewhere(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1, path.length() - 5);
        return path.startsWith("assets/dysoncubeproject/lang/")
                || (path.startsWith("assets/dysoncubeproject/blockstates/") && BASE_BLOCKS.contains(name))
                || (path.startsWith("data/dysoncubeproject/recipes/") && BASE_RECIPES.contains(name))
                || (path.startsWith("data/dysoncubeproject/loot_tables/blocks/") && REGISTERED_BLOCKS.contains(name))
                || path.equals("data/minecraft/tags/blocks/mineable/pickaxe.json");
    }

    @Override
    public String getName() { return "Dyson hand-authored models and data"; }
}
