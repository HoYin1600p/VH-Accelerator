/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * Adapted for VH Accelerator from ModernFix.
 * Upstream repository: https://github.com/embeddedt/ModernFix
 * Upstream source: common/src/main/java/org/embeddedt/modernfix/common/mixin/core/WorldLoaderMixin.java
 * Upstream commit: 5048e74c79724029a8ba2e3d7cdd37c83320ad4e
 * Original copyright: Copyright (c) 2025 embeddedt and ModernFix contributors
 * VH Accelerator modifications: Copyright (C) 2026 HoYin1600p
 * Modified: 2026-08-30; retargeted the reload guard to Minecraft 1.18.2's
 * ReloadableServerResources lifecycle and made nested reload tracking atomic.
 * Modified: 2026-12-22; drops stale reload counts when a server starts or stops.
 */
package dev.hoyin1600p.vhaccelerator.backport.modernfix.recipe;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;

public final class IngredientReloadTracker {
    private static final AtomicInteger ACTIVE_RELOADS = new AtomicInteger();
    private static final AtomicBoolean SERVER_LISTENERS_REGISTERED = new AtomicBoolean();

    private IngredientReloadTracker() {
    }

    public static void begin() {
        registerServerListeners();
        ACTIVE_RELOADS.incrementAndGet();
    }

    /** Drops any count left behind by a reload that never completed. */
    public static void reset() {
        ACTIVE_RELOADS.set(0);
    }

    private static void registerServerListeners() {
        if (!SERVER_LISTENERS_REGISTERED.compareAndSet(false, true)) {
            return;
        }
        try {
            MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false,
                    ServerStartingEvent.class, event -> reset());
            MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false,
                    ServerStoppedEvent.class, event -> reset());
        } catch (RuntimeException | LinkageError ignored) {
            // No Forge event bus in plain unit tests.
        }
    }

    public static void finish() {
        ACTIVE_RELOADS.updateAndGet(active -> Math.max(0, active - 1));
    }

    public static boolean active() {
        return ACTIVE_RELOADS.get() > 0;
    }

    static int activeCount() {
        return ACTIVE_RELOADS.get();
    }

    static void resetForTest() {
        reset();
    }
}
