package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

class DysonIOPortCacheTest {
    @Test
    void comparesCellIdentityByItemAndComponentsInsteadOfObjectReference() {
        ItemStack cached = new ItemStack(Items.DIAMOND);
        ItemStack equivalent = cached.copy();
        assertTrue(DysonCellStackIdentity.same(cached, equivalent));
        assertTrue(DysonCellStackIdentity.same(cached, cached));
    }

    @Test
    void invalidatesWhenCellComponentsChangeOnTheSameMutableStack() {
        ItemStack current = new ItemStack(Items.DIAMOND);
        ItemStack cached = current.copy();
        current.set(DataComponents.CUSTOM_NAME, Component.literal("changed"));
        assertFalse(DysonCellStackIdentity.same(cached, current));
    }

    @Test
    void detectsComponentChangesEvenWhenTheStackReferenceIsReused() {
        ItemStack current = new ItemStack(Items.DIAMOND);
        ItemStack cached = current.copy();
        current.set(DataComponents.CUSTOM_NAME, Component.literal("changed"));

        assertTrue(DysonCellStackIdentity.changed(cached, current, current));
    }
}
