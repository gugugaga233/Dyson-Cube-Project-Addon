package com.gugugaga233.dysoncubeprojectaddon.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.mixin.client.EMRailEjectorScreenMixin;
import com.gugugaga233.dysoncubeprojectaddon.mixin.client.RayReceiverScreenMixin;
import com.hrznstudio.titanium.api.IFactory;
import com.hrznstudio.titanium.api.client.IScreenAddon;
import com.hrznstudio.titanium.client.screen.asset.IAssetProvider;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

class DCPScreenAddonPolicyTest {
    @Test
    void preservesThirdPartyAddonsAndTheirOrderWithoutEagerCreation() {
        ThirdPartyAddon translationAddon = new ThirdPartyAddon();
        ThirdPartyAddon decorationAddon = new ThirdPartyAddon();
        AtomicInteger creations = new AtomicInteger();
        List<IFactory<? extends IScreenAddon>> original = List.of(
                () -> { creations.incrementAndGet(); return translationAddon; },
                () -> decorationAddon);

        List<IFactory<? extends IScreenAddon>> filtered = DCPScreenAddonPolicy.replaceOriginalAddons(original);

        assertEquals(0, creations.get());
        assertEquals(2, filtered.size());
        assertSame(translationAddon, filtered.get(0).create());
        assertSame(decorationAddon, filtered.get(1).create());
        assertEquals(1, creations.get());
        filtered.clear();
        assertEquals(2, original.size());
    }

    @ParameterizedTest
    @MethodSource("originalAddons")
    void suppressesOnlyOriginalDysonAddonAndKeepsOtherInstances(IScreenAddon oldAddon) {
        ThirdPartyAddon translationAddon = new ThirdPartyAddon();
        List<IFactory<? extends IScreenAddon>> filtered = DCPScreenAddonPolicy.replaceOriginalAddons(
                List.of(() -> oldAddon, () -> translationAddon));

        IScreenAddon suppressed = filtered.getFirst().create();
        assertNotSame(oldAddon, suppressed);
        assertFalse(suppressed.isFocused());
        suppressed.drawBackgroundLayer(null, null, null, 0, 0, 0, 0, 0.0F);
        suppressed.drawForegroundLayer(null, null, null, 0, 0, 0, 0, 0.0F);
        assertSame(translationAddon, filtered.get(1).create());
    }

    @ParameterizedTest
    @ValueSource(classes = {EMRailEjectorScreenMixin.class, RayReceiverScreenMixin.class})
    void screenEntryPreservesFactoriesAndAppendsAllEnhancedAddonsLazily(Class<?> mixinClass)
            throws ReflectiveOperationException {
        ThirdPartyAddon firstThirdParty = new ThirdPartyAddon();
        ThirdPartyAddon middleThirdParty = new ThirdPartyAddon();
        ThirdPartyAddon lastThirdParty = new ThirdPartyAddon();
        List<IScreenAddon> oldAddons = originalAddons().toList();
        List<String> creations = new ArrayList<>();
        List<IFactory<? extends IScreenAddon>> original = List.of(
                trackingFactory("first", firstThirdParty, creations),
                trackingFactory("old-progress", oldAddons.get(0), creations),
                trackingFactory("middle", middleThirdParty, creations),
                trackingFactory("old-subscribe", oldAddons.get(1), creations),
                trackingFactory("old-unsubscribe", oldAddons.get(2), creations),
                trackingFactory("last", lastThirdParty, creations));
        CallbackInfoReturnable<List<IFactory<? extends IScreenAddon>>> callback =
                new CallbackInfoReturnable<>("getScreenAddons", true, original);
        AtomicInteger sphereIdReads = new AtomicInteger();

        replaceScreenAddons(mixinClass, callback, () -> {
            sphereIdReads.incrementAndGet();
            return "";
        });

        List<IFactory<? extends IScreenAddon>> addons = callback.getReturnValue();
        assertTrue(callback.isCancelled());
        assertNotSame(original, addons);
        assertEquals(9, addons.size());
        assertEquals(6, original.size());
        assertTrue(creations.isEmpty());
        assertEquals(0, sphereIdReads.get());

        List<IScreenAddon> created = addons.stream().map(factory -> (IScreenAddon) factory.create()).toList();
        assertEquals(List.of("first", "old-progress", "middle", "old-subscribe", "old-unsubscribe", "last"),
                creations);
        assertSame(firstThirdParty, created.get(0));
        assertSame(middleThirdParty, created.get(2));
        assertSame(lastThirdParty, created.get(5));
        assertSuppressed(oldAddons.get(0), created.get(1));
        assertSuppressed(oldAddons.get(1), created.get(3));
        assertSuppressed(oldAddons.get(2), created.get(4));
        DysonProgressGuiAddon progress = assertInstanceOf(DysonProgressGuiAddon.class, created.get(6));
        SubscribeDysonGuiAddon subscribe = assertInstanceOf(SubscribeDysonGuiAddon.class, created.get(7));
        UnsubscribeDysonGuiAddon unsubscribe = assertInstanceOf(UnsubscribeDysonGuiAddon.class, created.get(8));
        assertEquals(DysonProgressGuiAddon.STATUS_POS_X, progress.getPosX());
        assertEquals(DysonProgressGuiAddon.STATUS_POS_Y, progress.getPosY());
        assertEquals(9, subscribe.getPosX());
        assertEquals(84, subscribe.getPosY());
        assertEquals(27, unsubscribe.getPosX());
        assertEquals(84, unsubscribe.getPosY());
        assertEquals(2, sphereIdReads.get());

        for (IScreenAddon addon : created.subList(0, original.size())) {
            addon.drawBackgroundLayer(null, null, null, 0, 0, 0, 0, 0.0F);
            addon.drawForegroundLayer(null, null, null, 0, 0, 0, 0, 0.0F);
        }
        for (ThirdPartyAddon addon : List.of(firstThirdParty, middleThirdParty, lastThirdParty)) {
            assertEquals(1, addon.backgroundDraws);
            assertEquals(1, addon.foregroundDraws);
        }
        addons.clear();
        assertSame(firstThirdParty, original.getFirst().create());
        assertEquals(6, original.size());
    }

    @ParameterizedTest
    @ValueSource(classes = {EMRailEjectorScreenMixin.class, RayReceiverScreenMixin.class})
    void screenEntryKeepsExistingEnhancedInstancesAndDoesNotAccumulateOnReopen(Class<?> mixinClass)
            throws ReflectiveOperationException {
        List<IScreenAddon> existing = List.of(new DysonProgressGuiAddon("", 1, 2),
                new SubscribeDysonGuiAddon("", 3, 4), new UnsubscribeDysonGuiAddon(5, 6));
        List<IFactory<? extends IScreenAddon>> original = List.of(
                () -> existing.get(0), () -> existing.get(1), () -> existing.get(2));
        CallbackInfoReturnable<List<IFactory<? extends IScreenAddon>>> first =
                new CallbackInfoReturnable<>("getScreenAddons", true, original);
        CallbackInfoReturnable<List<IFactory<? extends IScreenAddon>>> reopened =
                new CallbackInfoReturnable<>("getScreenAddons", true, original);

        replaceScreenAddons(mixinClass, first, () -> "");
        replaceScreenAddons(mixinClass, reopened, () -> "");

        assertNotSame(first.getReturnValue(), reopened.getReturnValue());
        assertEquals(3, original.size());
        for (var callback : List.of(first, reopened)) {
            assertTrue(callback.isCancelled());
            assertEquals(6, callback.getReturnValue().size());
            for (int index = 0; index < existing.size(); index++) {
                assertSame(existing.get(index), callback.getReturnValue().get(index).create());
            }
            assertInstanceOf(DysonProgressGuiAddon.class, callback.getReturnValue().get(3).create());
            assertInstanceOf(SubscribeDysonGuiAddon.class, callback.getReturnValue().get(4).create());
            assertInstanceOf(UnsubscribeDysonGuiAddon.class, callback.getReturnValue().get(5).create());
        }
    }

    private static Stream<IScreenAddon> originalAddons() {
        return Stream.of(
                new com.buuz135.dysoncubeproject.client.gui.DysonProgressGuiAddon("original", 60, 15),
                new com.buuz135.dysoncubeproject.client.gui.SubscribeDysonGuiAddon("original", 9, 84),
                new com.buuz135.dysoncubeproject.client.gui.UnsubscribeDysonGuiAddon(27, 84));
    }

    private static IFactory<? extends IScreenAddon> trackingFactory(
            String name, IScreenAddon addon, List<String> creations) {
        return () -> {
            creations.add(name);
            return addon;
        };
    }

    private static void assertSuppressed(IScreenAddon original, IScreenAddon suppressed) {
        assertNotSame(original, suppressed);
        assertFalse(suppressed instanceof com.buuz135.dysoncubeproject.client.gui.DysonProgressGuiAddon);
        assertFalse(suppressed instanceof com.buuz135.dysoncubeproject.client.gui.SubscribeDysonGuiAddon);
        assertFalse(suppressed instanceof com.buuz135.dysoncubeproject.client.gui.UnsubscribeDysonGuiAddon);
    }

    private static void replaceScreenAddons(Class<?> mixinClass,
            CallbackInfoReturnable<List<IFactory<? extends IScreenAddon>>> callback,
            Supplier<String> sphereId) throws ReflectiveOperationException {
        Method entry = mixinClass.getDeclaredMethod("dcpAddon$replaceScreenAddons",
                CallbackInfoReturnable.class, Supplier.class);
        entry.setAccessible(true);
        entry.invoke(null, callback, sphereId);
    }

    private static final class ThirdPartyAddon implements IScreenAddon {
        private boolean focused;
        private int backgroundDraws;
        private int foregroundDraws;

        @Override
        public void drawBackgroundLayer(GuiGraphics graphics, Screen screen, IAssetProvider assets,
                                         int guiX, int guiY, int mouseX, int mouseY, float partialTicks) {
            backgroundDraws++;
        }

        @Override
        public void drawForegroundLayer(GuiGraphics graphics, Screen screen, IAssetProvider assets,
                                         int guiX, int guiY, int mouseX, int mouseY, float partialTicks) {
            foregroundDraws++;
        }

        @Override public boolean isFocused() { return focused; }
        @Override public void setFocused(boolean focused) { this.focused = focused; }
    }
}
