package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCpuSessionTestSupport.fixture;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCpuSessionTestSupport.plan;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingSimulationRequester;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.crafting.execution.CraftingSubmitResult;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.NetworkWorkbenchCraftingPlan;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchRecipe;
import com.gugugaga233.dysoncubeprojectaddon.mixin.ae2.DysonCraftingServiceSessionsMixin;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

@Isolated("Uses the shared registered CPU-session test fixture")
class DysonCraftingServiceSessionsMixinTest {
    @Test
    void nativeSubmissionKeepsOriginalRequesterSelectedCpuSourceAndPriority() throws Exception {
        var fixture = fixture();
        var mixin = mixin(fixture.network.grid);
        var requester = new DysonCpuSessionTestSupport.Requester(fixture);
        var nativePlan = plan(AEItemKey.of(Items.IRON_INGOT), 1,
                AEItemKey.of(Items.GOLD_INGOT), 1, 16, true);
        Object[][] captured = new Object[1][];
        Operation<ICraftingSubmitResult> original = arguments -> {
            captured[0] = arguments;
            return CraftingSubmitResult.CPU_BUSY;
        };

        Object result = submitMethod().invoke(mixin, nativePlan, requester, fixture.cpu, false, SOURCE, original);
        assertSame(CraftingSubmitResult.CPU_BUSY, result);
        assertSame(nativePlan, captured[0][0]);
        assertSame(requester, captured[0][1]);
        assertSame(fixture.cpu, captured[0][2]);
        assertEquals(false, captured[0][3]);
        assertSame(SOURCE, captured[0][4]);
    }

    @Test
    void machineOrMissingSimulationRequesterUsesOriginalCalculationWithoutDroppingContext() throws Exception {
        var fixture = fixture();
        var mixin = mixin(fixture.network.grid);
        var nativePlan = plan(AEItemKey.of(Items.IRON_INGOT), 1,
                AEItemKey.of(Items.GOLD_INGOT), 1, 16, true);
        Future<ICraftingPlan> expected = CompletableFuture.completedFuture(nativePlan);
        Object[][] captured = new Object[1][];
        Operation<Future<ICraftingPlan>> original = arguments -> {
            captured[0] = arguments;
            return expected;
        };
        ICraftingSimulationRequester requester = () -> SOURCE;
        Method handler = DysonCraftingServiceSessionsMixin.class.getDeclaredMethod(
                "dcpAddon$planMountedDysonInputs", Level.class, ICraftingSimulationRequester.class,
                AEKey.class, long.class, CalculationStrategy.class, Operation.class);
        handler.setAccessible(true);
        Object result = handler.invoke(mixin, null, requester, nativePlan.finalOutput().what(), 7L,
                CalculationStrategy.values()[0], original);
        assertSame(expected, result);
        assertSame(requester, captured[0][1]);
        assertEquals(7L, captured[0][3]);
        assertSame(nativePlan.finalOutput().what(), captured[0][2]);
        assertSame(expected, handler.invoke(mixin, null, null, nativePlan.finalOutput().what(), 7L,
                CalculationStrategy.values()[0], original));
    }

    @Test
    void directSubmissionRequiresPlayerSourceAndKeepsRequesterOnTheSameGrid() throws Exception {
        var fixture = fixture();
        var mixin = mixin(fixture.network.grid);
        var ingots = AEItemKey.of(Items.IRON_INGOT);
        var blocks = AEItemKey.of(Items.IRON_BLOCK);
        var recipe = new WorkbenchRecipe<>("session-mixin", blocks, CraftingQuantity.one(),
                Map.of(ingots, CraftingQuantity.of(9)), true);
        var execution = DysonWorkbenchBatchExecutor.planNewOutput(blocks, CraftingQuantity.one(),
                Map.of(ingots, CraftingQuantity.of(9)), key -> key.equals(blocks) ? List.of(recipe) : List.of());
        var direct = new NetworkWorkbenchCraftingPlan(fixture.network.grid, execution,
                new GenericStack(blocks, 1), UUID.randomUUID());
        Operation<ICraftingSubmitResult> original = arguments -> {
            throw new AssertionError("a direct plan must not be sent to the native executor");
        };
        var requester = new DysonCpuSessionTestSupport.Requester(fixture);
        Method eligibility = DysonCraftingServiceSessionsMixin.class.getDeclaredMethod(
                "dcpAddon$canSubmitMountedBatch", NetworkWorkbenchCraftingPlan.class,
                ICraftingRequester.class, IActionSource.class);
        eligibility.setAccessible(true);
        assertEquals(true, eligibility.invoke(mixin, direct, requester, playerSource()));
        assertEquals(false, eligibility.invoke(mixin, direct, requester, SOURCE));
        assertSame(CraftingSubmitResult.INCOMPLETE_PLAN, submitMethod().invoke(mixin, direct,
                null, fixture.cpu, true, SOURCE, original));
        assertSame(CraftingSubmitResult.INCOMPLETE_PLAN, submitMethod().invoke(mixin, direct,
                null, fixture.cpu, true, null, original));
        var otherFixture = fixture();
        assertEquals(false, eligibility.invoke(mixin, direct,
                new DysonCpuSessionTestSupport.Requester(otherFixture), playerSource()));
        assertFalse(fixture.logic.hasJob());
    }

    private static IActionSource playerSource() {
        return (IActionSource) Proxy.newProxyInstance(IActionSource.class.getClassLoader(),
                new Class<?>[]{IActionSource.class}, (proxy, method, arguments) -> {
                    if (method.getName().equals("player")) return Optional.of(new Object());
                    if (method.getName().equals("toString")) return "player action source";
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test
    void busyCpuCanAcceptOnlyEligibleExtraSession() throws Exception {
        var fixture = fixture();
        var mixin = mixin(fixture.network.grid);
        var input = AEItemKey.of(Items.IRON_INGOT);
        var nativePlan = plan(input, 1, AEItemKey.of(Items.GOLD_INGOT), 1, 16, true);
        fixture.network.inventory.contents.add(input, 2);
        assertTrue(fixture.logic.trySubmitJob(fixture.network.grid, nativePlan, SOURCE, null).successful());
        Method handler = DysonCraftingServiceSessionsMixin.class.getDeclaredMethod(
                "dcpAddon$canJoinBusyCpu", CraftingCPUCluster.class, Operation.class, ICraftingPlan.class);
        handler.setAccessible(true);
        Operation<Boolean> original = arguments -> true;
        assertEquals(false, handler.invoke(mixin, fixture.cpu, original, nativePlan));
        assertEquals(true, handler.invoke(mixin, fixture.cpu, original,
                plan(input, 1, AEItemKey.of(Items.GOLD_INGOT), 1, 8192, true)));
    }

    private static DysonCraftingServiceSessionsMixin mixin(IGrid grid) throws ReflectiveOperationException {
        var mixin = new DysonCraftingServiceSessionsMixin() {};
        Field field = DysonCraftingServiceSessionsMixin.class.getDeclaredField("grid");
        field.setAccessible(true);
        field.set(mixin, grid);
        return mixin;
    }

    private static Method submitMethod() throws NoSuchMethodException {
        Method method = DysonCraftingServiceSessionsMixin.class.getDeclaredMethod(
                "dcpAddon$submitMountedDysonInputs", ICraftingPlan.class, ICraftingRequester.class,
                ICraftingCPU.class, boolean.class, IActionSource.class, Operation.class);
        method.setAccessible(true);
        return method;
    }
}
