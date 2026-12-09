package com.gugugaga233.dysoncubeprojectaddon.integration.botania;

import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

final class ManaTransfer {
    static final int MAX_POOLS = 6;
    static final long MAX_PER_CALL = (long) MAX_POOLS * Integer.MAX_VALUE;

    private ManaTransfer() {
    }

    static BigNumber push(BigNumber requested, PoolLookup lookup) {
        long remaining = boundedRequest(requested);
        long accepted = 0L;
        if (lookup == null) return new BigNumber(0);
        for (int face = 0; face < MAX_POOLS && remaining > 0L; face++) {
            try {
                Pool pool = lookup.find(face);
                if (pool == null) continue;
                int before = pool.getCurrentMana();
                int maximum = pool.getMaxMana();
                if (before < 0 || maximum <= before) continue;
                int offered = (int) Math.min(remaining, (long) maximum - before);
                long received = deliver(pool, before, offered);
                accepted += received;
                remaining -= received;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
                continue;
            }
        }
        return BigNumber.valueOf(accepted);
    }

    private static long deliver(Pool pool, int before, int offered) {
        try {
            pool.receiveMana(offered);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            return observedCredit(pool, before, offered);
        }
        return observedCredit(pool, before, offered);
    }

    private static long observedCredit(Pool pool, int before, int offered) {
        try {
            return Math.min(offered, Math.max(0L, (long) pool.getCurrentMana() - before));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            return offered;
        }
    }

    static long boundedRequest(BigNumber requested) {
        if (requested == null || requested.signum() <= 0) return 0L;
        if (requested.compareTo(BigNumber.valueOf(MAX_PER_CALL)) >= 0) return MAX_PER_CALL;
        return Math.max(0L, Math.min(MAX_PER_CALL, requested.quoteChunk(MAX_PER_CALL)));
    }

    interface Pool {
        int getCurrentMana() throws ReflectiveOperationException;

        int getMaxMana() throws ReflectiveOperationException;

        void receiveMana(int amount) throws ReflectiveOperationException;
    }

    @FunctionalInterface
    interface PoolLookup {
        Pool find(int face) throws ReflectiveOperationException;
    }
}
