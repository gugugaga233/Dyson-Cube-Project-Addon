/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.hrznstudio.titanium.annotation.Save
 *  com.hrznstudio.titanium.api.IFactory
 *  com.hrznstudio.titanium.api.client.IScreenAddon
 *  com.hrznstudio.titanium.api.client.IScreenAddonProvider
 *  com.hrznstudio.titanium.block.BasicTileBlock
 *  com.hrznstudio.titanium.block.tile.BasicTile
 *  com.hrznstudio.titanium.block.tile.ITickableBlockEntity
 *  com.hrznstudio.titanium.client.screen.asset.IAssetProvider
 *  com.hrznstudio.titanium.client.screen.asset.IHasAssetProvider
 *  com.hrznstudio.titanium.component.IComponentHarness
 *  com.hrznstudio.titanium.component.energy.EnergyStorageComponent
 *  com.hrznstudio.titanium.container.BasicAddonContainer
 *  com.hrznstudio.titanium.container.addon.IContainerAddon
 *  com.hrznstudio.titanium.container.addon.IContainerAddonProvider
 *  com.hrznstudio.titanium.network.IButtonHandler
 *  com.hrznstudio.titanium.network.locator.LocatorFactory
 *  com.hrznstudio.titanium.network.locator.LocatorInstance
 *  com.hrznstudio.titanium.network.locator.instance.TileEntityLocatorInstance
 *  javax.annotation.Nonnull
 *  javax.annotation.Nullable
 *  net.minecraft.ChatFormatting
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.multiplayer.ClientLevel
 *  net.minecraft.client.resources.sounds.SimpleSoundInstance
 *  net.minecraft.client.resources.sounds.SoundInstance
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.RegistryFriendlyByteBuf
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.chat.Style
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.sounds.SoundEvent
 *  net.minecraft.sounds.SoundSource
 *  net.minecraft.world.InteractionHand
 *  net.minecraft.world.InteractionResult
 *  net.minecraft.world.MenuProvider
 *  net.minecraft.world.entity.player.Inventory
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.inventory.AbstractContainerMenu
 *  net.minecraft.world.inventory.ContainerLevelAccess
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.common.capabilities.ForgeCapabilities$EnergyStorage
 *  net.minecraftforge.energy.IEnergyStorage
 *  org.jetbrains.annotations.NotNull
 */
package com.gugugaga233.dysoncubeprojectaddon.block.tile;

import com.gugugaga233.dysoncubeprojectaddon.Config;
import com.gugugaga233.dysoncubeprojectaddon.DCPContent;
import com.gugugaga233.dysoncubeprojectaddon.client.gui.DysonProgressGuiAddon;
import com.gugugaga233.dysoncubeprojectaddon.client.gui.SubscribeDysonGuiAddon;
import com.hrznstudio.titanium.annotation.Save;
import com.hrznstudio.titanium.api.IFactory;
import com.hrznstudio.titanium.api.client.IScreenAddon;
import com.hrznstudio.titanium.api.client.IScreenAddonProvider;
import com.hrznstudio.titanium.block.BasicTileBlock;
import com.hrznstudio.titanium.block.tile.BasicTile;
import com.hrznstudio.titanium.block.tile.ITickableBlockEntity;
import com.hrznstudio.titanium.client.screen.asset.IAssetProvider;
import com.hrznstudio.titanium.client.screen.asset.IHasAssetProvider;
import com.hrznstudio.titanium.component.IComponentHarness;
import com.hrznstudio.titanium.component.energy.EnergyStorageComponent;
import com.hrznstudio.titanium.container.BasicAddonContainer;
import com.hrznstudio.titanium.container.addon.IContainerAddon;
import com.hrznstudio.titanium.container.addon.IContainerAddonProvider;
import com.hrznstudio.titanium.network.IButtonHandler;
import com.hrznstudio.titanium.network.locator.LocatorFactory;
import com.hrznstudio.titanium.network.locator.LocatorInstance;
import com.hrznstudio.titanium.network.locator.instance.TileEntityLocatorInstance;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import com.gugugaga233.dysoncubeprojectaddon.util.RayReceiverEnergy;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.energy.IEnergyStorage;
import org.jetbrains.annotations.NotNull;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

public class RayReceiverBlockEntity
extends BasicTile<RayReceiverBlockEntity>
implements IScreenAddonProvider,
ITickableBlockEntity<RayReceiverBlockEntity>,
MenuProvider,
IButtonHandler,
IContainerAddonProvider,
IHasAssetProvider,
IComponentHarness {
    @Save
    private String dysonSphereId = "";
    @Save
    private EnergyStorageComponent<RayReceiverBlockEntity> energyStorageComponent = new EnergyStorageComponent(Config.RAY_RECEIVER_POWER_BUFFER, 0, Integer.MAX_VALUE, 19, 22);
    @Save
    private float currentPitch = 270.0f;
    private static final String ENERGY_BUFFER_TAG = "bigEnergyBuffer";
    private final RayReceiverEnergy energy = new RayReceiverEnergy(this::setChanged);

    public RayReceiverBlockEntity(BasicTileBlock<RayReceiverBlockEntity> base, BlockEntityType<?> blockEntityType, BlockPos pos, BlockState state) {
        super(base, blockEntityType, pos, state);
    }

    public void serverTick(Level level, BlockPos pos, BlockState state, RayReceiverBlockEntity blockEntity) {
        float targetPitch;
        energy.collectAndPush(level, pos, dysonSphereId);
        energyStorageComponent.setEnergyStored(energy.forge.getEnergyStored());
        if ((targetPitch = level.getTimeOfDay(1.0f) * 360.0f) >= 90.0f && targetPitch <= 270.0f) {
            targetPitch = 270.0f;
        }
        if (this.currentPitch % 360.0f <= targetPitch) {
            this.currentPitch = Math.min((this.currentPitch + 1.0f) % 360.0f, targetPitch);
        } else if (this.currentPitch > targetPitch) {
            this.currentPitch = Math.max(this.currentPitch - 1.0f, targetPitch);
        }
        this.syncObject(Float.valueOf(this.currentPitch));
    }

    @OnlyIn(value=Dist.CLIENT)
    public void clientTick(Level level, BlockPos pos, BlockState state, RayReceiverBlockEntity blockEntity) {
        if (level instanceof ClientLevel) {
            ClientLevel clientLevel = (ClientLevel)level;
            if ((level.getGameTime() + pos.asLong()) % 340L == 0L && level.dayTime() % 24000L < 12000L && !level.isRaining()) {
                Minecraft.getInstance().getSoundManager().play((SoundInstance)new SimpleSoundInstance((SoundEvent)DCPContent.Sounds.RAY.get(), SoundSource.BLOCKS, 0.5f, 1.0f, level.getRandom(), (double)pos.getX(), (double)pos.getY(), (double)pos.getZ()));
            }
        }
    }

    public InteractionResult onActivated(Player player, InteractionHand hand, Direction facing, double hitX, double hitY, double hitZ) {
        this.openGui(player);
        return InteractionResult.SUCCESS;
    }

    public void openGui(Player player) {
        if (player instanceof ServerPlayer) {
            ServerPlayer sp = (ServerPlayer)player;
            NetworkHooks.openScreen(sp, this,
                    buffer -> LocatorFactory.writePacketBuffer(buffer,
                            new TileEntityLocatorInstance(this.worldPosition)));
        }
    }

    @OnlyIn(value=Dist.CLIENT)
    @NotNull
    public List<IFactory<? extends IScreenAddon>> getScreenAddons() {
        ArrayList<IFactory<? extends IScreenAddon>> list = new ArrayList<IFactory<? extends IScreenAddon>>();
        list.addAll(this.energyStorageComponent.getScreenAddons());
        list.add(() -> new DysonProgressGuiAddon(this.dysonSphereId,
                DysonProgressGuiAddon.STATUS_POS_X, DysonProgressGuiAddon.STATUS_POS_Y));
        list.add(() -> new SubscribeDysonGuiAddon(this.dysonSphereId, 9, 84));
        return list;
    }

    public IAssetProvider getAssetProvider() {
        return IAssetProvider.DEFAULT_PROVIDER;
    }

    @NotNull
    public List<IFactory<? extends IContainerAddon>> getContainerAddons() {
        ArrayList<IFactory<? extends IContainerAddon>> list = new ArrayList<IFactory<? extends IContainerAddon>>();
        list.addAll(this.energyStorageComponent.getContainerAddons());
        return list;
    }

    public void handleButtonMessage(int i, Player player, CompoundTag compoundTag) {
    }

    @Nullable
    public AbstractContainerMenu createMenu(int menu, Inventory inventoryPlayer, Player entityPlayer) {
        return new BasicAddonContainer((Object)this, (LocatorInstance)new TileEntityLocatorInstance(this.worldPosition), this.getWorldPosCallable(), inventoryPlayer, menu);
    }

    @Nonnull
    public Component getDisplayName() {
        return Component.translatable((String)this.getBasicTileBlock().getDescriptionId()).setStyle(Style.EMPTY.withColor(ChatFormatting.DARK_GRAY));
    }

    public ContainerLevelAccess getWorldPosCallable() {
        return this.getLevel() != null ? ContainerLevelAccess.create((Level)this.getLevel(), (BlockPos)this.getBlockPos()) : ContainerLevelAccess.NULL;
    }

    public Level getComponentWorld() {
        return this.level;
    }

    public void markComponentForUpdate(boolean b) {
        this.markForUpdate();
    }

    public void markComponentDirty() {
        this.markForUpdate();
    }

    public String getDysonSphereId() {
        return this.dysonSphereId;
    }

    public void setDysonSphereId(String dysonSphereId) {
        this.dysonSphereId = dysonSphereId;
    }

    public EnergyStorageComponent<RayReceiverBlockEntity> getEnergyStorageComponent() {
        return this.energyStorageComponent;
    }

    public IBigNumberEnergyStorage getBigEnergyStorage() {
        return energy;
    }

    public IFNEnergyStorage getFluxEnergyStorage() {
        return energy.flux;
    }

    public IEnergyStorage getForgeEnergyStorage() {
        return energy.forge;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put(ENERGY_BUFFER_TAG, energy.getEnergyStored().toTag());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        energy.buffer().load(tag, ENERGY_BUFFER_TAG);
        if (!tag.contains(ENERGY_BUFFER_TAG, Tag.TAG_COMPOUND)) {
            energy.receiveEnergy(BigNumber.valueOf(energyStorageComponent.getEnergyStored()), false);
        }
    }

    public float getCurrentPitch() {
        return this.currentPitch;
    }
}

