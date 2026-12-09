package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

final class BiologicalLootConfig {
    static final String FILE_NAME = "dysoncubeproject-biological-loot.json";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_FILE_BYTES = 4 * 1024 * 1024;
    private static final String DEFAULT_CONFIG = """
            {
              "format_version": 1,
              "_说明": "按实体ID配置固定掉落候选。entities留空沿用数据包；修改后执行/reload。一个蛋只产出玩家选中的候选，不是随机抽取或全部产出。",
              "entities": {},
              "_example": {
                "minecraft:zombie": {
                  "drops": [
                    { "id": "minecraft:rotten_flesh", "count": 4 },
                    { "id": "minecraft:iron_ingot", "count": 1 }
                  ]
                }
              }
            }
            """;
    private final Path file;

    BiologicalLootConfig(Path file) {
        this.file = file.toAbsolutePath().normalize();
    }

    boolean apply(Map<ResourceLocation, BiologicalLootSimulator.Result> matrices,
                  HolderLookup.Provider registries) {
        try {
            ensureFile();
            if (Files.size(file) > MAX_FILE_BYTES) throw new IllegalArgumentException("Config exceeds 4 MiB");
            String contents;
            try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                StringBuilder buffer = new StringBuilder();
                char[] chunk = new char[8192];
                int characters;
                while ((characters = reader.read(chunk)) != -1) {
                    if (buffer.length() > MAX_FILE_BYTES - characters) {
                        throw new IllegalArgumentException("Config exceeds read budget");
                    }
                    buffer.append(chunk, 0, characters);
                }
                contents = buffer.toString();
            }
            var encoded = JsonParser.parseString(contents);
            if (!encoded.isJsonObject()) throw new IllegalArgumentException("Config must be an object");
            JsonObject root = encoded.getAsJsonObject();
            var version = root.get("format_version");
            if (version == null || !version.isJsonPrimitive() || !version.getAsJsonPrimitive().isNumber()
                    || version.getAsBigDecimal().intValueExact() != 1) {
                throw new IllegalArgumentException("Unsupported format_version; expected 1");
            }
            if (!root.has("entities") || !root.get("entities").isJsonObject()) {
                throw new IllegalArgumentException("Config requires an entities object");
            }
            for (var entry : root.getAsJsonObject("entities").entrySet()) {
                ResourceLocation entity = ResourceLocation.tryParse(entry.getKey());
                if (entity == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(entity)) {
                    LOGGER.warn("Ignoring biological loot config {} entry for unknown entity {}", file, entry.getKey());
                    continue;
                }
                try {
                    var drops = BiologicalLootMatrices.decode(entry.getValue(), registries);
                    matrices.put(entity, drops.isEmpty()
                            ? BiologicalLootSimulator.Result.failure("fixed_matrix_empty")
                            : BiologicalLootSimulator.Result.success(drops));
                } catch (RuntimeException invalid) {
                    LOGGER.warn("Invalid biological loot config {} entry {}; eggs will be preserved", file, entity, invalid);
                    matrices.put(entity, BiologicalLootSimulator.Result.failure("fixed_matrix_invalid"));
                }
            }
            return true;
        } catch (IOException | RuntimeException invalid) {
            LOGGER.warn("Cannot load biological loot config {}; keeping previously loaded matrices", file, invalid);
            return false;
        }
    }

    private void ensureFile() throws IOException {
        if (Files.exists(file)) return;
        Files.createDirectories(file.getParent());
        try {
            Files.writeString(file, DEFAULT_CONFIG, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (FileAlreadyExistsException existing) {
        }
    }
}
