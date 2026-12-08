package dev.hoyin1600p.vhaccelerator.bugfix;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.util.thread.BlockableEventLoop;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class OffThreadDisconnectSupportTest {
    private static final class RecordingEventLoop extends BlockableEventLoop<Runnable> {
        private final Thread ownerThread;
        final AtomicInteger executeBlockingCalls = new AtomicInteger();
        final AtomicInteger executeCalls = new AtomicInteger();

        RecordingEventLoop(Thread ownerThread) {
            super("test-server-loop");
            this.ownerThread = ownerThread;
        }

        @Override
        protected Runnable wrapRunnable(Runnable runnable) {
            return runnable;
        }

        @Override
        protected boolean shouldRun(Runnable runnable) {
            return true;
        }

        @Override
        protected Thread getRunningThread() {
            return ownerThread;
        }

        @Override
        public void executeBlocking(Runnable task) {
            executeBlockingCalls.incrementAndGet();
            super.executeBlocking(task);
        }

        @Override
        public void execute(Runnable task) {
            executeCalls.incrementAndGet();
            super.execute(task);
        }

        void drainAll() {
            runAllTasks();
        }
    }

    @BeforeEach
    void reset() {
        OffThreadDisconnectSupport.resetForTest();
    }

    @Test
    void onThreadDisconnectPreservesVanillaExecuteBlockingBehavior() {
        RecordingEventLoop loop = new RecordingEventLoop(Thread.currentThread());
        AtomicBoolean ran = new AtomicBoolean();

        OffThreadDisconnectSupport.scheduleDisconnection(loop, () -> ran.set(true), "Steve");

        assertTrue(ran.get(), "on-thread disconnect must execute synchronously");
        assertEquals(1, loop.executeBlockingCalls.get());
        assertEquals(0, loop.executeCalls.get());
        assertEquals(0L, OffThreadDisconnectSupport.deferredDisconnects());
    }

    @Test
    void offThreadDisconnectQueuesAsynchronouslyWithoutDeadlockingBlockedServerThread() throws Exception {
        Thread serverThread = Thread.currentThread();
        RecordingEventLoop loop = new RecordingEventLoop(serverThread);
        AtomicBoolean disconnectRan = new AtomicBoolean();
        AtomicReference<Thread> executionThread = new AtomicReference<>();
        CountDownLatch workerDone = new CountDownLatch(1);
        AtomicReference<Throwable> workerError = new AtomicReference<>();

        Thread worker = new Thread(() -> {
            try {
                OffThreadDisconnectSupport.scheduleDisconnection(loop, () -> {
                    executionThread.set(Thread.currentThread());
                    disconnectRan.set(true);
                }, "VaultRunner");
            } catch (Throwable failure) {
                workerError.set(failure);
            } finally {
                workerDone.countDown();
            }
        }, "vault-worker-test");
        worker.start();

        // Simulate the server thread blocked waiting on the Vault worker thread.
        assertTrue(workerDone.await(5, TimeUnit.SECONDS),
                "off-thread disconnect must not block waiting for the server thread");
        worker.join(5_000L);
        assertEquals(null, workerError.get());

        assertFalse(disconnectRan.get(), "deferred disconnect must wait until server thread drains tasks");
        assertEquals(0, loop.executeBlockingCalls.get());
        assertEquals(1, loop.executeCalls.get());
        assertEquals(1L, OffThreadDisconnectSupport.deferredDisconnects());

        // Once the server thread resumes and drains its queue, the disconnect runs on the server thread.
        loop.drainAll();
        assertTrue(disconnectRan.get());
        assertSame(serverThread, executionThread.get());
    }

    @Test
    void handlesNullInputsAndNullPlayerNameGracefully() throws Exception {
        RecordingEventLoop loop = new RecordingEventLoop(Thread.currentThread());
        OffThreadDisconnectSupport.scheduleDisconnection((BlockableEventLoop<?>) null, () -> {}, "Steve");
        OffThreadDisconnectSupport.scheduleDisconnection(loop, null, "Steve");
        assertEquals(0, loop.executeBlockingCalls.get());
        assertEquals(0, loop.executeCalls.get());
        assertEquals(0L, OffThreadDisconnectSupport.deferredDisconnects());
        assertEquals("<unknown>", OffThreadDisconnectSupport.resolvePlayerName(null));

        CountDownLatch done = new CountDownLatch(1);
        Thread worker = new Thread(() -> {
            OffThreadDisconnectSupport.scheduleDisconnection(loop, () -> {}, null);
            done.countDown();
        }, "vault-worker-null-name");
        worker.start();
        assertTrue(done.await(5, TimeUnit.SECONDS));
        worker.join(5_000L);

        assertEquals(1, loop.executeCalls.get());
        assertEquals(1L, OffThreadDisconnectSupport.deferredDisconnects());
    }
}
