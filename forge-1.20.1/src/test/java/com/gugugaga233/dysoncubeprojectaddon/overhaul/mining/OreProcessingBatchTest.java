package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.gugugaga233.dysoncubeprojectaddon.ForgeVanillaBootstrapExtension;
import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyBuffer;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ForgeVanillaBootstrapExtension.class)
final class OreProcessingBatchTest {
    private final AbsoluteMiningInventory input = new AbsoluteMiningInventory();
    private final AbsoluteMiningInventory products = new AbsoluteMiningInventory();
    private final BigNumberEnergyBuffer energy = new BigNumberEnergyBuffer(() -> {});
    private final ItemStack ore = new ItemStack(Items.RAW_IRON);
    private final ItemStack product = new ItemStack(Items.IRON_INGOT, 2);
    private final ResourceLocation oreId = BuiltInRegistries.ITEM.getKey(ore.getItem());
    private final ResourceLocation productId = BuiltInRegistries.ITEM.getKey(product.getItem());

    @Test
    void partialEnergyProcessesOnlyAffordableOreAndPersistsBothBalances() {
        input.addItem(ore, BigNumber.valueOf(40));
        energy.receive(BigNumber.valueOf(35), false);

        OreProcessingBatch.Result result = process(40, 10);

        assertEquals("processed", result.status());
        assertAmount(3, result.processed());
        assertAmount(30, result.energyCost());
        assertAmount(37, reload(input).getItemAmount(oreId));
        assertAmount(6, reload(products).getItemAmount(productId));
        assertAmount(5, energy.balance());
        assertEquals("no_energy", process(40, 10).status());
        assertAmount(37, input.getItemAmount(oreId));
        assertAmount(6, products.getItemAmount(productId));
    }

    @Test
    void baseCapacityAllowsOneInputAndDoesNotOvercharge() {
        input.addItem(ore, BigNumber.valueOf(8));
        energy.receive(BigNumber.valueOf(50), false);

        List<OreProcessingBatch.Entry> entries = List.of(new OreProcessingBatch.Entry(oreId, product));
        OreProcessingBatch.Result result = OreProcessingBatch.process(input, products, entries, 10,
                amount -> energy.extract(amount, true),
                amount -> energy.extract(amount, false).compareTo(amount) == 0);

        assertAmount(1, result.processed());
        assertAmount(7, input.getItemAmount(oreId));
        assertAmount(2, products.getItemAmount(productId));
        assertAmount(40, energy.balance());
    }

    @Test
    void refusedChargeChangesNeitherInventory() {
        input.addItem(ore, BigNumber.valueOf(4));
        products.addItem(product, BigNumber.valueOf(7));
        List<OreProcessingBatch.Entry> entries = List.of(new OreProcessingBatch.Entry(oreId, product));

        OreProcessingBatch.Result result = OreProcessingBatch.process(input, products, entries,
                BigNumber.valueOf(4), 10, requested -> requested, amount -> false);

        assertEquals("no_energy", result.status());
        assertAmount(0, result.processed());
        assertAmount(4, reload(input).getItemAmount(oreId));
        assertAmount(7, reload(products).getItemAmount(productId));
    }

    @Test
    void noChargeOrOutputWhenInputCannotActuallyDecrease() {
        BigNumber huge = BigNumber.scientific("1", "100");
        input.addItem(ore, huge);
        energy.receive(BigNumber.valueOf(50), false);

        assertAmount(0, process(1, 10).processed());
        assertEquals(0, huge.compareTo(input.getItemAmount(oreId)));
        assertAmount(0, products.getItemAmount(productId));
        assertAmount(50, energy.balance());
    }

    @Test
    void swallowedProductLeavesTheOreAndEnergyUntouched() {
        BigNumber huge = BigNumber.scientific("1", "100");
        input.addItem(ore, BigNumber.valueOf(3));
        products.addItem(product, huge);
        energy.receive(BigNumber.valueOf(50), false);

        assertEquals("output_full", process(3, 10).status());
        assertAmount(3, input.getItemAmount(oreId));
        assertEquals(0, huge.compareTo(products.getItemAmount(productId)));
        assertAmount(50, energy.balance());
    }

    @Test
    void freeProcessingDoesNotRequireEnergy() {
        input.addItem(ore, BigNumber.valueOf(3));

        assertAmount(2, process(2, 0).processed());
        assertAmount(1, input.getItemAmount(oreId));
        assertAmount(4, products.getItemAmount(productId));
        assertAmount(0, energy.balance());
    }

    @Test
    void multipleEnergySourcesOnlyDebitWhenTheyCanCoverTheWholeRequest() {
        BigNumberEnergyBuffer port = new BigNumberEnergyBuffer(() -> {});
        energy.receive(BigNumber.valueOf(17), false);
        port.receive(BigNumber.valueOf(16), false);

        assertAmount(33, OreProcessingEnergy.transfer(BigNumber.valueOf(40), sources(port), true));
        assertAmount(0, OreProcessingEnergy.transfer(BigNumber.valueOf(40), sources(port), false));
        assertAmount(17, energy.balance());
        assertAmount(16, port.balance());
        assertAmount(30, OreProcessingEnergy.transfer(BigNumber.valueOf(30), sources(port), false));
        assertAmount(0, energy.balance());
        assertAmount(3, port.balance());
    }

    private List<OreProcessingEnergy.Source> sources(BigNumberEnergyBuffer port) {
        return List.of(new OreProcessingEnergy.Source(energy.balance(), amount -> energy.extract(amount, false)),
                new OreProcessingEnergy.Source(port.balance(), amount -> port.extract(amount, false)));
    }

    private OreProcessingBatch.Result process(long capacity, long cost) {
        return OreProcessingBatch.process(input, products,
                List.of(new OreProcessingBatch.Entry(oreId, product)), BigNumber.valueOf(capacity), cost,
                amount -> energy.extract(amount, true),
                amount -> energy.extract(amount, false).compareTo(amount) == 0);
    }

    private static AbsoluteMiningInventory reload(AbsoluteMiningInventory inventory) {
        AbsoluteMiningInventory restored = new AbsoluteMiningInventory();
        restored.load(inventory.save());
        return restored;
    }

    private static void assertAmount(long expected, BigNumber actual) {
        assertEquals(0, BigNumber.valueOf(expected).compareTo(actual), actual::toScientificString);
    }
}
