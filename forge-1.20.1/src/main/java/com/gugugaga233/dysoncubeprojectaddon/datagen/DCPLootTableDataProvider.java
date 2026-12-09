/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.hrznstudio.titanium.datagenerator.loot.TitaniumLootTableProvider
 *  com.hrznstudio.titanium.datagenerator.loot.block.BasicBlockLootTables
 *  net.minecraft.core.HolderLookup$Provider
 *  net.minecraft.data.DataGenerator
 *  net.minecraft.world.level.block.Block
 */
package com.gugugaga233.dysoncubeprojectaddon.datagen;

import com.hrznstudio.titanium.datagenerator.loot.TitaniumLootTableProvider;
import com.hrznstudio.titanium.datagenerator.loot.block.BasicBlockLootTables;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.data.DataGenerator;
import net.minecraft.world.level.block.Block;

public class DCPLootTableDataProvider
extends TitaniumLootTableProvider {
    private final Supplier<List<Block>> blocksToProcess;

    public DCPLootTableDataProvider(DataGenerator dataGenerator, Supplier<List<Block>> blocks) {
        super(dataGenerator, net.minecraftforge.common.util.NonNullLazy.of(blocks::get));
        this.blocksToProcess = blocks;
    }

    protected BasicBlockLootTables createBlockLootTables() {
        return new BasicBlockLootTables(net.minecraftforge.common.util.NonNullLazy.of(this.blocksToProcess::get)){

            protected void generate() {
                // Titanium supplies custom machine NBT drops; plain overhaul
                // blocks still need the same self-drop tables as the source.
                for (Block block : blocksToProcess.get()) {
                    dropSelf(block);
                }
                super.generate();
            }
        };
    }
}


