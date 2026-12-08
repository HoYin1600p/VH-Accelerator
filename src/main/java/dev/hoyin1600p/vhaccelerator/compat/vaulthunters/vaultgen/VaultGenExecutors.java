package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import iskallia.vault.VaultMod;
import iskallia.vault.core.data.key.TemplateKey;
import iskallia.vault.core.vault.VaultRegistry;
import iskallia.vault.core.world.template.StructureTemplate;
import iskallia.vault.core.world.template.Template;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.resources.ResourceLocation;

/**
 * Conservatively bounded executor factory and parallel pre-loading helpers for
 * Vault Hunters structure template loading.
 */
public final class VaultGenExecutors {
    private static final long LAZY_POOL_KEEP_ALIVE_SECONDS = 60L;
    private static final int MAX_LAZY_LOADING_THREADS = 4;
    static final int WORKER_THREAD_PRIORITY = Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1);

    private VaultGenExecutors() {
    }

    /**
     * Replaces StructureTemplate's single-threaded LAZY_LOADING_EXECUTOR with a
     * conservatively bounded pool of lower-priority daemon threads so structure
     * NBT decoding can run concurrently without saturating dedicated servers.
     */
    public static ExecutorService createLazyLoadingPool(ThreadFactory factory) {
        int threads = lazyLoadingThreadCount();
        AtomicInteger sequence = new AtomicInteger(0);
        ThreadFactory numberedFactory = runnable -> {
            Thread thread = factory != null ? factory.newThread(runnable) : null;
            if (thread == null) {
                thread = new Thread(runnable);
            }
            String baseName = thread.getName();
            if (baseName == null || baseName.isEmpty() || baseName.startsWith("Thread-")) {
                baseName = "Vault-LazyLoading";
            }
            thread.setName(baseName + "-" + sequence.incrementAndGet());
            if (!thread.isDaemon()) {
                thread.setDaemon(true);
            }
            thread.setPriority(WORKER_THREAD_PRIORITY);
            return thread;
        };
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                threads,
                threads,
                LAZY_POOL_KEEP_ALIVE_SECONDS,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(),
                numberedFactory
        );
        executor.allowCoreThreadTimeOut(true);
        VaultGenDiagnostics.recordLazyPoolCreated(threads);
        return executor;
    }

    /**
     * Scales Vault Hunters' {@code Vault-Gen} {@link ThreadPoolExecutor} core pool size up from 1
     * to VHA's conservative worker cap (bounded by the pool's existing maximum size) and enables
     * core thread timeout so idle threads still shrink back to 0 between vaults.
     */
    public static void configureGeneratorPool(ExecutorService executor) {
        if (!(executor instanceof ThreadPoolExecutor pool)) {
            return;
        }
        configureGeneratorPool(pool, lazyLoadingThreadCount());
    }

    static void configureGeneratorPool(ThreadPoolExecutor pool, int targetCoreThreads) {
        int maxPool = Math.max(1, pool.getMaximumPoolSize());
        int desiredCore = Math.max(1, Math.min(targetCoreThreads, maxPool));
        if (desiredCore > pool.getCorePoolSize()) {
            pool.setCorePoolSize(desiredCore);
        }
        if (pool.getKeepAliveTime(TimeUnit.NANOSECONDS) > 0L) {
            pool.allowCoreThreadTimeOut(true);
        }
        VaultGenDiagnostics.recordGeneratorPoolConfigured(pool.getCorePoolSize(), maxPool);
    }

    /**
     * Parallel replacement for {@code ModConfigs.cacheTemplates()}.
     * Dispatches {@link StructureTemplate#initializeIfNot()} from a conservatively
     * bounded worker pool so {@code LAZY_LOADING_EXECUTOR} can decode and index
     * multiple structure templates concurrently instead of waiting one-by-one.
     */
    public static void cacheTemplatesParallel() {
        VaultMod.LOGGER.info("Caching Structure Templates");
        long startTime = System.currentTimeMillis();
        long startNanos = VaultGenDiagnostics.isEnabled() ? System.nanoTime() : 0L;

        List<TemplateLoadEntry> entries = collectStructureTemplates();
        AtomicInteger templateCount = new AtomicInteger(0);

        if (!entries.isEmpty()) {
            int workers = Math.min(entries.size(), lazyLoadingThreadCount());
            AtomicInteger workerSeq = new AtomicInteger(0);
            ExecutorService preloadExecutor = Executors.newFixedThreadPool(workers, runnable -> {
                Thread thread = new Thread(runnable, "Vault-TemplatePreload-" + workerSeq.incrementAndGet());
                thread.setDaemon(true);
                thread.setPriority(WORKER_THREAD_PRIORITY);
                return thread;
            });

            runPreloadTasks(preloadExecutor, entries, templateCount);
        }

        long duration = System.currentTimeMillis() - startTime;
        if (startNanos != 0L) {
            VaultGenDiagnostics.recordCacheTemplates(templateCount.get(), System.nanoTime() - startNanos);
        }
        VaultMod.LOGGER.info("Cached {} structure templates in {} ms", templateCount.get(), duration);
    }

    static void runPreloadTasks(
            ExecutorService preloadExecutor,
            List<TemplateLoadEntry> entries,
            AtomicInteger templateCount) {
        boolean completedNormally = false;
        boolean interrupted = false;
        try {
            List<Future<?>> futures = new ArrayList<>(entries.size());
            for (TemplateLoadEntry entry : entries) {
                futures.add(preloadExecutor.submit(() -> {
                    try {
                        entry.runnable().run();
                        templateCount.incrementAndGet();
                    } catch (Exception e) {
                        VaultMod.LOGGER.error("Failed to pre-load template {}: {}", entry.keyId(), e.getMessage());
                    }
                }));
            }

            for (Future<?> future : futures) {
                while (true) {
                    try {
                        future.get();
                        break;
                    } catch (InterruptedException e) {
                        interrupted = true;
                    } catch (ExecutionException e) {
                        Throwable cause = e.getCause();
                        if (cause instanceof Error err) {
                            throw err;
                        }
                        VaultMod.LOGGER.error("Unexpected failure pre-loading structure template", cause);
                        break;
                    }
                }
            }
            completedNormally = true;
        } finally {
            if (completedNormally) {
                preloadExecutor.shutdown();
            } else {
                preloadExecutor.shutdownNow();
            }
            try {
                if (!preloadExecutor.awaitTermination(5L, TimeUnit.SECONDS)) {
                    preloadExecutor.shutdownNow();
                }
            } catch (InterruptedException e) {
                preloadExecutor.shutdownNow();
                interrupted = true;
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    static int lazyLoadingThreadCount() {
        return lazyLoadingThreadCount(Runtime.getRuntime().availableProcessors());
    }

    /**
     * Uses at most half of available threads, capped conservatively at 4 (1 on 1-vCPU hosts,
     * 2 on 2-4 vCPUs, 3 on 6 vCPUs, 4 on 8+ vCPUs) so template loading speeds up cold starts
     * without saturating dedicated servers allocated 4-6 threads.
     */
    static int lazyLoadingThreadCount(int availableProcessors) {
        if (availableProcessors <= 1) {
            return 1;
        }
        return Math.max(2, Math.min(MAX_LAZY_LOADING_THREADS, availableProcessors / 2));
    }

    private static List<TemplateLoadEntry> collectStructureTemplates() {
        List<TemplateLoadEntry> entries = new ArrayList<>();
        if (VaultRegistry.TEMPLATE == null) {
            return entries;
        }
        for (TemplateKey key : VaultRegistry.TEMPLATE.getKeys()) {
            if (key == null || key.getMap() == null) {
                continue;
            }
            ResourceLocation keyId = key.getId();
            for (Template template : key.getMap().values()) {
                if (template instanceof StructureTemplate structTemplate) {
                    entries.add(new TemplateLoadEntry(keyId, structTemplate::initializeIfNot));
                }
            }
        }
        return entries;
    }

    record TemplateLoadEntry(ResourceLocation keyId, Runnable runnable) {
    }
}
