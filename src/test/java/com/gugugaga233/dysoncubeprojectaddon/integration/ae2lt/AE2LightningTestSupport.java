package com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyType;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class AE2LightningTestSupport {
    private static final AEKeyType TYPE = new TestKeyType();
    private static final Map<PlanetaryLightningResource, AEKey> KEYS = createKeys();

    private AE2LightningTestSupport() {
    }

    public static Scope install() {
        return install(KEYS, null);
    }

    public static Scope withoutMod() {
        return install(Map.of(), null);
    }

    public static AEKey key(PlanetaryLightningResource resource) {
        return KEYS.get(resource);
    }

    public static AEKey impostor(PlanetaryLightningResource resource) {
        return new TestKey(resource) {};
    }

    public static AEKey wrongType(PlanetaryLightningResource resource) {
        return new TestKey(resource, new TestKeyType(ResourceLocation.parse("other:lightning")));
    }

    @SuppressWarnings("unchecked")
    public static Scope installFromJar(Path jar) throws Exception {
        URLClassLoader loader = new URLClassLoader(new java.net.URL[] {jar.toUri().toURL()},
                AE2LightningResourceKeys.class.getClassLoader());
        try {
            Method discover = AE2LightningResourceKeys.class.getDeclaredMethod("discover", ClassLoader.class);
            discover.setAccessible(true);
            var keys = (Map<PlanetaryLightningResource, AEKey>) discover.invoke(null, loader);
            if (keys.size() != PlanetaryLightningResource.values().length) {
                throw new IllegalStateException("The installed LightningApi did not supply both native keys");
            }
            return install(keys, loader);
        } catch (Exception | Error exception) {
            loader.close();
            throw exception;
        }
    }

    private static Map<PlanetaryLightningResource, AEKey> createKeys() {
        Map<PlanetaryLightningResource, AEKey> keys = new EnumMap<>(PlanetaryLightningResource.class);
        for (PlanetaryLightningResource resource : PlanetaryLightningResource.values()) {
            keys.put(resource, new TestKey(resource));
        }
        return Map.copyOf(keys);
    }

    private static Scope install(Map<PlanetaryLightningResource, AEKey> keys, URLClassLoader loader) {
        try {
            Field field = AE2LightningResourceKeys.class.getDeclaredField("nativeKeys");
            field.setAccessible(true);
            Object previous = field.get(null);
            field.set(null, keys);
            return new Scope(field, previous, loader);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public static final class Scope implements AutoCloseable {
        private final Field field;
        private final Object previous;
        private final URLClassLoader loader;
        private boolean closed;

        private Scope(Field field, Object previous, URLClassLoader loader) {
            this.field = field;
            this.previous = previous;
            this.loader = loader;
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            try {
                field.set(null, previous);
                if (loader != null) loader.close();
            } catch (IllegalAccessException exception) {
                throw new IllegalStateException(exception);
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }
    }

    private static final class TestKeyType extends AEKeyType {
        private TestKeyType() {
            this(ResourceLocation.parse("ae2lt:lightning"));
        }

        private TestKeyType(ResourceLocation id) {
            super(id, TestKey.class, Component.literal("Lightning"));
        }

        @Override
        public MapCodec<? extends AEKey> codec() {
            return Codec.STRING.fieldOf("tier").xmap(
                    tier -> KEYS.get(PlanetaryLightningResource.valueOf(tier.toUpperCase(java.util.Locale.ROOT))),
                    key -> ((TestKey) key).resource.serializedName());
        }

        @Override
        public AEKey readFromPacket(RegistryFriendlyByteBuf buffer) {
            return KEYS.get(PlanetaryLightningResource.values()[buffer.readByte()]);
        }

        @Override public int getAmountPerByte() { return 1; }
        @Override public int getAmountPerOperation() { return 1; }
        @Override public int getAmountPerUnit() { return 1; }
    }

    private static class TestKey extends AEKey {
        private final PlanetaryLightningResource resource;
        private final AEKeyType type;

        private TestKey(PlanetaryLightningResource resource) {
            this(resource, TYPE);
        }

        private TestKey(PlanetaryLightningResource resource, AEKeyType type) {
            this.resource = resource;
            this.type = type;
        }

        @Override public AEKeyType getType() { return type; }
        @Override public AEKey dropSecondary() { return this; }
        @Override public Object getPrimaryKey() { return resource; }
        @Override public ResourceLocation getId() { return resource.id(); }
        @Override public boolean hasComponents() { return false; }
        @Override protected Component computeDisplayName() { return resource.displayName(); }
        @Override public void addDrops(long amount, List<ItemStack> drops, Level level, BlockPos pos) {}

        @Override
        public CompoundTag toTag(HolderLookup.Provider registries) {
            CompoundTag tag = new CompoundTag();
            tag.putString("tier", resource.serializedName());
            return tag;
        }

        @Override
        public void writeToPacket(RegistryFriendlyByteBuf buffer) {
            buffer.writeByte(resource.ordinal());
        }

        @Override
        public boolean equals(Object other) {
            return other != null && other.getClass() == getClass()
                    && ((TestKey) other).resource == resource && ((TestKey) other).type == type;
        }

        @Override
        public int hashCode() {
            return resource.hashCode();
        }
    }
}
