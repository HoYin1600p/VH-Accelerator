package dev.hoyin1600p.vhaccelerator.client.compat.patchouli;

import dev.hoyin1600p.vhaccelerator.client.ClientWorkSession;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Spreads pending book reloads over client ticks, scoped strictly to the active
 * {@link ClientWorkSession}. Client thread only.
 */
public final class PatchouliReloadSlicer {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    private static final ArrayDeque<Runnable> PENDING = new ArrayDeque<>();
    private static final List<Runnable> WHEN_DRAINED = new ArrayList<>();
    private static long ownerSession = -1L;
    private static boolean ticking;

    private PatchouliReloadSlicer() {
    }

    /** Clears any stale or duplicate work before queueing a new reload pass. */
    public static void beginReload(long session) {
        PENDING.clear();
        WHEN_DRAINED.clear();
        ownerSession = session;
    }

    public static void enqueue(Runnable bookReload) {
        if (!ticking) {
            ticking = true;
            MinecraftForge.EVENT_BUS.addListener(PatchouliReloadSlicer::onClientTick);
        }
        if (ownerSession < 0) {
            ownerSession = ClientWorkSession.current();
        }
        PENDING.add(bookReload);
    }

    /** Finishes every pending reload now, before a book is shown. */
    public static void flushAll() {
        if (dropIfSessionChanged()) {
            return;
        }
        while (!PENDING.isEmpty()) {
            run(PENDING.poll());
        }
        drained();
    }

    /** Runs {@code action} once no reload is pending; immediately if none is. */
    public static void afterPending(Runnable action) {
        if (dropIfSessionChanged()) {
            return;
        }
        WHEN_DRAINED.add(action);
        if (PENDING.isEmpty()) {
            drained();
        }
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) {
            return;
        }
        if (dropIfSessionChanged()) {
            return;
        }
        run(PENDING.poll());
        if (PENDING.isEmpty()) {
            drained();
        }
    }

    private static boolean dropIfSessionChanged() {
        if (ownerSession >= 0 && !ClientWorkSession.isCurrent(ownerSession)) {
            PENDING.clear();
            WHEN_DRAINED.clear();
            ownerSession = -1L;
            return true;
        }
        return false;
    }

    private static void drained() {
        List<Runnable> actions = new ArrayList<>(WHEN_DRAINED);
        WHEN_DRAINED.clear();
        actions.forEach(PatchouliReloadSlicer::run);
    }

    private static void run(Runnable task) {
        try {
            task.run();
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.warn("A deferred Patchouli task failed", failure);
        }
    }
}
