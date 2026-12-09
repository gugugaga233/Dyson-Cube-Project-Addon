package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.AE2LightningResourceKeys;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightningResource;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluids;

public final class DysonStorageKeyResolver {
    private DysonStorageKeyResolver() {
    }

    static ResourceLocation id(AEKey key, DysonStorageCellInventory.Kind kind) {
        if (key == null) return null;
        if (kind == DysonStorageCellInventory.Kind.ITEM) {
            PlanetaryLightningResource resource = AE2LightningResourceKeys.resource(key);
            if (resource != null) return resource.id();
            if (key instanceof AEItemKey item && AE2LightningResourceKeys.resource(item.getId()) == null) {
                if (!DysonStorageCellRules.hasCustomComponents(item)) {
                    return item.equals(BatchItemIdentity.resolve(item.getId())) ? item.getId() : null;
                }
                if (!BatchItemIdentity.isSupportedOutput(item)) return null;
                try {
                    return BatchItemIdentity.token(item);
                } catch (IllegalArgumentException invalid) {
                    return null;
                }
            }
        } else if (key instanceof AEFluidKey fluid && !DysonStorageCellRules.hasCustomComponents(fluid)) {
            return fluid.getId();
        }
        return null;
    }

    static AEKey key(ResourceLocation id, DysonStorageCellInventory.Kind kind) {
        if (id == null) return null;
        if (kind == DysonStorageCellInventory.Kind.ITEM) {
            PlanetaryLightningResource resource = AE2LightningResourceKeys.resource(id);
            return resource == null ? BatchItemIdentity.resolve(id)
                    : AE2LightningResourceKeys.key(resource);
        }
        return BuiltInRegistries.FLUID.getOptional(id).filter(fluid -> fluid != Fluids.EMPTY)
                .map(AEFluidKey::of).orElse(null);
    }

    public static String amountKind(AEKey key) {
        ResourceLocation id = amountId(key);
        return id == null ? null : amountKind(id, key instanceof AEFluidKey ? "fluid" : "item");
    }

    static ResourceLocation amountId(AEKey key) {
        return id(key, key instanceof AEFluidKey
                ? DysonStorageCellInventory.Kind.FLUID : DysonStorageCellInventory.Kind.ITEM);
    }

    public static String amountKey(AEKey key) {
        ResourceLocation id = amountId(key);
        return id == null ? null : amountKind(id, key instanceof AEFluidKey ? "fluid" : "item") + ':' + id;
    }

    static String amountKind(ResourceLocation id, String kind) {
        return kind.equals("item") && AE2LightningResourceKeys.resource(id) != null
                ? AE2LightningResourceKeys.TYPE_ID.toString() : kind;
    }

    static CompoundTag lightningIdentity(PlanetaryLightningResource resource) {
        AEKey key = AE2LightningResourceKeys.key(resource);
        CompoundTag identity = key == null ? new CompoundTag() : key.toTag(RegistryAccess.EMPTY).copy();
        identity.putString("#t", AE2LightningResourceKeys.TYPE_ID.toString());
        identity.putString("tier", resource.serializedName());
        return identity;
    }

    static boolean supportedEntry(CompoundTag entry, ResourceLocation id,
                                   DysonStorageCellInventory.Kind kind) {
        if (id == null) return false;
        PlanetaryLightningResource resource = kind == DysonStorageCellInventory.Kind.ITEM
                ? AE2LightningResourceKeys.resource(id) : null;
        if (resource == null) return !entry.contains("key");
        if (!entry.contains("key", Tag.TAG_COMPOUND)) return false;
        CompoundTag identity = entry.getCompound("key");
        return lightningIdentity(resource).equals(identity);
    }
}
