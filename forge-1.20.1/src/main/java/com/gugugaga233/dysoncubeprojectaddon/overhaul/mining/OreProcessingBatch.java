package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyBuffer;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public final class OreProcessingBatch {
    private OreProcessingBatch() {
    }

    public static Result process(AbsoluteMiningInventory input, AbsoluteMiningInventory products,
                                 List<Entry> entries, long costPerOre,
                                 Function<BigNumber, BigNumber> quoteEnergy, Predicate<BigNumber> consumeEnergy) {
        OreProcessingBatchTerms base = new OreProcessingBatchTerms(costPerOre,
                BigInteger.ZERO, BigInteger.ZERO, BigInteger.ZERO);
        return process(input, products, entries, base.parallelCapacity(), base, quoteEnergy, consumeEnergy);
    }

    public static Result process(AbsoluteMiningInventory input, AbsoluteMiningInventory products,
                                 List<Entry> entries, OreProcessingBatchTerms terms, BigNumber pending,
                                 Function<BigNumber, BigNumber> quoteEnergy, Predicate<BigNumber> consumeEnergy) {
        return settle(input, products, entries, minimum(terms.parallelCapacity(), pending),
                terms::energyCost, terms::maximumInput, terms::outputAmount, quoteEnergy, (cost, taken) ->
                        cost.isZero() || consumeEnergy.test(cost));
    }

    public static Result processCell(OreProcessingCellInput input, AbsoluteMiningInventory products,
                                 List<Entry> entries, OreProcessingBatchTerms terms, BigNumber pending,
                                 Function<BigNumber, BigNumber> quoteEnergy,
                                 BiFunction<BigNumber, Map<ResourceLocation, BigNumber>, Boolean> settleCell) {
        return settle(null, products, entries, minimum(terms.parallelCapacity(), pending),
                terms::energyCost, terms::maximumInput, terms::outputAmount, quoteEnergy, settleCell,
                input::quoteDebit);
    }

    static Result process(AbsoluteMiningInventory input, AbsoluteMiningInventory products,
                                 List<Entry> entries, BigNumber parallelCapacity, long costPerOre,
                                 Function<BigNumber, BigNumber> quoteEnergy, Predicate<BigNumber> consumeEnergy) {
        return process(input, products, entries, parallelCapacity, new OreProcessingBatchTerms(costPerOre,
                BigInteger.ZERO, BigInteger.ZERO, BigInteger.ZERO), quoteEnergy, consumeEnergy);
    }

    private static Result process(AbsoluteMiningInventory input, AbsoluteMiningInventory products,
                                  List<Entry> entries, BigNumber parallelCapacity, OreProcessingBatchTerms terms,
                                  Function<BigNumber, BigNumber> quoteEnergy, Predicate<BigNumber> consumeEnergy) {
        return settle(input, products, entries, parallelCapacity, terms::energyCost,
                available -> OreProcessingMath.maxBatchByEnergy(available, terms.costPerInputFe(), terms.energyLevel()),
                terms::outputAmount, quoteEnergy, (cost, taken) -> cost.isZero() || consumeEnergy.test(cost));
    }

    private static Result settle(AbsoluteMiningInventory input, AbsoluteMiningInventory products,
                                 List<Entry> entries, BigNumber parallelCapacity,
                                 Function<BigNumber, BigNumber> energyCost,
                                 Function<BigNumber, BigNumber> maximumInput,
                                 BiFunction<BigNumber, Integer, BigNumber> outputAmount,
                                 Function<BigNumber, BigNumber> quoteEnergy,
                                 BiFunction<BigNumber, Map<ResourceLocation, BigNumber>, Boolean> commit) {
        return settle(input, products, entries, parallelCapacity, energyCost, maximumInput, outputAmount,
                quoteEnergy, commit, null);
    }

    private static Result settle(AbsoluteMiningInventory input, AbsoluteMiningInventory products,
                                 List<Entry> entries, BigNumber parallelCapacity,
                                 Function<BigNumber, BigNumber> energyCost,
                                 Function<BigNumber, BigNumber> maximumInput,
                                 BiFunction<BigNumber, Integer, BigNumber> outputAmount,
                                 Function<BigNumber, BigNumber> quoteEnergy,
                                 BiFunction<BigNumber, Map<ResourceLocation, BigNumber>, Boolean> commit,
                                 BiFunction<ResourceLocation, BigNumber, BigNumber> cellQuote) {
        BigNumber request = energyCost.apply(parallelCapacity);
        BigNumber capacity = parallelCapacity.deepCopy();
        if (request.signum() > 0) {
            BigNumber available = quoteEnergy.apply(request.deepCopy());
            if (available.compareTo(request) < 0) {
                capacity = minimum(parallelCapacity, maximumInput.apply(available)).deepCopy();
            }
        }
        if (capacity.signum() <= 0) return new Result(new BigNumber(0), request, "no_energy");

        Map<ResourceLocation, BigNumber> inputBalances = new LinkedHashMap<>();
        Map<ResourceLocation, BigNumber> productBalances = new LinkedHashMap<>();
        Map<ResourceLocation, BigNumber> taken = new LinkedHashMap<>();
        BigNumber processed = new BigNumber(0);
        String blocked = "no_ore";
        for (Entry entry : entries) {
            if (capacity.signum() <= 0) break;
            ResourceLocation inputId = entry.inputId();
            BigNumber permitted = entry.limit() == null ? capacity : minimum(capacity, entry.limit());
            BigNumber original = null;
            BigNumber debit;
            if (input != null) {
                original = inputBalances.get(inputId);
                if (original == null) original = input.getItemAmount(inputId);
                debit = BigNumberEnergyBuffer.quoteDebit(original, permitted);
            } else {
                if (taken.containsKey(inputId)) continue;
                debit = cellQuote.apply(inputId, permitted);
            }
            if (debit.signum() <= 0 || debit.compareTo(permitted) > 0) continue;
            BigNumber nextProcessed = measuredAddition(processed, debit);
            if (nextProcessed == null) continue;
            ItemStack output = entry.output();
            if (output.isEmpty()) continue;
            ResourceLocation outputId = BuiltInRegistries.ITEM.getKey(output.getItem());
            BigNumber previousProduct = productBalances.get(outputId);
            if (previousProduct == null) previousProduct = products.getItemAmount(outputId);
            BigNumber credited = measuredAddition(previousProduct,
                    outputAmount.apply(debit, output.getCount()));
            if (credited == null) {
                blocked = "output_full";
                continue;
            }
            BigNumber nextCapacity = capacity.deepCopy().subtract(debit.deepCopy());
            if (capacity.deepCopy().subtract(nextCapacity.deepCopy()).compareTo(debit) != 0) continue;
            if (original != null) inputBalances.put(inputId, original.deepCopy().subtract(debit.deepCopy()));
            taken.merge(inputId, debit.deepCopy(), (first, second) -> first.add(second));
            productBalances.put(outputId, credited);
            processed = nextProcessed;
            capacity = nextCapacity;
        }
        if (processed.signum() <= 0) return new Result(processed, new BigNumber(0), blocked);
        BigNumber cost = energyCost.apply(processed);
        if (!commit.apply(cost.deepCopy(), Map.copyOf(taken))) {
            return new Result(new BigNumber(0), cost, "no_energy");
        }
        if (input != null) input.replaceItemBalances(inputBalances);
        products.replaceItemBalances(productBalances);
        return new Result(processed, cost, "processed", Map.copyOf(taken));
    }

    private static BigNumber measuredAddition(BigNumber balance, BigNumber amount) {
        BigNumber after = balance.deepCopy().add(amount.deepCopy());
        if (after.deepCopy().subtract(balance.deepCopy()).compareTo(amount) != 0
                || after.deepCopy().subtract(amount.deepCopy()).compareTo(balance) != 0) return null;
        return after;
    }

    private static BigNumber minimum(BigNumber first, BigNumber second) {
        return first.compareTo(second) <= 0 ? first : second;
    }

    public record Entry(ResourceLocation inputId, ItemStack output, BigNumber limit) {
        public Entry(ResourceLocation inputId, ItemStack output) {
            this(inputId, output, null);
        }
    }

    public record Result(BigNumber processed, BigNumber energyCost, String status,
                         Map<ResourceLocation, BigNumber> taken) {
        public Result(BigNumber processed, BigNumber energyCost, String status) {
            this(processed, energyCost, status, Map.of());
        }
    }
}
