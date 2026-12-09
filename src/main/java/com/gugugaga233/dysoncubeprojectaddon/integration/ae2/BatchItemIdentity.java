package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.stacks.AEItemKey;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Set;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.TagParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

public final class BatchItemIdentity {
    public static final int MAX_TOKEN_LENGTH = 4096;
    private static final String NAMESPACE = "dysoncubeproject_addon";
    private static final String COMPONENT_PATH = "batch_item/";
    private static final Set<String> COMPRESSED_ITEMS = Set.of("compressed_sail", "compressed_beam",
            "compressed_iron_block", "compressed_gold_block", "compressed_netherite_block");

    private BatchItemIdentity() {
    }

    public static boolean isSupportedOutput(AEItemKey key) {
        if (key == null || key.toStack().isDamageableItem()
                || key.toStack().hasCraftingRemainingItem()) return false;
        if (!(key.getItem() instanceof CompressedItem)) return !DysonStorageCellRules.hasCustomComponents(key);
        if (key.getItem().getClass() != CompressedItem.class || !key.getId().getNamespace().equals("dysoncubeproject")
                || !COMPRESSED_ITEMS.contains(key.getId().getPath())
                || CompressedItem.getLevel(key.toStack()).signum() <= 0) return false;
        return key.getReadOnlyStack().getComponentsPatch().entrySet().stream().allMatch(entry ->
                entry.getValue().isPresent() && (entry.getKey() == DCPAttachments.COMPRESSION_LEVEL.get()
                        || entry.getKey() == DCPAttachments.SOLAR_SAIL.get()
                        || entry.getKey() == DCPAttachments.BEAM.get()));
    }

    public static ResourceLocation token(AEItemKey key) {
        if (!isSupportedOutput(key)) throw new IllegalArgumentException("unsupported batch item");
        if (!DysonStorageCellRules.hasCustomComponents(key)) return key.getId();
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        String encoded = HexFormat.of().formatHex(canonical(key.toTag(registries)).getBytes(StandardCharsets.UTF_8));
        if (encoded.length() + COMPONENT_PATH.length() + NAMESPACE.length() + 1 > MAX_TOKEN_LENGTH) {
            throw new IllegalArgumentException("batch item components exceed the identity budget");
        }
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, COMPONENT_PATH + encoded);
    }

    public static AEItemKey resolve(ResourceLocation token) {
        if (token == null || token.toString().length() > MAX_TOKEN_LENGTH) return null;
        if (!token.getNamespace().equals(NAMESPACE) || !token.getPath().startsWith(COMPONENT_PATH)) {
            return BuiltInRegistries.ITEM.getOptional(token).map(AEItemKey::of).orElse(null);
        }
        try {
            byte[] bytes = HexFormat.of().parseHex(token.getPath().substring(COMPONENT_PATH.length()));
            var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
            AEItemKey key = AEItemKey.fromTag(registries,
                    TagParser.parseTag(new String(bytes, StandardCharsets.UTF_8)));
            return isSupportedOutput(key) && token(key).equals(token) ? key : null;
        } catch (Exception invalid) {
            return null;
        }
    }

    private static String canonical(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            return compound.getAllKeys().stream().sorted().map(key -> StringTag.valueOf(key) + ":"
                    + canonical(compound.get(key))).collect(java.util.stream.Collectors.joining(",", "{", "}"));
        }
        if (tag instanceof ListTag list) {
            return list.stream().map(BatchItemIdentity::canonical)
                    .collect(java.util.stream.Collectors.joining(",", "[", "]"));
        }
        return tag.toString();
    }
}
