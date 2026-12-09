package com.gugugaga233.dysoncubeprojectaddon;

import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import com.gugugaga233.dysoncubeprojectaddon.item.DysonGuideItem;
import com.hrznstudio.titanium.tab.TitaniumTab;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.apache.commons.lang3.tuple.Pair;
import org.mob.dysoncubeproject.block.ModBlocks;
import org.mob.dysoncubeproject.item.ModItems;
import org.mob.dysoncubeproject.sound.ModSounds;

/** Content bridge between the addon and the supplied official 1.20.1 jar. */
public final class DCPContent {
    /** New addon entries keep the historical namespace used by the resources. */
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, "dysoncubeproject");
    public static final TitaniumTab TAB = new TitaniumTab(
            new ResourceLocation(DysonCubeProject.MODID, "main"));
    public static final int CYAN_COLOR = -8329498;

    private DCPContent() {
    }

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }

    public static final class Sounds {
        public static final RegistryObject<SoundEvent> RAILGUN = ModSounds.RAILGUN;
        public static final RegistryObject<SoundEvent> RAY = ModSounds.RAY;

        private Sounds() {
        }

        public static void init() {
            // Official ModSounds is registered by the upstream mod.
        }
    }

    public static final class Items {
        public static final RegistryObject<Item> SOLAR_SAIL = ModItems.SOLAR_SAIL;
        public static final RegistryObject<Item> SOLAR_SAIL_PACKAGE = ModItems.SOLAR_SAIL_PACKAGE;
        public static final RegistryObject<Item> BEAM = ModItems.BEAM;
        public static final RegistryObject<Item> BEAM_PACKAGE = ModItems.BEAM_PACKAGE;

        public static final RegistryObject<Item> COMPRESSED_SAIL = ITEMS.register("compressed_sail",
                () -> new CompressedItem(new Item.Properties(), "0.036"));
        public static final RegistryObject<Item> COMPRESSED_BEAM = ITEMS.register("compressed_beam",
                () -> new CompressedItem(new Item.Properties(), "0.036"));
        public static final RegistryObject<Item> COMPRESSED_IRON_BLOCK = ITEMS.register("compressed_iron_block",
                () -> new CompressedItem(new Item.Properties(), "0.015625"));
        public static final RegistryObject<Item> COMPRESSED_GOLD_BLOCK = ITEMS.register("compressed_gold_block",
                () -> new CompressedItem(new Item.Properties(), "0.0275"));
        public static final RegistryObject<Item> COMPRESSED_NETHERITE_BLOCK = ITEMS.register("compressed_netherite_block",
                () -> new CompressedItem(new Item.Properties(), "0.0390625"));
        public static final RegistryObject<Item> DYSON_GUIDEBOOK = ITEMS.register("dyson_guidebook",
                () -> new DysonGuideItem(new Item.Properties().stacksTo(1)));

        private Items() {
        }

        public static void init() {
            // Registration is attached from DysonCubeProject's constructor.
        }
    }

    public static final class Blocks {
        public static final BlockWithTile MULTIBLOCK_STRUCTURE =
                new BlockWithTile(ModBlocks.MULTIBLOCK_STRUCTURE);
        public static final BlockWithTile EM_RAILEJECTOR_CONTROLLER =
                new BlockWithTile(ModBlocks.EM_RAILEJECTOR_CONTROLLER);
        public static final BlockWithTile RAY_RECEIVER_CONTROLLER =
                new BlockWithTile(ModBlocks.RAY_RECEIVER_CONTROLLER);

        private Blocks() {
        }

        public static void init() {
            // The upstream jar owns these registrations.
        }
    }

    /** Small compatibility wrapper for Titanium's old Pair-like block holder. */
    public static final class BlockWithTile {
        private final RegistryObject<Block> block;
        private final RegistryObject<BlockEntityType<?>> type;

        private BlockWithTile(Pair<RegistryObject<Block>, RegistryObject<BlockEntityType<?>>> pair) {
            this.block = pair.getLeft();
            this.type = pair.getRight();
        }

        public RegistryObject<Block> block() {
            return block;
        }

        public RegistryObject<BlockEntityType<?>> type() {
            return type;
        }

        public Block getBlock() {
            return block.get();
        }

        public Item asItem() {
            return getBlock().asItem();
        }
    }
}
