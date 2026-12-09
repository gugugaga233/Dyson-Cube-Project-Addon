package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyBuffer;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class OreProcessingEnergy {
    private OreProcessingEnergy() {
    }

    public static BigNumber transfer(BigNumber requested, List<Source> sources, boolean simulate) {
        BigNumber remaining = requested.deepCopy();
        List<Runnable> debits = new ArrayList<>();
        for (Source source : sources) {
            if (remaining.signum() <= 0) break;
            BigNumber amount = BigNumberEnergyBuffer.quoteDebit(source.balance(), remaining);
            if (amount.signum() <= 0) continue;
            BigNumber after = remaining.deepCopy().subtract(amount.deepCopy());
            if (remaining.deepCopy().subtract(after.deepCopy()).compareTo(amount) != 0) continue;
            remaining = after;
            if (!simulate) debits.add(() -> source.debit().accept(amount));
        }
        BigNumber paid = requested.deepCopy().subtract(remaining);
        if (simulate) return paid;
        if (remaining.signum() != 0) return new BigNumber(0);
        debits.forEach(Runnable::run);
        return requested.deepCopy();
    }

    public record Source(BigNumber balance, Consumer<BigNumber> debit) {
    }
}
