package com.gugugaga233.dysoncubeprojectaddon;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.util.Objects;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/**
 * 1.20.1 replacement for the 1.21 data-component attachment layer.
 *
 * <p>Forge 1.20.1 has no {@code DataComponentType}. The same logical values
 * therefore live in namespaced item-stack NBT. Compression levels remain
 * decimal {@link BigInteger}s, so no value crosses a primitive or floating
 * point representation.</p>
 */
public final class DCPAttachments {
    private static final String ROOT = "dysoncubeproject_addon";
    private static final String SOLAR_SAIL_KEY = ROOT + ":solar_sail";
    private static final String BEAM_KEY = ROOT + ":beam";
    private static final String COMPRESSION_LEVEL_KEY = ROOT + ":compression_level";
    private static final String AE2_COMPRESSION_TARGET_KEY = ROOT + ":ae2_compression_target";
    private static final String DYSON_AE_CELL_CONTENTS_KEY = ROOT + ":dyson_ae_cell_contents";
    private static final int MAX_CELL_NETWORK_BYTES = 32 * 1024;
    private static final int MAX_CELL_SUMMARY_DISPLAY_CHARS = 256;

    public static final AttachmentKey<Integer> SOLAR_SAIL = new AttachmentKey<>(
            SOLAR_SAIL_KEY, 0, DCPAttachments::officialSolarSails);
    public static final AttachmentKey<Integer> BEAM = new AttachmentKey<>(
            BEAM_KEY, 0, DCPAttachments::officialBeams);
    public static final AttachmentKey<BigInteger> COMPRESSION_LEVEL = new AttachmentKey<>(
            COMPRESSION_LEVEL_KEY, BigInteger.ONE, stack -> {
                CompoundTag tag = stack.getTag();
                if (tag == null || !tag.contains(COMPRESSION_LEVEL_KEY, Tag.TAG_STRING)) {
                    return BigInteger.ONE;
                }
                try {
                    BigInteger value = new BigInteger(tag.getString(COMPRESSION_LEVEL_KEY));
                    return value.signum() < 1 ? BigInteger.ONE : value;
                } catch (NumberFormatException ignored) {
                    return BigInteger.ONE;
                }
            });

    /** Used by the optional AE2 integration; retained as NBT for 1.20.1. */
    public static final AttachmentKey<ItemStack> AE2_COMPRESSION_TARGET = new AttachmentKey<>(
            AE2_COMPRESSION_TARGET_KEY, null, stack -> {
                CompoundTag tag = stack.getTag();
                if (tag == null || !tag.contains(AE2_COMPRESSION_TARGET_KEY, Tag.TAG_COMPOUND)) {
                    return ItemStack.EMPTY;
                }
                return ItemStack.of(tag.getCompound(AE2_COMPRESSION_TARGET_KEY));
            });

    /** Opaque exact-count storage used by the optional AE2 integration. */
    public static final AttachmentKey<CompoundTag> DYSON_AE_CELL_CONTENTS = new AttachmentKey<CompoundTag>(
            DYSON_AE_CELL_CONTENTS_KEY, new CompoundTag(), stack -> {
                CompoundTag tag = stack.getTag();
                return tag != null && tag.contains(DYSON_AE_CELL_CONTENTS_KEY, Tag.TAG_COMPOUND)
                        ? tag.getCompound(DYSON_AE_CELL_CONTENTS_KEY).copy()
                        : new CompoundTag();
            });

    private DCPAttachments() {
    }

    private static int officialSolarSails(ItemStack stack) {
        if (stack.getItem() instanceof org.mob.dysoncubeproject.item.custom.DysonComponentItem component) {
            return component.getSolarSail();
        }
        return 0;
    }

    private static int officialBeams(ItemStack stack) {
        if (stack.getItem() instanceof org.mob.dysoncubeproject.item.custom.DysonComponentItem component) {
            return component.getBeam();
        }
        return 0;
    }

    public static CompoundTag networkCellContents(CompoundTag contents) {
        if (!requiresCellNetworkSummary(contents)) return contents.copy();
        CompoundTag summary = new CompoundTag();
        int typeCount = contents.contains("typeCount")
                ? contents.getInt("typeCount")
                : contents.getList("entries", Tag.TAG_COMPOUND).size();
        String totalDisplay = contents.getString("totalDisplay");
        if (totalDisplay.isEmpty()) totalDisplay = typeCount == 0 ? "0" : "?";
        if (totalDisplay.length() > MAX_CELL_SUMMARY_DISPLAY_CHARS) totalDisplay = "?";
        summary.putInt("typeCount", typeCount);
        summary.putString("totalDisplay", totalDisplay);
        summary.putBoolean("networkSummary", true);
        return summary;
    }

    public static CompoundTag cellShareTag(CompoundTag tag) {
        if (tag == null || !tag.contains(DYSON_AE_CELL_CONTENTS_KEY, Tag.TAG_COMPOUND)) return tag;
        CompoundTag shared = new CompoundTag();
        for (String key : tag.getAllKeys()) {
            if (key.equals(DYSON_AE_CELL_CONTENTS_KEY)) {
                shared.put(key, networkCellContents(tag.getCompound(key)));
            } else {
                shared.put(key, tag.get(key).copy());
            }
        }
        return shared;
    }

    public static boolean blocksCreativeCellUpdate(ItemStack current, ItemStack incoming) {
        CompoundTag receivedTag = incoming.getTag();
        if (receivedTag != null && receivedTag.getCompound(DYSON_AE_CELL_CONTENTS_KEY)
                .getBoolean("networkSummary")) return true;
        CompoundTag existingTag = current.getTag();
        return existingTag != null && existingTag.contains(DYSON_AE_CELL_CONTENTS_KEY, Tag.TAG_COMPOUND)
                && requiresCellNetworkSummary(existingTag.getCompound(DYSON_AE_CELL_CONTENTS_KEY));
    }

    private static boolean requiresCellNetworkSummary(CompoundTag contents) {
        if (contents.getBoolean("networkSummary")) return true;
        try {
            NbtIo.writeUnnamedTag(contents, new DataOutputStream(new OutputStream() {
                private int remaining = MAX_CELL_NETWORK_BYTES;

                @Override
                public void write(int value) throws IOException {
                    reserve(1);
                }

                @Override
                public void write(byte[] values, int offset, int length) throws IOException {
                    reserve(length);
                }

                private void reserve(int length) throws IOException {
                    if (length > remaining) throw new IOException("Dyson cell exceeds its share-tag budget");
                    remaining -= length;
                }
            }));
            return false;
        } catch (IOException exception) {
            return true;
        }
    }

    /** A typed NBT key with a safe default and an optional legacy-item fallback. */
    public static final class AttachmentKey<T> {
        private final String name;
        private final T defaultValue;
        private final Function<ItemStack, T> fallback;

        private AttachmentKey(String name, T defaultValue, Function<ItemStack, T> fallback) {
            this.name = Objects.requireNonNull(name);
            this.defaultValue = defaultValue;
            this.fallback = fallback;
        }

        public T get(ItemStack stack) {
            CompoundTag tag = stack.getTag();
            if (tag == null || !tag.contains(name)) {
                return fallback == null ? defaultValue : fallback.apply(stack);
            }
            if (defaultValue == null && fallback != null) {
                return fallback.apply(stack);
            }
            if (defaultValue instanceof Integer) {
                @SuppressWarnings("unchecked")
                T value = (T) Integer.valueOf(tag.getInt(name));
                return value;
            }
            if (defaultValue instanceof BigInteger) {
                try {
                    @SuppressWarnings("unchecked")
                    T value = (T) new BigInteger(tag.getString(name));
                    return value;
                } catch (NumberFormatException ignored) {
                    return defaultValue;
                }
            }
            if (defaultValue instanceof ItemStack) {
                @SuppressWarnings("unchecked")
                T value = (T) ItemStack.of(tag.getCompound(name));
                return value;
            }
            if (defaultValue instanceof CompoundTag) {
                @SuppressWarnings("unchecked")
                T value = (T) tag.getCompound(name).copy();
                return value;
            }
            return defaultValue;
        }

        public void set(ItemStack stack, T value) {
            CompoundTag tag = stack.getOrCreateTag();
            if (value instanceof Integer integer) {
                tag.putInt(name, integer);
            } else if (value instanceof BigInteger integer) {
                if (integer.signum() < 1) {
                    throw new IllegalArgumentException("Compression level must be at least 1");
                }
                tag.putString(name, integer.toString());
            } else if (value instanceof ItemStack itemStack) {
                tag.put(name, itemStack.save(new CompoundTag()));
            } else if (value instanceof CompoundTag compound) {
                tag.put(name, compound.copy());
            } else {
                throw new IllegalArgumentException("Unsupported attachment value: " + value);
            }
        }
    }
}
