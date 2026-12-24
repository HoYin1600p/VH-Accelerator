package dev.hoyin1600p.vhaccelerator.client.compat.jei;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

final class SlicedJeiTooltipIndexerTest {
    private static final long BUDGET = SlicedJeiTooltipIndexer.FRAME_BUDGET_NANOS;

    private final List<Integer> names = new ArrayList<>();
    private final List<Integer> tooltips = new ArrayList<>();
    private final AtomicBoolean current = new AtomicBoolean(true);
    private final AtomicLong clock = new AtomicLong();
    private final AtomicInteger completed = new AtomicInteger();
    private final AtomicInteger cancelled = new AtomicInteger();

    /** Each tooltip takes a third of a frame budget on the fake clock. */
    private SlicedJeiTooltipIndexer.Stage<Integer> stage() {
        SlicedJeiTooltipIndexer.Stage<Integer> stage = new SlicedJeiTooltipIndexer.Stage<>(
                names::add,
                item -> {
                    clock.addAndGet(BUDGET / 3);
                    tooltips.add(item);
                },
                current::get,
                clock::get,
                0L
        );
        stage.whenDone(completed::incrementAndGet, cancelled::incrementAndGet);
        return stage;
    }

    private static void fill(SlicedJeiTooltipIndexer.Stage<Integer> stage, int count) {
        for (int item = 0; item < count; item++) {
            assertTrue(stage.add(item));
        }
    }

    @Test
    void otherPrefixesAreImmediateAndTooltipsAreSlicedToTheBudget() {
        var stage = stage();
        fill(stage, 10);
        assertEquals(10, names.size());
        assertTrue(tooltips.isEmpty());

        assertFalse(stage.runSlice(BUDGET));
        assertEquals(3, tooltips.size());
        assertEquals(0, completed.get());

        int slices = 1;
        while (!stage.runSlice(BUDGET)) {
            slices++;
        }
        assertEquals(3, slices);
        assertEquals(names, tooltips);
        assertEquals(1, completed.get());
        assertTrue(stage.runSlice(BUDGET));
        assertEquals(1, completed.get());
    }

    @Test
    void anExhaustedBudgetStillMakesProgress() {
        var stage = stage();
        fill(stage, 2);
        assertFalse(stage.runSlice(0));
        assertEquals(1, tooltips.size());
    }

    @Test
    void anUnboundedBudgetFlushesEverything() {
        var stage = stage();
        fill(stage, 50);
        assertTrue(stage.runSlice(Long.MAX_VALUE));
        assertEquals(50, tooltips.size());
        assertEquals(1, completed.get());
    }

    @Test
    void aStaleEpochCancelsWithoutPublishing() {
        var stage = stage();
        fill(stage, 10);
        stage.runSlice(BUDGET);
        current.set(false);
        assertTrue(stage.runSlice(BUDGET));
        assertEquals(3, tooltips.size());
        assertEquals(0, stage.pendingCount());
        assertEquals(1, cancelled.get());
        assertEquals(0, completed.get());
        assertFalse(stage.add(11));
    }

    @Test
    void oneFailingTooltipDoesNotLoseTheOthers() {
        var stage = new SlicedJeiTooltipIndexer.Stage<Integer>(
                names::add,
                item -> {
                    if (item == 1) {
                        throw new IllegalStateException("tooltip");
                    }
                    tooltips.add(item);
                },
                current::get,
                clock::get,
                0L
        );
        fill(stage, 3);
        assertTrue(stage.runSlice(Long.MAX_VALUE));
        assertEquals(List.of(0, 2), tooltips);
    }

    @Test
    void anImmediateFailureHandsItemsBackButKeepsQueuedOnes() {
        var stage = new SlicedJeiTooltipIndexer.Stage<Integer>(
                item -> {
                    if (item == 1) {
                        throw new IllegalStateException("layout");
                    }
                },
                tooltips::add,
                current::get,
                clock::get,
                0L
        );
        assertTrue(stage.add(0));
        assertFalse(stage.add(1));
        assertFalse(stage.add(2));
        assertTrue(stage.runSlice(Long.MAX_VALUE));
        assertEquals(List.of(0), tooltips);
    }
}
