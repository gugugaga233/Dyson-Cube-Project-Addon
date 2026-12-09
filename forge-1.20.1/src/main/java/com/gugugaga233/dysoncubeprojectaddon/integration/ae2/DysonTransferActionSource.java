package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import java.util.Optional;
import net.minecraft.world.entity.player.Player;

record DysonTransferActionSource(IActionSource delegate) implements IActionSource {
    static IActionSource wrap(IActionSource source) {
        return source instanceof DysonTransferActionSource ? source : new DysonTransferActionSource(source);
    }

    @Override
    public Optional<Player> player() {
        return delegate.player();
    }

    @Override
    public Optional<IActionHost> machine() {
        return delegate.machine();
    }

    @Override
    public <T> Optional<T> context(Class<T> type) {
        return type == DysonTransferActionSource.class
                ? Optional.of(type.cast(this)) : delegate.context(type);
    }
}
