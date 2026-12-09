package com.gugugaga233.dysoncubeprojectaddon.datagen;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.data.DataGenerator;
import net.minecraftforge.common.data.LanguageProvider;

/** Emits every translation in each shipped locale, including the guidebook pages. */
public final class DCPLangItemProvider extends LanguageProvider {
    private final String modId;
    private final String locale;

    public DCPLangItemProvider(DataGenerator generator, String modId, String locale) {
        super(generator.getPackOutput(), modId, locale);
        this.modId = modId;
        this.locale = locale;
    }

    @Override
    protected void addTranslations() {
        Path root = Path.of(System.getProperty("dcp.datagen.source", "src/main/resources"));
        Path source = root.resolve("assets").resolve(modId).resolve("lang").resolve(locale + ".json");
        try {
            var entries = JsonParser.parseString(Files.readString(source, StandardCharsets.UTF_8)).getAsJsonObject();
            entries.entrySet().forEach(entry -> add(entry.getKey(), entry.getValue().getAsString()));
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot read locale " + source, exception);
        }
    }
}
