package com.gugugaga233.dysoncubeprojectaddon.mixin;

import com.hrznstudio.titanium.block.BasicTileBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.Test;
import org.mob.dysoncubeproject.block.entity.EMRailEjectorBlockEntity;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class EMRailEjectorBlockEntityMixinTest {
    @Test
    void constructorHookMatchesCoreConstructor() throws Exception {
        var constructor = EMRailEjectorBlockEntity.class.getDeclaredConstructor(
                BasicTileBlock.class, BlockPos.class, BlockState.class);
        Class<?>[] expected = Stream.concat(Arrays.stream(constructor.getParameterTypes()),
                Stream.of(CallbackInfo.class)).toArray(Class<?>[]::new);
        var handler = Arrays.stream(EMRailEjectorBlockEntityMixin.class.getDeclaredMethods())
                .filter(method -> method.getName().equals("dcpAddon$acceptCompressedItems"))
                .findFirst().orElseThrow();

        assertArrayEquals(expected, handler.getParameterTypes());
    }
}
