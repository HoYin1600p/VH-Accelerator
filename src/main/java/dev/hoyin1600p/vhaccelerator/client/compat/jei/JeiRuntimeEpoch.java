package dev.hoyin1600p.vhaccelerator.client.compat.jei;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.client.ConnectionEpoch;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** A replaced/stopped JEI runtime may never receive an older worker's publication. */
public final class JeiRuntimeEpoch {
    private static final ConnectionEpoch EPOCH = new ConnectionEpoch();
    private static Object owner;
    private static volatile Runnable afterStart = () -> { };
    private static final Set<Runnable> DEFERRED = new LinkedHashSet<>();
    private static int starting;

    private JeiRuntimeEpoch() { }

    public static synchronized long current() { return EPOCH.current(); }
    public static synchronized boolean isCurrent(long generation) { return EPOCH.isCurrent(generation); }

    /** Runs after each JEI runtime start completes; never fails the start. */
    public static void setAfterStart(Runnable action) {
        afterStart = action;
    }

    public static synchronized void invalidate() {
        EPOCH.close(owner);
        owner = null;
    }

    /**
     * While a runtime is starting, queues {@code action} to run once when the
     * start ends. False means no start is running and the caller should act now.
     */
    static synchronized boolean deferUntilStarted(Runnable action) {
        if (starting == 0) { return false; }
        DEFERRED.add(action);
        return true;
    }

    public static Runnable wrapStart(Runnable action) {
        return () -> {
            Object started = new Object();
            synchronized (JeiRuntimeEpoch.class) {
                owner = started;
                EPOCH.observe(started);
                starting++;
            }
            try { action.run(); }
            catch (RuntimeException | Error failure) {
                synchronized (JeiRuntimeEpoch.class) { EPOCH.close(started); }
                throw failure;
            }
            finally { finishStart(); }
            try { afterStart.run(); }
            catch (RuntimeException failure) {
                VHAccelerator.LOGGER.warn("Post-start JEI cleanup failed", failure);
            }
        };
    }

    private static void finishStart() {
        List<Runnable> ready;
        synchronized (JeiRuntimeEpoch.class) {
            if (--starting > 0) { return; }
            ready = List.copyOf(DEFERRED);
            DEFERRED.clear();
        }
        for (Runnable action : ready) {
            try { action.run(); }
            catch (RuntimeException failure) {
                VHAccelerator.LOGGER.warn("Deferred JEI start work failed", failure);
            }
        }
    }

    public static Runnable wrapStop(Runnable action) {
        return () -> { invalidate(); action.run(); };
    }
}
