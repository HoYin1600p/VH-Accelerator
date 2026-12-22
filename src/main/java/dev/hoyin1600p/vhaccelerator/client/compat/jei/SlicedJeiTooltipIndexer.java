package dev.hoyin1600p.vhaccelerator.client.compat.jei;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.client.ClientWorkSession;
import dev.hoyin1600p.vhaccelerator.client.profiling.PostLoginWorkTimer;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import mezz.jei.core.search.ISearchStorage;
import mezz.jei.core.search.PrefixedSearchable;
import mezz.jei.core.search.SearchMode;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

/**
 * Spreads JEI's tooltip search prefix over render frames while every other
 * prefix is built immediately. Vault Hunters tooltips may only be evaluated on
 * the render thread, so every method here must be called from it and nothing
 * is handed to a worker.
 */
public final class SlicedJeiTooltipIndexer {
    static final long FRAME_BUDGET_NANOS = 6_000_000L;
    private static final char TOOLTIP_PREFIX = '#';

    private static Stage<?> active;
    private static boolean listening;
    private static boolean unsupportedLogged;

    private SlicedJeiTooltipIndexer() {
    }

    /**
     * A stage for a live JEI {@code ElementSearch}, or null when the caller
     * must add ingredients to it as usual.
     */
    @SuppressWarnings("unchecked")
    public static <T> Stage<T> stage(Object search) {
        long session = ClientWorkSession.current();
        long runtime = JeiRuntimeEpoch.current();
        // Without an owning session and runtime the queue could never drain.
        if (session < 0 || runtime < 0) {
            return null;
        }
        try {
            Field field = search.getClass().getDeclaredField("prefixedSearchables");
            field.setAccessible(true);
            PrefixedSearchable<T> tooltip = null;
            List<PrefixedSearchable<T>> others = new ArrayList<>();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) field.get(search)).entrySet()) {
                PrefixedSearchable<T> searchable = (PrefixedSearchable<T>) entry.getValue();
                Method prefix = entry.getKey().getClass().getMethod("getPrefix");
                prefix.setAccessible(true);
                if (Character.valueOf(TOOLTIP_PREFIX).equals(prefix.invoke(entry.getKey()))) {
                    tooltip = searchable;
                } else {
                    others.add(searchable);
                }
            }
            if (tooltip == null) {
                reportUnsupported(null);
                return null;
            }
            if (tooltip.getMode() == SearchMode.DISABLED) {
                return null;
            }
            PrefixedSearchable<T> deferred = tooltip;
            return new Stage<>(
                    item -> others.forEach(searchable -> put(searchable, item)),
                    item -> put(deferred, item),
                    () -> ClientWorkSession.isCurrent(session)
                            && JeiRuntimeEpoch.isCurrent(runtime),
                    System::nanoTime,
                    session
            );
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            reportUnsupported(failure);
            return null;
        }
    }

    /** Begins draining a filled stage; {@code publish} runs once it is complete. */
    public static void start(Stage<?> stage, String label, Runnable publish) {
        if (stage.pending.isEmpty()) {
            return;
        }
        if (active != null) {
            active.cancel();
        }
        int queued = stage.pending.size();
        long started = System.nanoTime();
        long token = PostLoginWorkTimer.markWorkStarted(stage.session, label);
        stage.whenDone(
                () -> {
                    try {
                        publish.run();
                        VHAccelerator.LOGGER.info(
                                "Finished the {} for {} ingredients in {} ms of "
                                        + "frame slices ({} failed)",
                                label,
                                queued,
                                (System.nanoTime() - started) / 1_000_000L,
                                stage.failures
                        );
                    } catch (RuntimeException failure) {
                        VHAccelerator.LOGGER.warn("Could not publish the {}", label, failure);
                    }
                    PostLoginWorkTimer.markWorkCompleted(token);
                },
                () -> PostLoginWorkTimer.cancel(token)
        );
        if (!listening) {
            MinecraftForge.EVENT_BUS.addListener(SlicedJeiTooltipIndexer::onRenderTick);
            listening = true;
        }
        active = stage;
        VHAccelerator.LOGGER.info("Queued the {} for {} ingredients", label, queued);
    }

    /** Completes any queued tooltips now, for callers that need the full index. */
    public static void flushPending() {
        drain(Long.MAX_VALUE);
    }

    private static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            drain(FRAME_BUDGET_NANOS);
        }
    }

    private static void drain(long budgetNanos) {
        Stage<?> stage = active;
        if (stage != null && stage.runSlice(budgetNanos) && active == stage) {
            active = null;
        }
    }

    private static <T> void put(PrefixedSearchable<T> searchable, T item) {
        if (searchable.getMode() == SearchMode.DISABLED) {
            return;
        }
        ISearchStorage<T> storage = searchable.getSearchStorage();
        for (String string : searchable.getStrings(item)) {
            storage.put(string, item);
        }
    }

    private static void reportUnsupported(Throwable failure) {
        if (!unsupportedLogged) {
            unsupportedLogged = true;
            VHAccelerator.LOGGER.warn(
                    "JEI's search prefix layout is unsupported; indexing tooltips during join",
                    failure
            );
        }
    }

    public static final class Stage<T> {
        private final ArrayDeque<T> pending = new ArrayDeque<>();
        private final Consumer<T> immediate;
        private final Consumer<T> deferred;
        private final BooleanSupplier current;
        private final LongSupplier clock;
        private final long session;
        private Runnable completed = () -> { };
        private Runnable cancelled = () -> { };
        private boolean broken;
        private boolean draining;
        private boolean finished;
        private int failures;

        Stage(
                Consumer<T> immediate,
                Consumer<T> deferred,
                BooleanSupplier current,
                LongSupplier clock,
                long session
        ) {
            this.immediate = immediate;
            this.deferred = deferred;
            this.current = current;
            this.clock = clock;
            this.session = session;
        }

        /**
         * Indexes everything but the tooltip and queues that. False means the
         * caller still has to add the item itself.
         */
        public boolean add(T item) {
            if (broken || finished) {
                return false;
            }
            try {
                immediate.accept(item);
            } catch (RuntimeException | LinkageError failure) {
                broken = true;
                VHAccelerator.LOGGER.warn(
                        "Could not slice JEI search indexing; adding the rest normally",
                        failure
                );
                return false;
            }
            pending.add(item);
            return true;
        }

        void whenDone(Runnable completed, Runnable cancelled) {
            this.completed = completed;
            this.cancelled = cancelled;
        }

        int pendingCount() {
            return pending.size();
        }

        /** Indexes at least one tooltip; true once nothing is left to do. */
        boolean runSlice(long budgetNanos) {
            if (finished) {
                return true;
            }
            if (draining) {
                return false;
            }
            if (!current.getAsBoolean()) {
                cancel();
                return true;
            }
            draining = true;
            try {
                long started = clock.getAsLong();
                T item;
                while ((item = pending.poll()) != null) {
                    try {
                        deferred.accept(item);
                    } catch (RuntimeException | LinkageError failure) {
                        if (failures++ == 0) {
                            VHAccelerator.LOGGER.warn(
                                    "Could not index a JEI ingredient tooltip",
                                    failure
                            );
                        }
                    }
                    if (clock.getAsLong() - started >= budgetNanos) {
                        break;
                    }
                }
            } finally {
                draining = false;
            }
            if (!pending.isEmpty()) {
                return false;
            }
            finished = true;
            completed.run();
            return true;
        }

        private void cancel() {
            if (!finished) {
                finished = true;
                pending.clear();
                cancelled.run();
            }
        }
    }
}
