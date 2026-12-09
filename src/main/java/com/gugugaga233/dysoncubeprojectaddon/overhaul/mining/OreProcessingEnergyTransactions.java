package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Action;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Receipt;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class OreProcessingEnergyTransactions {
    public static final String NBT_KEY = "processingEnergyTransactions";
    private static final ResourceLocation ENERGY =
            ResourceLocation.fromNamespaceAndPath("dysoncubeproject_addon", "processing_energy_fe");
    private UUID identity = UUID.randomUUID();
    private OreProcessingInputTransactions journal = new OreProcessingInputTransactions(false);
    private Tag unreadable;

    public UUID identity() {
        return unreadable == null ? identity : null;
    }

    public Receipt receipt(UUID transactionId) {
        return unreadable == null ? journal.get(transactionId) : null;
    }

    public boolean retain(UUID accountId, UUID transactionId, boolean protect) {
        return unreadable == null && identity.equals(accountId)
                && (protect ? journal.protect(transactionId) : journal.release(transactionId));
    }

    public Result apply(BigNumber available, UUID accountId, UUID transactionId,
                        BigNumber amount, Action action) {
        if (unreadable != null || available == null || available.signum() < 0
                || !identity.equals(accountId)) return new Result(false, false, available);
        Map<ResourceLocation, BigNumber> balance = new LinkedHashMap<>();
        balance.put(ENERGY, available.deepCopy());
        Receipt previous = journal.get(transactionId);
        if (!journal.apply(balance, transactionId, ENERGY, amount, action)) {
            return new Result(false, false, available);
        }
        return new Result(true, !Objects.equals(previous, journal.get(transactionId)),
                balance.getOrDefault(ENERGY, new BigNumber(0)));
    }

    public void write(CompoundTag owner) {
        if (unreadable != null) {
            owner.put(NBT_KEY, unreadable.copy());
            return;
        }
        CompoundTag tag = new CompoundTag();
        tag.putInt("version", 1);
        tag.putUUID("account", identity);
        tag.put("journal", journal.save());
        owner.put(NBT_KEY, tag);
    }

    public static OreProcessingEnergyTransactions read(CompoundTag owner) {
        var result = new OreProcessingEnergyTransactions();
        Tag encoded = owner.get(NBT_KEY);
        if (encoded == null) return result;
        try {
            if (!(encoded instanceof CompoundTag tag) || tag.getAllKeys().size() != 3
                    || !tag.contains("version", Tag.TAG_INT) || tag.getInt("version") != 1
                    || !tag.hasUUID("account") || !tag.contains("journal", Tag.TAG_COMPOUND)) {
                throw new IllegalStateException("Invalid ore processing energy account");
            }
            var journal = OreProcessingInputTransactions.load(tag.getCompound("journal"), false);
            for (Tag entry : tag.getCompound("journal").getList("receipts", Tag.TAG_COMPOUND)) {
                if (!ENERGY.toString().equals(((CompoundTag) entry).getString("input"))) {
                    throw new IllegalStateException("Unexpected resource in ore processing energy receipt");
                }
            }
            result.identity = tag.getUUID("account");
            result.journal = journal;
        } catch (RuntimeException failure) {
            result.unreadable = encoded.copy();
        }
        return result;
    }

    public record Result(boolean accepted, boolean changed, BigNumber remaining) {
        public Result {
            remaining = remaining == null ? new BigNumber(0) : remaining.deepCopy();
        }

        @Override public BigNumber remaining() { return remaining.deepCopy(); }
    }
}
