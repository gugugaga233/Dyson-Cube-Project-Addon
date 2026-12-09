package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.stacks.AEItemKey;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.regex.Pattern;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;

public final class BatchItemIdentity {
    private static final String NAMESPACE = "dysoncubeproject_addon";
    private static final String PATH = "batch_item/";
    private static final String LEVEL = NAMESPACE + ":compression_level";
    private static final Set<String> COMPRESSION_TAGS = Set.of(LEVEL, NAMESPACE + ":solar_sail", NAMESPACE + ":beam");
    static final int MAX_TOKEN_LENGTH = 4096;
    private static final Pattern VALID_LEVEL = Pattern.compile("[1-9][0-9]{0,1023}");

    private BatchItemIdentity() {
    }

    public static boolean supported(AEItemKey key) {
        if (key == null) return false;
        var stack = key.getReadOnlyStack();
        if (stack.isDamageableItem() || stack.hasCraftingRemainingItem()) return false;
        return !key.hasTag() || isSupportedCompression(key);
    }

    static boolean isSupportedCompression(AEItemKey key) {
        if (key.getItem().getClass() != CompressedItem.class || !key.getId().getNamespace().equals("dysoncubeproject")) {
            return false;
        }
        CompoundTag tag = key.getTag();
        if (tag == null || !tag.contains(LEVEL, Tag.TAG_STRING)) return false;
        for (String name : tag.getAllKeys()) {
            if (!COMPRESSION_TAGS.contains(name) || !tag.contains(name, name.equals(LEVEL) ? Tag.TAG_STRING : Tag.TAG_INT)) {
                return false;
            }
        }
        return VALID_LEVEL.matcher(tag.getString(LEVEL)).matches();
    }

    public static boolean supportsCellKey(AEItemKey key) {
        return !key.hasTag() || isSupportedCompression(key);
    }

    public static ResourceLocation token(AEItemKey key) {
        if (!key.hasTag()) return key.getId();
        if (!isSupportedCompression(key)) throw new IllegalArgumentException("unsupported batch item tag");
        CompoundTag tag = key.toTag();
        String encoded = HexFormat.of().formatHex(canonical(tag).getBytes(StandardCharsets.UTF_8));
        ResourceLocation token = new ResourceLocation(NAMESPACE, PATH + encoded);
        if (token.toString().length() > MAX_TOKEN_LENGTH) throw new IllegalArgumentException("batch item tag too large");
        return token;
    }

    public static AEItemKey resolve(ResourceLocation token) {
        if (token == null || token.toString().length() > MAX_TOKEN_LENGTH) return null;
        if (!token.getNamespace().equals(NAMESPACE) || !token.getPath().startsWith(PATH)) {
            return BuiltInRegistries.ITEM.getOptional(token).map(AEItemKey::of).orElse(null);
        }
        try {
            byte[] bytes = HexFormat.of().parseHex(token.getPath().substring(PATH.length()));
            AEItemKey key = AEItemKey.fromTag(TagParser.parseTag(new String(bytes, StandardCharsets.UTF_8)));
            return key != null && isSupportedCompression(key) && token(key).equals(token) ? key : null;
        } catch (Exception invalid) {
            return null;
        }
    }

    private static String canonical(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            return compound.getAllKeys().stream().sorted().map(name -> StringTag.valueOf(name) + ":"
                    + canonical(compound.get(name))).collect(Collectors.joining(",", "{", "}"));
        }
        return tag.toString();
    }
}
