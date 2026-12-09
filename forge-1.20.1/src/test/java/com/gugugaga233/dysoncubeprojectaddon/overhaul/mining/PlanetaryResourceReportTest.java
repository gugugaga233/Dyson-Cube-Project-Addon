package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

import static org.junit.jupiter.api.Assertions.*;

import com.gugugaga233.dysoncubeprojectaddon.ForgeVanillaBootstrapExtension;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ForgeVanillaBootstrapExtension.class)
class PlanetaryResourceReportTest {
    @Test
    void commandRootRegistrationOrderDoesNotGrantAccessToAdminSibling() {
        for (boolean reportFirst : new boolean[]{false, true}) {
            var dispatcher = new CommandDispatcher<CommandSourceStack>();
            if (reportFirst) PlanetaryResourceReport.register(dispatcher, "dysoncubeproject");
            dispatcher.register(Commands.literal("dysoncubeproject")
                    .requires(source -> source.hasPermission(4))
                    .then(Commands.literal("give_compressed").executes(context -> 1)));
            if (!reportFirst) PlanetaryResourceReport.register(dispatcher, "dysoncubeproject");
            var root = dispatcher.getRoot().getChild("dysoncubeproject");
            assertFalse(root.canUse(source(2)));
            assertTrue(root.canUse(source(4)));
            assertFalse(root.getChild("export_planetary_resources").canUse(source(2)));
            assertTrue(root.getChild("export_planetary_resources").canUse(source(4)));
        }
    }

    private static CommandSourceStack source(int permission) {
        return new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null,
                permission, "test", Component.literal("test"), null, null);
    }
}
