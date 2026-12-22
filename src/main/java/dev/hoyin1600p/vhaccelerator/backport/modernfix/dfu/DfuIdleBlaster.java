/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * Adapted for VH Accelerator from ModernFix.
 * Upstream repository: https://github.com/embeddedt/ModernFix
 * Upstream source: common/src/main/java/org/embeddedt/modernfix/dfu/DFUBlaster.java
 * Upstream commit: 7688fc2b16504c35928cf5758421325bcbd21f88
 * Original copyright: Copyright (c) 2025; embeddedt and ModernFix contributors
 * VH Accelerator modifications: Copyright (C) 2026 HoYin1600p
 * Modified: 2026-12-22; Java 17 idle-clearing variant without Unsafe, opt-in, fail-closed reflection.
 */
package dev.hoyin1600p.vhaccelerator.backport.modernfix.dfu;

import com.mojang.datafixers.DataFixerUpper;
import com.mojang.datafixers.types.Type;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Clears DataFixerUpper's cached rewrite rules after a period without DFU use;
 * they are rebuilt on the next use. Off unless
 * {@code -Dvhaccelerator.dynamicDfuBlast=true}, in which case the caller of
 * DFU must report each use through {@link #markUse}.
 */
public final class DfuIdleBlaster {
    static final String PROPERTY = "vhaccelerator.dynamicDfuBlast";
    static final long IDLE_TIMEOUT_NANOS = TimeUnit.MINUTES.toNanos(5);

    private static final boolean ENABLED = Boolean.getBoolean(PROPERTY);

    private final long timeoutNanos;
    private final LongSupplier nanoTime;
    private final Runnable clearer;
    private long lastUse;
    private boolean usedSinceClear;

    DfuIdleBlaster(long timeoutNanos, LongSupplier nanoTime, Runnable clearer) {
        this.timeoutNanos = timeoutNanos;
        this.nanoTime = nanoTime;
        this.clearer = clearer;
    }

    public static boolean enabled() {
        return ENABLED;
    }

    /** Records a use of {@code dataFixer}; cheap, and a no-op while disabled. */
    public static void markUse(Object dataFixer) {
        if (ENABLED) {
            Shared.fixer = dataFixer;
            Shared.BLASTER.touch();
        }
    }

    synchronized void touch() {
        lastUse = nanoTime.getAsLong();
        usedSinceClear = true;
    }

    /** Clears once per idle period. Returns whether it cleared. */
    synchronized boolean clearIfIdle() {
        if (!usedSinceClear || nanoTime.getAsLong() - lastUse < timeoutNanos) {
            return false;
        }
        usedSinceClear = false;
        clearer.run();
        return true;
    }

    /**
     * The map in {@code owner}'s field, or null unless it can be reached and is
     * safe to clear while another thread uses it.
     */
    static Map<?, ?> threadSafeMap(Class<?> owner, String name, Object instance) {
        try {
            Field field = owner.getDeclaredField(name);
            if (!field.trySetAccessible()) {
                return null;
            }
            Object value = field.get(instance);
            if (value instanceof Map<?, ?> map
                    && (map instanceof ConcurrentMap<?, ?>
                            || map.getClass().getSimpleName().startsWith("Synchronized"))) {
                return map;
            }
            return null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            return null;
        }
    }

    /** Created on the first reported use, so a disabled game starts no thread. */
    private static final class Shared {
        private static final Logger LOGGER = LoggerFactory.getLogger(DfuIdleBlaster.class);
        private static final DfuIdleBlaster BLASTER = new DfuIdleBlaster(
                IDLE_TIMEOUT_NANOS, System::nanoTime, Shared::clearCaches);
        private static volatile Object fixer;
        private static boolean reported;

        static {
            ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task, "VHA DFU idle cleanup");
                thread.setDaemon(true);
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            });
            long period = IDLE_TIMEOUT_NANOS / 5;
            timer.scheduleWithFixedDelay(BLASTER::clearIfIdle, period, period, TimeUnit.NANOSECONDS);
        }

        private static void clearCaches() {
            try {
                Object current = fixer;
                Map<?, ?> rules = current instanceof DataFixerUpper
                        ? threadSafeMap(DataFixerUpper.class, "rules", current)
                        : null;
                Map<?, ?> rewrites = threadSafeMap(Type.class, "REWRITE_CACHE", null);
                int cleared = clear(rules) + clear(rewrites);
                if (!reported) {
                    reported = true;
                    LOGGER.info(
                            "Cleared {} idle DataFixerUpper cache entries (rules {}, rewrites {})",
                            cleared,
                            rules == null ? "unavailable" : "available",
                            rewrites == null ? "unavailable" : "available");
                }
            } catch (RuntimeException | LinkageError failure) {
                // An exception would cancel the timer; leave the caches alone instead.
                LOGGER.warn("Could not clear idle DataFixerUpper caches", failure);
            }
        }

        private static int clear(Map<?, ?> map) {
            if (map == null) {
                return 0;
            }
            int size = map.size();
            map.clear();
            return size;
        }
    }
}
