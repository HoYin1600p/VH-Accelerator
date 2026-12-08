package dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen;

import java.lang.reflect.Field;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Fail-safe, zero-overhead bridge for optional fields introduced by custom Vault Hunters
 * {@code StructureTemplate} builds (such as Paradise 3.21.77's {@code initializationLock} and
 * {@code jigsawTask} / {@code JigsawMetadata.source} buffer).
 *
 * <p>On stock Vault Hunters builds where neither field exists, every call reduces to a single
 * boolean check and the standard lock-free CAS path. If a build declares
 * {@code initializationLock} but reflective access fails at runtime, claim/consume paths fail
 * closed rather than racing lock-free against lock-based initialization.</p>
 */
public final class StructureTemplateOptionalBridge {
    private static final String STRUCTURE_TEMPLATE_CLASS =
            "iskallia.vault.core.world.template.StructureTemplate";
    private static final String JIGSAW_METADATA_CLASS =
            "iskallia.vault.core.world.template.StructureTemplate$JigsawMetadata";

    private static final StructureTemplateOptionalBridge DEFAULT = probeDefault();

    private final Field initLockField;
    private final Field jigsawTaskField;
    private final Field metadataSourceField;
    private final boolean lockDeclared;
    private final boolean lockAvailable;
    private final boolean jigsawAvailable;

    private StructureTemplateOptionalBridge(
            boolean lockDeclared,
            Field initLockField,
            Field jigsawTaskField,
            Field metadataSourceField) {
        Field validLock = isValidLockField(initLockField) ? initLockField : null;
        boolean validJigsaw = isValidJigsawTaskField(jigsawTaskField)
                && isValidMetadataSourceField(metadataSourceField);
        this.lockDeclared = lockDeclared;
        this.initLockField = validLock;
        this.jigsawTaskField = validJigsaw ? jigsawTaskField : null;
        this.metadataSourceField = validJigsaw ? metadataSourceField : null;
        this.lockAvailable = this.initLockField != null;
        this.jigsawAvailable = validJigsaw;
    }

    /** Package-private factory for unit tests with synthetic holder classes. */
    static StructureTemplateOptionalBridge forFields(
            Field initLockField,
            Field jigsawTaskField,
            Field metadataSourceField) {
        return forFields(initLockField != null, initLockField, jigsawTaskField, metadataSourceField);
    }

    /** Package-private factory allowing tests to simulate a declared-but-inaccessible lock field. */
    static StructureTemplateOptionalBridge forFields(
            boolean lockDeclared,
            Field initLockField,
            Field jigsawTaskField,
            Field metadataSourceField) {
        if (initLockField != null) {
            try {
                initLockField.setAccessible(true);
            } catch (RuntimeException ignored) {
                initLockField = null;
            }
        }
        if (jigsawTaskField != null) {
            try {
                jigsawTaskField.setAccessible(true);
            } catch (RuntimeException ignored) {
                jigsawTaskField = null;
            }
        }
        if (metadataSourceField != null) {
            try {
                metadataSourceField.setAccessible(true);
            } catch (RuntimeException ignored) {
                metadataSourceField = null;
            }
        }
        return new StructureTemplateOptionalBridge(lockDeclared, initLockField, jigsawTaskField, metadataSourceField);
    }

    private static StructureTemplateOptionalBridge probeDefault() {
        boolean lockDeclared = false;
        Field lockField = null;
        Field taskField = null;
        Field sourceField = null;
        try {
            ClassLoader loader = StructureTemplateOptionalBridge.class.getClassLoader();
            Class<?> templateClass = Class.forName(STRUCTURE_TEMPLATE_CLASS, false, loader);
            try {
                Field candidateLock = templateClass.getDeclaredField("initializationLock");
                lockDeclared = true;
                if (isValidLockField(candidateLock)) {
                    candidateLock.setAccessible(true);
                    lockField = candidateLock;
                }
            } catch (NoSuchFieldException ignored) {
                lockDeclared = false;
                lockField = null;
            } catch (RuntimeException | LinkageError ignored) {
                lockField = null;
            }
            try {
                Field candidateTask = templateClass.getDeclaredField("jigsawTask");
                Class<?> metadataClass = Class.forName(JIGSAW_METADATA_CLASS, false, loader);
                Field candidateSource = metadataClass.getDeclaredField("source");
                if (isValidJigsawTaskField(candidateTask) && isValidMetadataSourceField(candidateSource)) {
                    candidateTask.setAccessible(true);
                    candidateSource.setAccessible(true);
                    taskField = candidateTask;
                    sourceField = candidateSource;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                taskField = null;
                sourceField = null;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            lockDeclared = false;
            lockField = null;
            taskField = null;
            sourceField = null;
        }
        return new StructureTemplateOptionalBridge(lockDeclared, lockField, taskField, sourceField);
    }

    private static boolean isValidLockField(Field field) {
        return field != null && !field.getType().isPrimitive();
    }

    private static boolean isValidJigsawTaskField(Field field) {
        return field != null && field.getType() == CompletableFuture.class;
    }

    private static boolean isValidMetadataSourceField(Field field) {
        return field != null && field.getType() == byte[].class;
    }

    public static boolean isLockAvailable() {
        return DEFAULT.lockAvailable;
    }

    public static boolean isJigsawAvailable() {
        return DEFAULT.jigsawAvailable;
    }

    /**
     * Whether async prefetch can safely claim {@code initializationTask}. Always {@code true} on
     * stock builds (no {@code initializationLock}) and on custom builds whose lock is accessible;
     * {@code false} (fail-closed) only if {@code initializationLock} was declared but inaccessible.
     */
    public static boolean canSafelyPrefetch() {
        return DEFAULT.canClaimWithLockSafety();
    }

    boolean hasLockSupport() {
        return this.lockAvailable;
    }

    boolean hasJigsawSupport() {
        return this.jigsawAvailable;
    }

    boolean canClaimWithLockSafety() {
        return !this.lockDeclared || this.lockAvailable;
    }

    /**
     * Atomically claims {@code taskRef} for {@code fresh}. Uses the template's optional
     * {@code initializationLock} when present so lock-based custom builds cannot race with VHA's
     * prefetch or streaming loaders; fails closed if a declared lock is inaccessible; uses direct
     * CAS on stock builds.
     */
    public static boolean tryClaimInitializationTask(
            Object template,
            AtomicReference<CompletableFuture<Void>> taskRef,
            CompletableFuture<Void> fresh) {
        return DEFAULT.claimInitializationTask(template, taskRef, fresh);
    }

    boolean claimInitializationTask(
            Object template,
            AtomicReference<CompletableFuture<Void>> taskRef,
            CompletableFuture<Void> fresh) {
        if (!this.lockDeclared) {
            return taskRef.compareAndSet(null, fresh);
        }
        if (!this.lockAvailable || template == null) {
            return false;
        }
        Object lock = readLockSafely(template);
        if (lock == null) {
            return false;
        }
        synchronized (lock) {
            if (taskRef.get() != null) {
                return false;
            }
            return taskRef.compareAndSet(null, fresh);
        }
    }

    /**
     * Consumes and releases any pre-read compressed {@code .nbt} bytes held in a custom
     * {@code StructureTemplate.jigsawTask}, returning {@code null} on stock builds, when a
     * declared lock is inaccessible, or on any reflective/task failure so the caller falls back
     * cleanly to disk.
     */
    public static byte[] consumeJigsawSource(Object template) {
        return DEFAULT.consumeSource(template);
    }

    byte[] consumeSource(Object template) {
        if (!this.jigsawAvailable || template == null) {
            return null;
        }
        if (this.lockDeclared && !this.lockAvailable) {
            return null;
        }
        try {
            Object rawTask;
            if (this.lockDeclared) {
                Object lock = readLockSafely(template);
                if (lock == null) {
                    return null;
                }
                synchronized (lock) {
                    rawTask = this.jigsawTaskField.get(template);
                    this.jigsawTaskField.set(template, null);
                }
            } else {
                rawTask = this.jigsawTaskField.get(template);
                this.jigsawTaskField.set(template, null);
            }
            if (!(rawTask instanceof CompletableFuture<?> task)) {
                return null;
            }
            Object metadata = task.get();
            if (metadata == null) {
                return null;
            }
            Object rawSource = this.metadataSourceField.get(metadata);
            this.metadataSourceField.set(metadata, null);
            if (rawSource instanceof byte[] bytes && bytes.length > 0) {
                return bytes;
            }
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException | ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private Object readLockSafely(Object template) {
        if (this.initLockField == null) {
            return null;
        }
        try {
            return this.initLockField.get(template);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }
}
