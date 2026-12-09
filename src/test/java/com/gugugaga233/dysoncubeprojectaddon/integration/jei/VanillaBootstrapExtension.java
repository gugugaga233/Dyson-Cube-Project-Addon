package com.gugugaga233.dysoncubeprojectaddon.integration.jei;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import com.gugugaga233.dysoncubeprojectaddon.testsupport.TestRuntimeRegistrationContext;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Boots the minimum vanilla static state needed to touch {@code BuiltInRegistries},
 * {@code Items} and recipe classes from a plain JUnit test - no {@code runClient}, no
 * GameTest harness, no game runtime.
 *
 * <p>Registered globally via {@code META-INF/services} so it runs before the first test
 * class in the worker JVM, not merely before one class. That ordering matters:
 * {@code BuiltInRegistries} caches its bootstrap state in a static field, so if some other
 * test class touches a registry before {@code Bootstrap.bootStrap()} has run, the registry
 * is permanently poisoned with {@code IllegalArgumentException: Not bootstrapped} and no
 * later bootstrap can repair it.
 *
 * <p>Both calls are idempotent - {@code Bootstrap} guards on a static boolean - so repeated
 * invocation is harmless.
 */
public final class VanillaBootstrapExtension implements BeforeAllCallback {

    private static volatile boolean bootstrapped;

    /**
     * Runs the vanilla bootstrap once per JVM. Failures are deliberately swallowed: if the
     * registries were already poisoned by an earlier test, vanilla itself reports that as
     * {@code IllegalArgumentException: Not bootstrapped}, and rethrowing here would only
     * turn every subsequent test class into an {@code initializationError} instead of
     * letting the unaffected tests run.
     */
    public static synchronized void ensureBootstrapped() {
        if (bootstrapped) {
            return;
        }
        bootstrapped = true;
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
        } catch (Throwable ignored) {
            // Registries were already initialised (or already broken) elsewhere; tests that
            // genuinely need them will report their own precise failure.
        }
    }

    @Override
    public void beforeAll(ExtensionContext context) {
        ensureBootstrapped();
        TestRuntimeRegistrationContext.ensureInitializedFor(context.getRequiredTestClass());
    }
}
