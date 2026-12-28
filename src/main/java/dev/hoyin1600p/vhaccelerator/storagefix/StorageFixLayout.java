package dev.hoyin1600p.vhaccelerator.storagefix;

import com.mojang.logging.LogUtils;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.slf4j.Logger;

/**
 * Verifies the untransformed Minecraft 1.18.2 / Forge 40.3.x storage class
 * shapes and pinned canonicalized SHA-256 method-structure fingerprints
 * required by the always-on {@code fix.storage.*} mixins (supporting both
 * official and SRG names).
 *
 * <p>Follows the same constant-pool-, frame-, and line-number-independent
 * method-fingerprinting approach as {@code ForgeIntrusiveHolderLayout},
 * canonicalizing only the reviewed official/SRG member names so any altered
 * instruction, branch, local slot, capture descriptor, invocation opcode,
 * exception range, or handler body is rejected.</p>
 */
public final class StorageFixLayout {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final String IO_WORKER = "net/minecraft/world/level/chunk/storage/IOWorker";
    public static final String IO_WORKER_PENDING_STORE =
            "net/minecraft/world/level/chunk/storage/IOWorker$PendingStore";
    public static final String PROCESSOR_MAILBOX = "net/minecraft/util/thread/ProcessorMailbox";
    public static final String REGION_FILE_STORAGE = "net/minecraft/world/level/chunk/storage/RegionFileStorage";
    public static final String REGION_FILE = "net/minecraft/world/level/chunk/storage/RegionFile";
    public static final String REGION_FILE_CHUNK_BUFFER =
            "net/minecraft/world/level/chunk/storage/RegionFile$ChunkBuffer";
    public static final String REGION_FILE_VERSION = "net/minecraft/world/level/chunk/storage/RegionFileVersion";
    public static final String NBT_IO = "net/minecraft/nbt/NbtIo";

    private static final String LOAD_ASYNC_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;)Ljava/util/concurrent/CompletableFuture;";
    private static final String SUBMIT_TASK_DESC =
            "(Ljava/util/function/Supplier;)Ljava/util/concurrent/CompletableFuture;";
    private static final String SCAN_CHUNK_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/StreamTagVisitor;)Ljava/util/concurrent/CompletableFuture;";
    private static final String RUN_STORE_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/chunk/storage/IOWorker$PendingStore;)V";
    private static final String REGION_STORAGE_WRITE_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/CompoundTag;)V";
    private static final String GET_CHUNK_OUT_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;)Ljava/io/DataOutputStream;";
    private static final String REGION_FILE_WRITE_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;Ljava/nio/ByteBuffer;)V";

    private static final Set<String> LOAD_ASYNC_NAMES = Set.of("loadAsync", "m_156587_");
    private static final Set<String> SUBMIT_TASK_NAMES = Set.of("submitTask", "m_63545_");
    private static final Set<String> SCAN_CHUNK_NAMES = Set.of("scanChunk", "m_196358_");
    private static final Set<String> RUN_STORE_NAMES = Set.of("runStore", "m_63535_");
    private static final Set<String> PENDING_WRITES_NAMES = Set.of("pendingWrites", "f_63519_");
    private static final Set<String> PENDING_STORE_RESULT_NAMES = Set.of("result", "f_63566_");
    private static final Set<String> REGION_STORAGE_WRITE_NAMES = Set.of("write", "m_63708_");
    private static final Set<String> GET_CHUNK_OUT_NAMES = Set.of("getChunkDataOutputStream", "m_63678_");
    private static final Set<String> REGION_FILE_WRITE_NAMES = Set.of("write", "m_63654_");

    private static final int DISALLOWED_METHOD_FLAGS =
            Opcodes.ACC_STATIC
                    | Opcodes.ACC_ABSTRACT
                    | Opcodes.ACC_NATIVE
                    | Opcodes.ACC_SYNTHETIC
                    | Opcodes.ACC_BRIDGE;

    private static final String MIXIN_MERGED = "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";

    private static final String PIN_IO_WORKER_LOAD_ASYNC =
            "38b8e6f7d181a6d7f11bbbf623ab1b71538d78cc17757d59ba6631b7b405d5e7";
    private static final String PIN_IO_WORKER_RUN_STORE =
            "41946c09ea1c5d020a6819e8da4c6417068a3dcd49d92b3ac9ef27c3b5c39822";
    private static final String PIN_IO_WORKER_CLOSE =
            "3b5e9748c05f4845063a15cd93764492d37a44b2bd1d3b069d1edffb9513d83f";
    private static final String PIN_REGION_STORAGE_WRITE =
            "8a4d525197d5ca6dfe00355d584481f94774843f248e3d7eb28ba9a8a1217bd2";
    private static final String PIN_REGION_GET_CHUNK_OUT =
            "3fdb26fd78804ef9eefefef4a87b68da4969c772be285613b22aca266a8c4b9a";
    private static final String PIN_REGION_CHUNK_BUFFER_CLOSE =
            "cee0ce9e77e3bc6bbd6caa25d08e9c3390d9e13720e7f74cd03f08977539705c";

    private static final Map<String, String> SRG_TO_CANONICAL = Map.ofEntries(
            Map.entry(IO_WORKER + ".f_63515_", "LOGGER"),
            Map.entry(IO_WORKER + ".f_63516_", "shutdownRequested"),
            Map.entry(IO_WORKER + ".f_63517_", "mailbox"),
            Map.entry(IO_WORKER + ".f_63518_", "storage"),
            Map.entry(IO_WORKER + ".f_63519_", "pendingWrites"),
            Map.entry(IO_WORKER + ".m_63545_", "submitTask"),
            Map.entry(IO_WORKER + ".m_156589_", "lambda$loadAsync$2"),
            Map.entry(IO_WORKER + ".m_196933_", "lambda$close$14"),
            Map.entry(IO_WORKER_PENDING_STORE + ".f_63565_", "data"),
            Map.entry(IO_WORKER_PENDING_STORE + ".f_63566_", "result"),
            Map.entry(PROCESSOR_MAILBOX + ".m_18720_", "ask"),
            Map.entry(REGION_FILE_STORAGE + ".m_63711_", "getRegionFile"),
            Map.entry(REGION_FILE_STORAGE + ".m_63708_", "write"),
            Map.entry(REGION_FILE + ".f_63623_", "version"),
            Map.entry(REGION_FILE + ".m_156613_", "clear"),
            Map.entry(REGION_FILE + ".m_63678_", "getChunkDataOutputStream"),
            Map.entry(REGION_FILE + ".m_63654_", "write"),
            Map.entry(REGION_FILE_VERSION + ".m_63762_", "wrap"),
            Map.entry(REGION_FILE_CHUNK_BUFFER + ".f_63692_", "this$0"),
            Map.entry(REGION_FILE_CHUNK_BUFFER + ".f_63693_", "pos"),
            Map.entry(NBT_IO + ".m_128941_", "write")
    );

    private static final Set<String> CANONICAL_WITH_SRG = buildCanonicalWithSrg();

    private static final class AmbiguousAliasException extends RuntimeException {
        AmbiguousAliasException(String message) {
            super(message);
        }
    }

    private StorageFixLayout() {
    }

    private static Set<String> buildCanonicalWithSrg() {
        Set<String> result = new HashSet<>();
        for (Map.Entry<String, String> entry : SRG_TO_CANONICAL.entrySet()) {
            String key = entry.getKey();
            int dot = key.indexOf('.');
            if (dot > 0) {
                result.add(key.substring(0, dot + 1) + entry.getValue());
            }
        }
        return Set.copyOf(result);
    }

    public static List<String> ioWorkerProblems(Function<String, ClassNode> loader) {
        try {
            return inspectIoWorker(loader);
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.warn("Unable to inspect IOWorker storage-fix layout; storage corruption protection "
                    + "will be skipped", failure);
            return List.of(formatUnavailable("IOWorker layout inspection unavailable", failure));
        }
    }

    private static List<String> inspectIoWorker(Function<String, ClassNode> loader) {
        List<String> problems = new ArrayList<>();
        ClassNode worker = loader.apply(IO_WORKER);
        if (worker == null) {
            problems.add("IOWorker class missing or unreadable");
            return problems;
        }
        checkNoAmbiguousAliases(worker, problems);
        findUniqueField(worker, PENDING_WRITES_NAMES, "Ljava/util/Map;", false,
                "IOWorker.pendingWrites (instance Map)", problems);
        findUniqueMethod(worker, SUBMIT_TASK_NAMES, SUBMIT_TASK_DESC, false,
                "IOWorker.submitTask (instance method)", problems);
        validateInjectableMethod(worker, SCAN_CHUNK_NAMES, SCAN_CHUNK_DESC,
                "IOWorker.scanChunk", problems);
        checkPinnedMethod(worker, LOAD_ASYNC_NAMES, LOAD_ASYNC_DESC, "loadAsync",
                PIN_IO_WORKER_LOAD_ASYNC, "IOWorker.loadAsync", problems);
        checkPinnedMethod(worker, RUN_STORE_NAMES, RUN_STORE_DESC, "runStore",
                PIN_IO_WORKER_RUN_STORE, "IOWorker.runStore", problems);
        checkPinnedMethod(worker, Set.of("close"), "()V", "close",
                PIN_IO_WORKER_CLOSE, "IOWorker.close", problems);

        ClassNode pendingStore = loader.apply(IO_WORKER_PENDING_STORE);
        if (pendingStore == null) {
            problems.add("IOWorker$PendingStore class missing or unreadable");
        } else {
            checkNoAmbiguousAliases(pendingStore, problems);
            findUniqueField(pendingStore, PENDING_STORE_RESULT_NAMES,
                    "Ljava/util/concurrent/CompletableFuture;", false,
                    "IOWorker$PendingStore.result (instance CompletableFuture)", problems);
        }

        ClassNode storage = loader.apply(REGION_FILE_STORAGE);
        if (storage == null) {
            problems.add("RegionFileStorage class missing or unreadable");
        } else {
            checkNoAmbiguousAliases(storage, problems);
            findUniqueMethod(storage, REGION_STORAGE_WRITE_NAMES, REGION_STORAGE_WRITE_DESC, false,
                    "RegionFileStorage.write (instance method)", problems);
        }
        return problems;
    }

    public static List<String> regionAbortProblems(Function<String, ClassNode> loader) {
        try {
            return inspectRegionAbort(loader);
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.warn("Unable to inspect RegionFile storage-fix layout; aborted-write corruption "
                    + "protection will be skipped", failure);
            return List.of(formatUnavailable("RegionFile layout inspection unavailable", failure));
        }
    }

    private static List<String> inspectRegionAbort(Function<String, ClassNode> loader) {
        List<String> problems = new ArrayList<>();
        ClassNode storage = loader.apply(REGION_FILE_STORAGE);
        if (storage == null) {
            problems.add("RegionFileStorage class missing or unreadable");
        } else {
            checkNoAmbiguousAliases(storage, problems);
            checkPinnedMethod(storage, REGION_STORAGE_WRITE_NAMES, REGION_STORAGE_WRITE_DESC, "write",
                    PIN_REGION_STORAGE_WRITE, "RegionFileStorage.write", problems);
        }

        ClassNode regionFile = loader.apply(REGION_FILE);
        if (regionFile == null) {
            problems.add("RegionFile class missing or unreadable");
        } else {
            checkNoAmbiguousAliases(regionFile, problems);
            checkPinnedMethod(regionFile, GET_CHUNK_OUT_NAMES, GET_CHUNK_OUT_DESC, "getChunkDataOutputStream",
                    PIN_REGION_GET_CHUNK_OUT, "RegionFile.getChunkDataOutputStream", problems);
            findUniqueMethod(regionFile, REGION_FILE_WRITE_NAMES, REGION_FILE_WRITE_DESC, false,
                    "RegionFile.write(ChunkPos, ByteBuffer) (instance method)", problems);
        }

        ClassNode chunkBuffer = loader.apply(REGION_FILE_CHUNK_BUFFER);
        if (chunkBuffer == null) {
            problems.add("RegionFile$ChunkBuffer class missing or unreadable");
        } else {
            checkNoAmbiguousAliases(chunkBuffer, problems);
            checkPinnedMethod(chunkBuffer, Set.of("close"), "()V", "close",
                    PIN_REGION_CHUNK_BUFFER_CLOSE, "RegionFile$ChunkBuffer.close", problems);
        }
        return problems;
    }

    private static void checkNoAmbiguousAliases(ClassNode owner, List<String> problems) {
        String prefix = owner.name + ".";
        for (Map.Entry<String, String> entry : SRG_TO_CANONICAL.entrySet()) {
            if (!entry.getKey().startsWith(prefix)) {
                continue;
            }
            String srgName = entry.getKey().substring(prefix.length());
            String canonical = entry.getValue();
            if (hasFieldNamed(owner, srgName) && hasFieldNamed(owner, canonical)) {
                problems.add(owner.name + " declares ambiguous field aliases " + canonical + " and " + srgName);
            }
            if (hasMethodNamed(owner, srgName) && hasMethodNamed(owner, canonical)) {
                problems.add(owner.name + " declares ambiguous method aliases " + canonical + " and " + srgName);
            }
        }
    }

    private static boolean hasFieldNamed(ClassNode owner, String name) {
        if (owner.fields == null) {
            return false;
        }
        for (FieldNode field : owner.fields) {
            if (name.equals(field.name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMethodNamed(ClassNode owner, String name) {
        if (owner.methods == null) {
            return false;
        }
        for (MethodNode method : owner.methods) {
            if (name.equals(method.name)) {
                return true;
            }
        }
        return false;
    }

    private static MethodNode validateInjectableMethod(
            ClassNode owner,
            Set<String> names,
            String desc,
            String label,
            List<String> problems
    ) {
        MethodNode method = findUniqueMethod(owner, names, desc, false, label + " (instance method)", problems);
        if (method == null) {
            return null;
        }
        if ((method.access & DISALLOWED_METHOD_FLAGS) != 0) {
            problems.add(label + " modifiers changed");
            return null;
        }
        if (!hasExecutableInstruction(method.instructions)) {
            problems.add(label + " has no executable instructions");
            return null;
        }
        if (hasMixinMergedAnnotation(method)) {
            problems.add(label + " has another overwrite owner");
            return null;
        }
        return method;
    }

    private static boolean hasExecutableInstruction(InsnList instructions) {
        if (instructions == null) {
            return false;
        }
        for (AbstractInsnNode insn = instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn.getOpcode() >= 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMixinMergedAnnotation(MethodNode method) {
        return Stream.of(method.visibleAnnotations, method.invisibleAnnotations)
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .anyMatch(a -> MIXIN_MERGED.equals(a.desc));
    }

    private static void checkPinnedMethod(
            ClassNode owner,
            Set<String> names,
            String desc,
            String canonicalName,
            String expectedSha256,
            String label,
            List<String> problems
    ) {
        MethodNode method = validateInjectableMethod(owner, names, desc, label, problems);
        if (method == null) {
            return;
        }
        String actual;
        try {
            actual = fingerprint(method, canonicalName);
        } catch (AmbiguousAliasException ambiguous) {
            problems.add(label + " " + ambiguous.getMessage());
            return;
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.warn("Unable to fingerprint {} for storage-fix preflight; storage corruption protection "
                    + "will be skipped", label, failure);
            problems.add(formatUnavailable(label + " fingerprint unavailable", failure));
            return;
        }
        if (!expectedSha256.equals(actual)) {
            problems.add(label + " reviewed bytecode fingerprint changed (expected "
                    + expectedSha256 + ", got " + actual + ")");
        }
    }

    private static String formatUnavailable(String prefix, Throwable failure) {
        String detail = failure.getMessage();
        return prefix + " (" + failure.getClass().getSimpleName()
                + (detail != null && !detail.isBlank() ? ": " + detail : "") + ")";
    }

    /**
     * Constant-pool-, frame-, line-number-, and visibility-AT-independent SHA-256
     * fingerprint over the canonicalized executable instructions, exact
     * {@code InvokeDynamic} capture descriptor, exception table, and handlers.
     */
    static String fingerprint(MethodNode original, String canonicalName) {
        MethodNode copy = new MethodNode(
                original.access & ~(Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED
                        | Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL),
                canonicalName,
                original.desc,
                null,
                null
        );
        original.accept(copy);
        copy.signature = null;
        copy.exceptions = null;
        copy.parameters = null;
        copy.attrs = null;
        copy.visibleAnnotations = null;
        copy.invisibleAnnotations = null;
        copy.visibleTypeAnnotations = null;
        copy.invisibleTypeAnnotations = null;
        copy.visibleParameterAnnotations = null;
        copy.invisibleParameterAnnotations = null;
        copy.annotationDefault = null;
        copy.localVariables = null;
        copy.visibleLocalVariableAnnotations = null;
        copy.invisibleLocalVariableAnnotations = null;
        copy.maxStack = 0;
        copy.maxLocals = 0;

        Map<String, String> rawByCanonical = new HashMap<>();
        for (AbstractInsnNode insn : copy.instructions.toArray()) {
            if (insn instanceof FrameNode || insn instanceof LineNumberNode) {
                copy.instructions.remove(insn);
            } else if (insn instanceof FieldInsnNode fi) {
                fi.name = canonicalMemberChecked("F", fi.owner, fi.name, rawByCanonical);
            } else if (insn instanceof MethodInsnNode mi) {
                mi.name = canonicalMemberChecked("M", mi.owner, mi.name, rawByCanonical);
            } else if (insn instanceof InvokeDynamicInsnNode indy && indy.bsmArgs != null) {
                Object[] normalized = new Object[indy.bsmArgs.length];
                for (int i = 0; i < indy.bsmArgs.length; i++) {
                    Object arg = indy.bsmArgs[i];
                    if (arg instanceof Handle h) {
                        normalized[i] = new Handle(
                                h.getTag(),
                                h.getOwner(),
                                canonicalMemberChecked("H", h.getOwner(), h.getName(), rawByCanonical),
                                h.getDesc(),
                                h.isInterface()
                        );
                    } else {
                        normalized[i] = arg;
                    }
                }
                indy.bsmArgs = normalized;
            }
        }

        ClassNode isolated = new ClassNode();
        isolated.version = Opcodes.V17;
        isolated.access = Opcodes.ACC_PUBLIC;
        isolated.name = "Reviewed";
        isolated.superName = "java/lang/Object";
        isolated.methods.add(copy);
        ClassWriter writer = new ClassWriter(0);
        isolated.accept(writer);
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(writer.toByteArray()));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    private static String canonicalMemberChecked(
            String kind,
            String owner,
            String rawName,
            Map<String, String> rawByCanonical
    ) {
        String rawKey = owner + "." + rawName;
        String canonical = SRG_TO_CANONICAL.getOrDefault(rawKey, rawName);
        String canonicalKey = owner + "." + canonical;
        if (SRG_TO_CANONICAL.containsKey(rawKey) || CANONICAL_WITH_SRG.contains(canonicalKey)) {
            String trackedKey = kind + ":" + canonicalKey;
            String previous = rawByCanonical.putIfAbsent(trackedKey, rawName);
            if (previous != null && !previous.equals(rawName)) {
                throw new AmbiguousAliasException("references " + canonicalKey
                        + " via mixed aliases " + previous + " and " + rawName);
            }
        }
        return canonical;
    }

    private static FieldNode findUniqueField(
            ClassNode owner,
            Set<String> names,
            String desc,
            boolean isStatic,
            String label,
            List<String> problems
    ) {
        FieldNode found = null;
        if (owner.fields != null) {
            for (FieldNode field : owner.fields) {
                boolean staticMatch = ((field.access & Opcodes.ACC_STATIC) != 0) == isStatic;
                if (staticMatch && names.contains(field.name) && desc.equals(field.desc)) {
                    if (found != null) {
                        problems.add(label + " ambiguous (matched multiple fields)");
                        return null;
                    }
                    found = field;
                }
            }
        }
        if (found == null) {
            problems.add(label + " missing");
        }
        return found;
    }

    private static MethodNode findUniqueMethod(
            ClassNode owner,
            Set<String> names,
            String desc,
            boolean isStatic,
            String label,
            List<String> problems
    ) {
        MethodNode found = null;
        if (owner.methods != null) {
            for (MethodNode method : owner.methods) {
                boolean staticMatch = ((method.access & Opcodes.ACC_STATIC) != 0) == isStatic;
                if (staticMatch && names.contains(method.name) && desc.equals(method.desc)) {
                    if (found != null) {
                        problems.add(label + " ambiguous (matched multiple methods)");
                        return null;
                    }
                    found = method;
                }
            }
        }
        if (found == null) {
            problems.add(label + " missing");
        }
        return found;
    }
}
