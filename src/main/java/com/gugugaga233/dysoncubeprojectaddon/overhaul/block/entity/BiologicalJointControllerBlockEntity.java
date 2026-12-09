package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenBiologicalHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalJointStructure;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.BiologicalJointControllerBlock;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public final class BiologicalJointControllerBlockEntity extends BiologicalHubBlockEntity {
    private boolean assembled;
    private BlockPos capturePosition;
    private BlockPos processorPosition;
    private UUID captureIdentity;
    private UUID processorIdentity;

    public BiologicalJointControllerBlockEntity(BlockPos pos, BlockState state) {
        this(OverhaulContent.getBiologicalJointControllerBEType(), pos, state);
    }

    BiologicalJointControllerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state, "biological_joint_controller");
    }

    public Direction facing() {
        return getBlockState().hasProperty(BiologicalJointControllerBlock.FACING)
                ? getBlockState().getValue(BiologicalJointControllerBlock.FACING) : Direction.NORTH;
    }

    public BiologicalCatchHubBlockEntity capture() {
        return level != null && capturePosition != null && level.hasChunkAt(capturePosition)
                && level.getBlockEntity(capturePosition) instanceof BiologicalCatchHubBlockEntity hub ? hub : null;
    }

    public BiologicalProcessingHubBlockEntity processor() {
        return level != null && processorPosition != null && level.hasChunkAt(processorPosition)
                && level.getBlockEntity(processorPosition) instanceof BiologicalProcessingHubBlockEntity hub ? hub : null;
    }

    @Override protected CosmicMiningHubBlockEntity adjacentMiningHub() {
        if (level == null) return null;
        for (Direction direction : Direction.values()) {
            BlockPos pos = worldPosition.relative(direction);
            if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof CosmicMiningHubBlockEntity source
                    && source.isActiveHub() && sameOwnerOrTeam(ownerUuid(), source.ownerUuid(),
                            () -> sameTeam(ownerUuid(), source.ownerUuid()))) return source;
        }
        return null;
    }

    public boolean discover(ServerPlayer player, boolean captureRequested) {
        if (!canUse(player) || !isActiveHub() || !(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            return false;
        }
        BlockPos selectedPosition = BiologicalJointStructure.nextCandidate(
                BiologicalJointStructure.loadedPositions(serverLevel, worldPosition).stream()
                        .filter(pos -> captureRequested
                                ? serverLevel.getBlockEntity(pos) instanceof BiologicalCatchHubBlockEntity
                                : serverLevel.getBlockEntity(pos) instanceof BiologicalProcessingHubBlockEntity)
                        .filter(pos -> serverLevel.getBlockEntity(pos) instanceof BiologicalHubBlockEntity member
                                && eligibleMember(player, member))
                        .toList(), captureRequested ? capturePosition : processorPosition);
        if (selectedPosition == null) return false;
        BiologicalHubBlockEntity selected = serverLevel.getBlockEntity(selectedPosition)
                instanceof BiologicalHubBlockEntity member ? member : null;
        if (selected == null || !eligibleMember(player, selected)) return false;
        if (selected instanceof BiologicalCatchHubBlockEntity capture) {
            if (!clearPreviousCapture(player, capture)) return false;
            capturePosition = selectedPosition.immutable();
            captureIdentity = capture.machineIdentity();
        } else if (selected instanceof BiologicalProcessingHubBlockEntity processor) {
            if (!clearPreviousProcessor(player, processor)) return false;
            processorPosition = selectedPosition.immutable();
            processorIdentity = processor.machineIdentity();
        }
        selected.bindJointController(worldPosition);
        assembled = true;
        setChanged();
        return true;
    }

    private boolean eligibleMember(ServerPlayer player, BiologicalHubBlockEntity member) {
        return member.isActiveHub() && member.canUse(player) && canCoordinateWith(member)
                && member.isAvailableForJointBinding(worldPosition);
    }

    private boolean clearPreviousCapture(ServerPlayer player, BiologicalCatchHubBlockEntity next) {
        BiologicalCatchHubBlockEntity previous = capture();
        if (previous == null || previous == next || !worldPosition.equals(previous.jointControllerPosition())) return true;
        if (!previous.canUse(player)) return false;
        previous.bindJointController(null);
        return true;
    }

    private boolean clearPreviousProcessor(ServerPlayer player, BiologicalProcessingHubBlockEntity next) {
        BiologicalProcessingHubBlockEntity previous = processor();
        if (previous == null || previous == next || !worldPosition.equals(previous.jointControllerPosition())) return true;
        if (!previous.canUse(player)) return false;
        previous.bindJointController(null);
        return true;
    }

    public boolean operates(BiologicalHubBlockEntity member) {
        if (!assembled || !isRunning() || !isActiveHub()) return false;
        BiologicalCatchHubBlockEntity capture = capture();
        BiologicalProcessingHubBlockEntity processor = processor();
        boolean captureOperates = capture != null && captureIdentity != null
                && captureIdentity.equals(capture.machineIdentity()) && validBoundMember(capture);
        boolean processorOperates = processor != null && processorIdentity != null
                && processorIdentity.equals(processor.machineIdentity()) && validBoundMember(processor);
        return member == capture && captureOperates || member == processor && processorOperates;
    }

    private boolean validBoundMember(BiologicalHubBlockEntity member) {
        return member.isActiveHub() && worldPosition.equals(member.jointControllerPosition())
                && canCoordinateWith(member) && sameOwnerOrTeam(ownerUuid(), member.ownerUuid(),
                () -> sameTeam(ownerUuid(), member.ownerUuid()));
    }

    public void disassemble(ServerPlayer player) {
        if (!canUse(player)) return;
        BiologicalCatchHubBlockEntity capture = capture();
        BiologicalProcessingHubBlockEntity processor = processor();
        if (capture != null && worldPosition.equals(capture.jointControllerPosition()) && !capture.canUse(player)) return;
        if (processor != null && worldPosition.equals(processor.jointControllerPosition()) && !processor.canUse(player)) return;
        if (capture != null && worldPosition.equals(capture.jointControllerPosition())) capture.bindJointController(null);
        if (processor != null && worldPosition.equals(processor.jointControllerPosition())) processor.bindJointController(null);
        assembled = false;
        capturePosition = null;
        processorPosition = null;
        captureIdentity = null;
        processorIdentity = null;
        setChanged();
    }

    public void handleAction(ServerPlayer player, String action, String targetId, int selectionIndex) {
        if (!canUse(player) || action == null) return;
        if ("discover_capture".equals(action)) { discover(player, true); return; }
        if ("discover_processing".equals(action)) { discover(player, false); return; }
        if ("clear_capture".equals(action)) { clearCapture(player); return; }
        if ("clear_processing".equals(action)) { clearProcessor(player); return; }
        if ("disassemble".equals(action)) { disassemble(player); return; }
        if ("joint_toggle".equals(action)) {
            if (isActiveHub() && (capture() != null || processor() != null)) toggleRunning();
            return;
        }
        boolean processing = action.startsWith("processing:");
        String operation = action.substring(action.indexOf(':') + 1);
        BiologicalHubBlockEntity member = processing ? processor() : capture();
        if (member == null || !member.canUse(player) || !canCoordinateWith(member)
                || !worldPosition.equals(member.jointControllerPosition())) return;
        if ("take_output".equals(operation)) { member.takeOutputFromController(player, this); return; }
        if ("toggle".equals(operation)) { member.toggleRunning(); return; }
        if ("ascension".equals(operation)) { member.setAscensionEnabled(!member.ascensionEnabled()); return; }
        if (operation.startsWith("upgrade_")) { member.purchaseUpgrade(operation.substring(8)); return; }
        if (member instanceof BiologicalCatchHubBlockEntity capture) {
            if ("next".equals(operation)) capture.selectNextTarget();
            if ("select".equals(operation)) {
                ResourceLocation id = ResourceLocation.tryParse(targetId);
                if (id != null) capture.selectTarget(id);
            }
        } else if (member instanceof BiologicalProcessingHubBlockEntity processor
                && "select_output".equals(operation)) {
            ResourceLocation id = ResourceLocation.tryParse(targetId);
            if (id != null) processor.selectOutput(id, selectionIndex);
        }
    }

    private void clearCapture(ServerPlayer player) {
        if (!canUse(player) || !isActiveHub()) return;
        BiologicalCatchHubBlockEntity member = capture();
        if (member != null && worldPosition.equals(member.jointControllerPosition())) {
            if (!member.canUse(player) || !canCoordinateWith(member)) return;
            member.bindJointController(null);
        }
        capturePosition = null;
        captureIdentity = null;
        assembled = processorPosition != null;
        setChanged();
    }

    private void clearProcessor(ServerPlayer player) {
        if (!canUse(player) || !isActiveHub()) return;
        BiologicalProcessingHubBlockEntity member = processor();
        if (member != null && worldPosition.equals(member.jointControllerPosition())) {
            if (!member.canUse(player) || !canCoordinateWith(member)) return;
            member.bindJointController(null);
        }
        processorPosition = null;
        processorIdentity = null;
        assembled = capturePosition != null;
        setChanged();
    }

    public void sendSnapshot(ServerPlayer player, long requestId) {
        if (!canUse(player)) return;
        BiologicalCatchHubBlockEntity capture = capture();
        BiologicalProcessingHubBlockEntity processor = processor();
        boolean captureAllowed = capture != null && capture.isActiveHub()
                && canCoordinateWith(capture) && capture.canUse(player)
                && worldPosition.equals(capture.jointControllerPosition())
                && captureIdentity != null && captureIdentity.equals(capture.machineIdentity());
        boolean processorAllowed = processor != null && processor.isActiveHub()
                && canCoordinateWith(processor) && processor.canUse(player)
                && worldPosition.equals(processor.jointControllerPosition())
                && processorIdentity != null && processorIdentity.equals(processor.machineIdentity());
        boolean membersCompatible = isActiveHub() && (captureAllowed || processorAllowed);
        ClientboundOpenBiologicalHubPacket packet = captureAllowed ? capture.createSnapshot(requestId)
                : new ClientboundOpenBiologicalHubPacket();
        packet.blockPos = worldPosition.asLong();
        packet.requestId = requestId;
        CompoundTag joint = new CompoundTag();
        joint.putBoolean("controller", true);
        joint.putBoolean("assembled", assembled);
        joint.putBoolean("running", isRunning());
        joint.putBoolean("controllerActive", isActiveHub());
        joint.putBoolean("ownershipReady", membersCompatible);
        joint.putBoolean("assemblyReady", membersCompatible);
        joint.putBoolean("linked", capture != null && worldPosition.equals(capture.jointControllerPosition())
                || processor != null && worldPosition.equals(processor.jointControllerPosition()));
        joint.putBoolean("captureAvailable", captureAllowed);
        joint.putBoolean("processingAvailable", processorAllowed);
        joint.putLong("capturePosition", capturePosition == null ? 0L : capturePosition.asLong());
        joint.putLong("processingPosition", processorPosition == null ? 0L : processorPosition.asLong());
        joint.putBoolean("hasCapturePosition", capturePosition != null);
        joint.putBoolean("hasProcessingPosition", processorPosition != null);
        joint.putBoolean("operational", captureAllowed && operates(capture)
                || processorAllowed && operates(processor));
        joint.putInt("matched", (captureAllowed ? 1 : 0) + (processorAllowed ? 1 : 0));
        joint.putString("energy", NumberUtils.getCompactBigNumber(getAvailableEnergy()));
        if (captureAllowed) joint.put("capture", capture.createSnapshot(requestId).toSnapshotTag());
        if (processorAllowed) joint.put("processing", processor.createSnapshot(requestId).toSnapshotTag());
        packet.jointData = joint;
        DysonCubeProject.NETWORK.sendTo(packet, player);
    }

    @Override public void tick() { }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        saveBase(tag, provider);
        tag.putInt("jointLinkVersion", 1);
        tag.putBoolean("jointAssembled", assembled);
        if (capturePosition != null) tag.putLong("jointCapturePosition", capturePosition.asLong());
        if (processorPosition != null) tag.putLong("jointProcessorPosition", processorPosition.asLong());
        if (captureIdentity != null) tag.putUUID("jointCaptureIdentity", captureIdentity);
        if (processorIdentity != null) tag.putUUID("jointProcessorIdentity", processorIdentity);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        loadBase(tag, provider);
        assembled = tag.getBoolean("jointAssembled");
        capturePosition = tag.contains("jointCapturePosition", Tag.TAG_LONG)
                ? BlockPos.of(tag.getLong("jointCapturePosition")) : null;
        processorPosition = tag.contains("jointProcessorPosition", Tag.TAG_LONG)
                ? BlockPos.of(tag.getLong("jointProcessorPosition")) : null;
        if (!tag.contains("jointLinkVersion", Tag.TAG_INT) && assembled
                && capturePosition == null && processorPosition == null) {
            Direction facing = getBlockState().hasProperty(BiologicalJointControllerBlock.FACING)
                    ? getBlockState().getValue(BiologicalJointControllerBlock.FACING) : Direction.NORTH;
            BlockPos legacyCapture = worldPosition.relative(facing.getOpposite());
            if (capturePosition == null) capturePosition = legacyCapture;
            if (processorPosition == null) {
                processorPosition = legacyCapture.relative(facing.getCounterClockWise());
            }
        }
        captureIdentity = tag.hasUUID("jointCaptureIdentity") ? tag.getUUID("jointCaptureIdentity") : null;
        processorIdentity = tag.hasUUID("jointProcessorIdentity") ? tag.getUUID("jointProcessorIdentity") : null;
    }
}
