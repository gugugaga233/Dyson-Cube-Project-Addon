package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalCatalog;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalTarget;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalUpgradeMath;
import java.math.BigInteger;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenBiologicalHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class BiologicalCatchHubBlockEntity extends BiologicalHubBlockEntity {
    private static Consumer<BiologicalCatchHubBlockEntity> ae2OutputHandler = ignored -> { };
    private static Predicate<BiologicalCatchHubBlockEntity> ae2TargetConnected = ignored -> false;
    private String selectedTargetId = "";
    private BigNumber captured = new BigNumber(0);
    private String status = "no_target";

    public BiologicalCatchHubBlockEntity(BlockPos pos, BlockState state) {
        this(OverhaulContent.getBiologicalCatchHubBEType(), pos, state);
    }

    BiologicalCatchHubBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state, "biological_catch_hub");
    }

    @Override
    public void tick() {
        if (level == null || level.isClientSide) return;
        if (!canOperate()) {
            status = jointControllerPosition() == null ? "inactive" : "structure_incomplete";
            return;
        }
        tickCapture(true);
    }

    void tickCapture(boolean active) {
        if (!active) {
            if (!"inactive".equals(status)) {
                status = "inactive";
                setChanged();
            }
            return;
        }
        importLegacyProgress(captured, new BigNumber(0));
        advanceCycle();
        if (cycle() % 20L != 0L) return;
        ae2OutputHandler.accept(this);
        BiologicalTarget target = selectedTarget();
        if (target == null) {
            status = "no_target";
            return;
        }
        if (!isRunning()) {
            status = "stopped";
            return;
        }
        boolean ascension = ascensionEnabled();
        BigNumber batch = BiologicalUpgradeMath.parallel(parallelUpgradeLevel(), ascension);
        BigNumber cost = BiologicalUpgradeMath.energy(batch, energyUpgradeLevel(), ascension);
        if (!consumeEnergy(cost)) {
            status = "no_energy";
            return;
        }
        getOutputInventory().add(new ItemStack(target.spawnEgg()),
                BiologicalUpgradeMath.outputAmount(batch, outputUpgradeLevel(), ascension));
        captured.add(batch.deepCopy());
        recordCapture(batch);
        status = "running";
        setChanged();
    }

    boolean canSupply(BiologicalProcessingHubBlockEntity processor) {
        if (!canOperate() || !processor.canOperate()) return false;
        if (jointControllerPosition() != null || processor.jointControllerPosition() != null) {
            return jointControllerPosition() != null
                    && jointControllerPosition().equals(processor.jointControllerPosition())
                    && jointController() != null && canCoordinateWith(processor);
        }
        return canShareInventoryWith(processor);
    }

    BigNumber extractForProcessing(BiologicalProcessingHubBlockEntity processor, ItemStack stack,
                                   BigNumber amount, boolean simulate) {
        if (!canSupply(processor)) return new BigNumber(0);
        BigNumber extracted = getOutputInventory().extractMatching(stack, amount, simulate);
        if (!simulate && extracted.signum() > 0) {
            try {
                setChanged();
            } catch (RuntimeException | Error failure) {
                try {
                    getOutputInventory().add(stack, extracted.deepCopy());
                    setChanged();
                } catch (RuntimeException | Error refundFailure) {
                    if (refundFailure != failure) failure.addSuppressed(refundFailure);
                }
                throw failure;
            }
        }
        return extracted;
    }

    public BigNumber protectedForAdjacentProcessors(ItemStack stack, BigNumber available) {
        if (level == null || !isActiveHub() || stack == null || stack.isEmpty()
                || available == null || available.signum() <= 0) return new BigNumber(0);
        BigNumber protectedAmount = new BigNumber(0);
        java.util.Set<BiologicalProcessingHubBlockEntity> processors = new java.util.HashSet<>();
        BiologicalJointControllerBlockEntity controller = jointController();
        if (controller != null && controller.operates(this)) {
            BiologicalProcessingHubBlockEntity processor = controller.processor();
            if (processor != null && controller.operates(processor)) {
                processors.add(processor);
                protectedAmount.add(processor.protectedCaptureInput(this, stack, available));
            }
        }
        for (Direction direction : Direction.values()) {
            BlockPos adjacent = worldPosition.relative(direction);
            if (!level.hasChunkAt(adjacent)
                    || !(level.getBlockEntity(adjacent) instanceof BiologicalProcessingHubBlockEntity processor)) {
                continue;
            }
            if (processors.add(processor)) {
                protectedAmount.add(processor.protectedCaptureInput(this, stack, available));
            }
        }
        return protectedAmount.compareTo(available) > 0 ? available.deepCopy() : protectedAmount;
    }

    public List<BiologicalTarget> targets() { return BiologicalCatalog.targets(); }

    public BiologicalTarget selectedTarget() {
        if (!selectedTargetId.isEmpty()) {
            BiologicalTarget selected = BiologicalCatalog.find(ResourceLocation.tryParse(selectedTargetId)).orElse(null);
            if (selected != null) return selected;
        }
        return BiologicalCatalog.targets().stream().findFirst().orElse(null);
    }

    public boolean selectTarget(ResourceLocation id) {
        if (!BiologicalCatalog.find(id).isPresent()) return false;
        selectedTargetId = id.toString();
        status = "target_selected";
        setChanged();
        return true;
    }

    public boolean selectTargetFromEgg(ItemStack stack) {
        return stack != null && stack.getItem() instanceof SpawnEggItem
                && BiologicalCatalog.findByEgg(stack).map(target -> selectTarget(target.id())).orElse(false);
    }

    public boolean selectNextTarget() {
        List<BiologicalTarget> targets = BiologicalCatalog.targets();
        if (targets.isEmpty()) return false;
        int current = 0;
        for (int i = 0; i < targets.size(); i++) {
            if (targets.get(i).id().toString().equals(selectedTargetId)) { current = i; break; }
        }
        return selectTarget(targets.get((current + 1) % targets.size()).id());
    }

    public BigNumber captured() { return captured.deepCopy(); }
    public String status() { return isRunning() ? status : "stopped"; }

    @Override
    public void toggleRunning() {
        super.toggleRunning();
        status = isRunning() ? (selectedTarget() == null ? "no_target" : "target_selected") : "stopped";
    }

    public void openGui(Player player) {
        if (player instanceof ServerPlayer serverPlayer && canUse(player)) sendSnapshot(serverPlayer);
    }

    public void sendSnapshot(ServerPlayer player) {
        sendSnapshot(player, 0L);
    }

    public void sendSnapshot(ServerPlayer player, long requestId) {
        if (!canUse(player)) return;
        DysonCubeProject.NETWORK.sendTo(createSnapshot(requestId), player);
    }

    ClientboundOpenBiologicalHubPacket createSnapshot(long requestId) {
        StringBuilder targetIds = new StringBuilder();
        for (BiologicalTarget target : targets()) {
            if (targetIds.length() + target.id().toString().length() + 1 > 29_000) break;
            if (targetIds.length() > 0) targetIds.append(';');
            targetIds.append(target.id());
        }
        return withMetrics(new ClientboundOpenBiologicalHubPacket(
                worldPosition.asLong(), false,
                selectedTarget() == null ? "" : selectedTarget().id().toString(), targetIds.toString(),
                status(), NumberUtils.getCompactBigNumber(getAvailableEnergy()),
                parallelUpgradeLevel().toString(), outputUpgradeLevel().toString(),
                energyUpgradeLevel().toString(), NumberUtils.getCompactBigNumber(getOutputInventory().total()),
                isRunning(), ascensionUnlocked(), ascensionEnabled(), getAE2ExportSettings().targetDimension(),
                getAE2ExportSettings().targetPosition(), isAE2Connected(), requestId), 20);
    }

    public static void setAE2OutputHandler(Consumer<BiologicalCatchHubBlockEntity> handler,
                                           Predicate<BiologicalCatchHubBlockEntity> connected) {
        ae2OutputHandler = handler == null ? ignored -> { } : handler;
        ae2TargetConnected = connected == null ? ignored -> false : connected;
    }

    public boolean isAE2Connected() { return ae2TargetConnected.test(this); }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        saveBase(tag, provider);
        tag.putString("selectedTargetId", selectedTargetId);
        tag.put("captured", captured.toTag());
        tag.putString("status", status);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        loadBase(tag, provider);
        selectedTargetId = tag.getString("selectedTargetId");
        captured = com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt.read(
                tag, "captured", new BigNumber(0));
        status = tag.getString("status");
        if (status.isEmpty()) status = "no_target";
    }

}
