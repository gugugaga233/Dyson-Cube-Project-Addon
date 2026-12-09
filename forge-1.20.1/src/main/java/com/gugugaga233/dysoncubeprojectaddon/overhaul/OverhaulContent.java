package com.gugugaga233.dysoncubeprojectaddon.overhaul;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.BiologicalCatchHubBlock;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalCatchHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.BiologicalProcessingHubBlock;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.BiologicalJointControllerBlock;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalJointControllerBlockEntity;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.BigNumberEnergyOutputPortBlock;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.BlackHoleAmplifierBlock;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.CosmicMiningHubBlock;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.DysonHubBlock;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.LaserEnergyInputPortBlock;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.MiningFluidOutputPortBlock;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.ManaOutputPortBlock;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.ManaOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.MiningItemOutputPortBlock;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.OreProcessingHubBlock;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BigNumberEnergyOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BlackHoleAmplifierBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.DysonHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.LaserEnergyInputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningFluidOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningItemOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.item.BigNumberEnergyOutputPortItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Forge 1.20.1 registrations for the addon's own overhaul machines. */
public final class OverhaulContent {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, "dysoncubeproject");
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, "dysoncubeproject");
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "dysoncubeproject");

    private static RegistryObject<Block> dysonHubBlock;
    private static RegistryObject<Block> blackHoleAmplifierBlock;
    private static RegistryObject<Block> cosmicMiningHubBlock;
    private static RegistryObject<Block> laserEnergyInputPortBlock;
    private static RegistryObject<Block> bigNumberEnergyOutputPortBlock;
    private static RegistryObject<Block> miningItemOutputPortBlock;
    private static RegistryObject<Block> miningFluidOutputPortBlock;
    private static RegistryObject<Block> manaOutputPortBlock;
    private static RegistryObject<Block> oreProcessingHubBlock;
    private static RegistryObject<Block> biologicalCatchHubBlock;
    private static RegistryObject<Block> biologicalProcessingHubBlock;
    private static RegistryObject<Block> biologicalJointControllerBlock;
    private static RegistryObject<Item> biologicalAscensionItem;
    private static RegistryObject<BlockEntityType<?>> dysonHubBlockEntity;
    private static RegistryObject<BlockEntityType<?>> blackHoleAmplifierBlockEntity;
    private static RegistryObject<BlockEntityType<?>> cosmicMiningHubBlockEntity;
    private static RegistryObject<BlockEntityType<?>> laserEnergyInputPortBlockEntity;
    private static RegistryObject<BlockEntityType<?>> bigNumberEnergyOutputPortBlockEntity;
    private static RegistryObject<BlockEntityType<?>> miningItemOutputPortBlockEntity;
    private static RegistryObject<BlockEntityType<?>> miningFluidOutputPortBlockEntity;
    private static RegistryObject<BlockEntityType<?>> manaOutputPortBlockEntity;
    private static RegistryObject<BlockEntityType<?>> oreProcessingHubBlockEntity;
    private static RegistryObject<BlockEntityType<?>> biologicalCatchHubBlockEntity;
    private static RegistryObject<BlockEntityType<?>> biologicalProcessingHubBlockEntity;
    private static RegistryObject<BlockEntityType<?>> biologicalJointControllerBlockEntity;
    private static boolean initialized;

    private OverhaulContent() {
    }

    public static void register(IEventBus eventBus) {
        BLOCKS.register(eventBus);
        ITEMS.register(eventBus);
        BLOCK_ENTITIES.register(eventBus);
    }

    public static Block getDysonHubBlock() { return dysonHubBlock.get(); }
    public static Block getBlackHoleAmplifierBlock() { return blackHoleAmplifierBlock.get(); }
    public static Block getCosmicMiningHubBlock() { return cosmicMiningHubBlock.get(); }
    public static Block getLaserEnergyInputPortBlock() { return laserEnergyInputPortBlock.get(); }
    public static Block getBigNumberEnergyOutputPortBlock() { return bigNumberEnergyOutputPortBlock.get(); }
    public static Block getMiningItemOutputPortBlock() { return miningItemOutputPortBlock.get(); }
    public static Block getMiningFluidOutputPortBlock() { return miningFluidOutputPortBlock.get(); }
    public static Block getManaOutputPortBlock() { return manaOutputPortBlock.get(); }
    public static Block getOreProcessingHubBlock() { return oreProcessingHubBlock.get(); }
    public static Block getBiologicalCatchHubBlock() { return biologicalCatchHubBlock.get(); }
    public static Block getBiologicalProcessingHubBlock() { return biologicalProcessingHubBlock.get(); }
    public static Block getBiologicalJointControllerBlock() { return biologicalJointControllerBlock.get(); }
    public static Item getBiologicalAscensionItem() { return biologicalAscensionItem.get(); }

    @SuppressWarnings("unchecked")
    public static BlockEntityType<DysonHubBlockEntity> getDysonHubBEType() {
        return (BlockEntityType<DysonHubBlockEntity>) (BlockEntityType<?>) dysonHubBlockEntity.get();
    }

    @SuppressWarnings("unchecked")
    public static BlockEntityType<BlackHoleAmplifierBlockEntity> getBlackHoleAmplifierBEType() {
        return (BlockEntityType<BlackHoleAmplifierBlockEntity>) (BlockEntityType<?>) blackHoleAmplifierBlockEntity.get();
    }

    @SuppressWarnings("unchecked")
    public static BlockEntityType<CosmicMiningHubBlockEntity> getCosmicMiningHubBEType() {
        return (BlockEntityType<CosmicMiningHubBlockEntity>) (BlockEntityType<?>) cosmicMiningHubBlockEntity.get();
    }

    @SuppressWarnings("unchecked")
    public static BlockEntityType<LaserEnergyInputPortBlockEntity> getLaserEnergyInputPortBEType() {
        return (BlockEntityType<LaserEnergyInputPortBlockEntity>) (BlockEntityType<?>) laserEnergyInputPortBlockEntity.get();
    }

    @SuppressWarnings("unchecked")
    public static BlockEntityType<BigNumberEnergyOutputPortBlockEntity> getBigNumberEnergyOutputPortBEType() {
        return (BlockEntityType<BigNumberEnergyOutputPortBlockEntity>) (BlockEntityType<?>) bigNumberEnergyOutputPortBlockEntity.get();
    }

    @SuppressWarnings("unchecked")
    public static BlockEntityType<MiningItemOutputPortBlockEntity> getMiningItemOutputPortBEType() {
        return (BlockEntityType<MiningItemOutputPortBlockEntity>) (BlockEntityType<?>) miningItemOutputPortBlockEntity.get();
    }

    @SuppressWarnings("unchecked")
    public static BlockEntityType<MiningFluidOutputPortBlockEntity> getMiningFluidOutputPortBEType() {
        return (BlockEntityType<MiningFluidOutputPortBlockEntity>) (BlockEntityType<?>) miningFluidOutputPortBlockEntity.get();
    }

    @SuppressWarnings("unchecked")
    public static BlockEntityType<ManaOutputPortBlockEntity> getManaOutputPortBEType() {
        return (BlockEntityType<ManaOutputPortBlockEntity>) (BlockEntityType<?>) manaOutputPortBlockEntity.get();
    }

    @SuppressWarnings("unchecked")
    public static BlockEntityType<OreProcessingHubBlockEntity> getOreProcessingHubBEType() {
        return (BlockEntityType<OreProcessingHubBlockEntity>) (BlockEntityType<?>) oreProcessingHubBlockEntity.get();
    }

    @SuppressWarnings("unchecked")
    public static BlockEntityType<BiologicalCatchHubBlockEntity> getBiologicalCatchHubBEType() {
        return (BlockEntityType<BiologicalCatchHubBlockEntity>) (BlockEntityType<?>) biologicalCatchHubBlockEntity.get();
    }

    @SuppressWarnings("unchecked")
    public static BlockEntityType<BiologicalProcessingHubBlockEntity> getBiologicalProcessingHubBEType() {
        return (BlockEntityType<BiologicalProcessingHubBlockEntity>) (BlockEntityType<?>) biologicalProcessingHubBlockEntity.get();
    }

    @SuppressWarnings("unchecked")
    public static BlockEntityType<BiologicalJointControllerBlockEntity> getBiologicalJointControllerBEType() {
        return (BlockEntityType<BiologicalJointControllerBlockEntity>) (BlockEntityType<?>) biologicalJointControllerBlockEntity.get();
    }

    public static void init() {
        if (initialized) return;
        initialized = true;

        dysonHubBlock = registerBlock("dyson_hub", () -> new DysonHubBlock(BlockBehaviour.Properties.of()
                .strength(3.0f).requiresCorrectToolForDrops().noOcclusion()));
        dysonHubBlockEntity = registerBlockEntity("dyson_hub", DysonHubBlockEntity::new, dysonHubBlock);

        blackHoleAmplifierBlock = registerBlock("black_hole_amplifier", () -> new BlackHoleAmplifierBlock(BlockBehaviour.Properties.of()
                .strength(2.0f).requiresCorrectToolForDrops().noCollission().noOcclusion().lightLevel(state -> 4)));
        blackHoleAmplifierBlockEntity = registerBlockEntity("black_hole_amplifier", BlackHoleAmplifierBlockEntity::new, blackHoleAmplifierBlock);

        cosmicMiningHubBlock = registerBlock("cosmic_mining_hub", () -> new CosmicMiningHubBlock(BlockBehaviour.Properties.of()
                .strength(4.0f).requiresCorrectToolForDrops().noOcclusion().lightLevel(state -> 6)));
        cosmicMiningHubBlockEntity = registerBlockEntity("cosmic_mining_hub", CosmicMiningHubBlockEntity::new, cosmicMiningHubBlock);

        laserEnergyInputPortBlock = registerBlock("laser_energy_input_port", () -> new LaserEnergyInputPortBlock(BlockBehaviour.Properties.of()
                .strength(3.5f).requiresCorrectToolForDrops().noOcclusion().lightLevel(state -> 8)));
        laserEnergyInputPortBlockEntity = registerBlockEntity("laser_energy_input_port", LaserEnergyInputPortBlockEntity::new, laserEnergyInputPortBlock);

        bigNumberEnergyOutputPortBlock = registerBlock("bignumber_energy_output_port", () -> new BigNumberEnergyOutputPortBlock(BlockBehaviour.Properties.of()
                .strength(3.5f).requiresCorrectToolForDrops().noOcclusion().lightLevel(state -> 8)));
        ITEMS.register("bignumber_energy_output_port", () -> new BigNumberEnergyOutputPortItem(
                bigNumberEnergyOutputPortBlock.get(), new Item.Properties()));
        bigNumberEnergyOutputPortBlockEntity = registerBlockEntity("bignumber_energy_output_port",
                BigNumberEnergyOutputPortBlockEntity::new, bigNumberEnergyOutputPortBlock);

        miningItemOutputPortBlock = registerBlock("mining_item_output_port", () -> new MiningItemOutputPortBlock(BlockBehaviour.Properties.of()
                .strength(3.5f).requiresCorrectToolForDrops().noOcclusion().lightLevel(state -> 5)));
        miningItemOutputPortBlockEntity = registerBlockEntity("mining_item_output_port", MiningItemOutputPortBlockEntity::new, miningItemOutputPortBlock);

        miningFluidOutputPortBlock = registerBlock("mining_fluid_output_port", () -> new MiningFluidOutputPortBlock(BlockBehaviour.Properties.of()
                .strength(3.5f).requiresCorrectToolForDrops().noOcclusion().lightLevel(state -> 5)));
        miningFluidOutputPortBlockEntity = registerBlockEntity("mining_fluid_output_port", MiningFluidOutputPortBlockEntity::new, miningFluidOutputPortBlock);

        manaOutputPortBlock = registerBlock("mana_output_port", () -> new ManaOutputPortBlock(
                BlockBehaviour.Properties.of().strength(3.5f).lightLevel(state -> 5)));
        manaOutputPortBlockEntity = registerBlockEntity("mana_output_port", ManaOutputPortBlockEntity::new,
                manaOutputPortBlock);

        oreProcessingHubBlock = registerBlock("ore_processing_hub", () -> new OreProcessingHubBlock(BlockBehaviour.Properties.of()
                .strength(4.0f).requiresCorrectToolForDrops().noOcclusion().lightLevel(state -> 7)));
        oreProcessingHubBlockEntity = registerBlockEntity("ore_processing_hub", OreProcessingHubBlockEntity::new, oreProcessingHubBlock);

        biologicalCatchHubBlock = registerBlock("biological_catch_hub", () -> new BiologicalCatchHubBlock(
                BlockBehaviour.Properties.of().strength(4.0f).requiresCorrectToolForDrops().noOcclusion()
                        .lightLevel(state -> 7)));
        biologicalCatchHubBlockEntity = registerBlockEntity("biological_catch_hub",
                BiologicalCatchHubBlockEntity::new, biologicalCatchHubBlock);

        biologicalProcessingHubBlock = registerBlock("biological_processing_hub", () -> new BiologicalProcessingHubBlock(
                BlockBehaviour.Properties.of().strength(4.0f).requiresCorrectToolForDrops().noOcclusion()
                        .lightLevel(state -> 7)));
        biologicalProcessingHubBlockEntity = registerBlockEntity("biological_processing_hub",
                BiologicalProcessingHubBlockEntity::new, biologicalProcessingHubBlock);

        biologicalJointControllerBlock = registerBlock("biological_joint_controller", () -> new BiologicalJointControllerBlock(
                BlockBehaviour.Properties.of().strength(4.0f).requiresCorrectToolForDrops().noOcclusion()
                        .lightLevel(state -> 7)));
        biologicalJointControllerBlockEntity = registerBlockEntity("biological_joint_controller",
                BiologicalJointControllerBlockEntity::new, biologicalJointControllerBlock);

        biologicalAscensionItem = ITEMS.register("biological_ascension", () -> new Item(new Item.Properties()));
    }

    private static RegistryObject<Block> registerBlock(String name, java.util.function.Supplier<? extends Block> supplier) {
        RegistryObject<Block> holder = BLOCKS.register(name, supplier);
        if (!"bignumber_energy_output_port".equals(name)) registerBlockItem(name, holder);
        return holder;
    }

    private static void registerBlockItem(String name, RegistryObject<Block> block) {
        ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }

    private static <T extends BlockEntityType<?>> RegistryObject<BlockEntityType<?>> registerBlockEntity(
            String name, BlockEntityType.BlockEntitySupplier<?> factory, RegistryObject<Block> block) {
        return BLOCK_ENTITIES.register(name,
                () -> BlockEntityType.Builder.of(factory, block.get()).build(null));
    }
}
