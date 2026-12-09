package com.gugugaga233.dysoncubeprojectaddon.overhaul.biology;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

public final class BiologicalLootSimulator {
    private BiologicalLootSimulator() {
    }

    public static Result predict(ServerLevel level, BiologicalTarget target, BlockPos origin) {
        if (level == null || target == null || origin == null) return Result.failure("missing_context");
        return BiologicalLootMatrices.predict(target.id());
    }

    public static PredictedDrop selectDrop(List<PredictedDrop> drops, int index) {
        return drops == null || index < 0 || index >= drops.size() ? null : drops.get(index);
    }

    public record PredictedDrop(ItemStack stack, BigNumber amountPerInput) {
        public PredictedDrop {
            stack = stack == null ? ItemStack.EMPTY : stack.copyWithCount(1);
            amountPerInput = amountPerInput == null ? new BigNumber(0) : amountPerInput.deepCopy();
        }
    }

    public record Result(boolean supported, List<PredictedDrop> drops, String reason) {
        public static Result success(List<PredictedDrop> drops) {
            return new Result(true, drops == null ? List.of() : List.copyOf(drops), "");
        }

        public static Result failure(String reason) {
            return new Result(false, List.of(), reason == null ? "unknown" : reason);
        }
    }
}
