package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.LightningCapability;
import com.mojang.logging.LogUtils;
import com.mojang.brigadier.CommandDispatcher;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;

public final class PlanetaryResourceReport {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();

    private PlanetaryResourceReport() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, String modId) {
        dispatcher.register(Commands.literal(modId)
                .requires(source -> source.hasPermission(4))
                .then(Commands.literal("export_planetary_resources")
                        .requires(source -> source.hasPermission(4))
                        .executes(context -> write(context.getSource(), modId))));
    }

    private static int write(CommandSourceStack source, String modId) {
        var server = source.getServer();
        Instant generatedAt = Instant.now();
        Path relative = Path.of("logs", modId,
                "planetary-resources-" + generatedAt.toString().replace(':', '-').replace('.', '-') + ".json");
        Path output = server.getServerDirectory().toPath().resolve(relative);
        try {
            JsonObject report = new JsonObject();
            report.addProperty("generatedAtUtc", generatedAt.toString());
            report.addProperty("modVersion", ModList.get().getModContainerById(modId)
                    .map(container -> container.getModInfo().getVersion().toString()).orElse("unknown"));
            var scanned = PlanetaryResource.scannedOres(server);
            report.addProperty("scannedWorldgenResourceCount", scanned.size());
            report.add("scannedWorldgenResources", array(scanned));
            report.add("configuration", configuration(PlanetaryResource.ResourceRules.load()));
            boolean lightning = LightningCapability.available();
            long lightningRate = DCPConfig.SPEC.isLoaded() ? DCPConfig.GAS_GIANT_LIGHTNING_PER_RESOURCE.get() : 1L;
            report.addProperty("forgeLightningApiAvailable", lightning);
            report.addProperty("gasGiantLightningPerResourceUnit", lightningRate);
            JsonObject planets = new JsonObject();
            for (PlanetType type : PlanetType.values()) {
                var diagnostic = PlanetaryResource.diagnostics(type, server);
                var preview = diagnostic.preview();
                JsonObject planet = new JsonObject();
                planet.addProperty("category", type.category().name());
                planet.add("colorEligibleNaturalResourceIds", array(diagnostic.colorEligible()));
                planet.add("itemIds", array(preview.items()));
                planet.add("gregTechItemIds", array(diagnostic.gregTechPreview().items()));
                planet.add("fluidIds", array(preview.fluids()));
                planet.add("lightningIds", lightning && lightningRate > 0 ? array(PlanetaryLightning.tiers(type)
                        .stream().map(PlanetaryLightning.Tier::id).toList()) : new JsonArray());
                planets.add(type.id(), planet);
            }
            report.add("planets", planets);
            Files.createDirectories(output.getParent());
            Files.writeString(output, JSON.toJson(report), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            source.sendSuccess(() -> Component.literal(relative.toString()), false);
            return 1;
        } catch (IOException exception) {
            LogUtils.getLogger().warn("Cannot write planetary resource report {}", output, exception);
            source.sendFailure(Component.literal("Cannot write planetary resource report"));
            return 0;
        }
    }

    private static JsonObject configuration(PlanetaryResource.ResourceRules rules) {
        JsonObject json = new JsonObject();
        json.add("oreOverrides", array(rules.oreOverrides()));
        json.add("disabledOres", array(rules.disabledOres()));
        json.add("fluidOverrides", array(rules.fluidOverrides()));
        json.add("fluidTags", array(rules.fluidTags()));
        json.add("disabledFluids", array(rules.disabledFluids()));
        return json;
    }

    private static JsonArray array(Collection<?> entries) {
        JsonArray array = new JsonArray();
        entries.forEach(entry -> array.add(entry.toString()));
        return array;
    }
}
