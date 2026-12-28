package dev.hoyin1600p.vhaccelerator.storagefix;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Verifies the untransformed Minecraft 1.18.2 / Forge 40.3.x storage class
 * shapes and cleanup control-flow contracts required by the always-on
 * {@code fix.storage.*} mixins (supporting both official and SRG names).
 */
public final class StorageFixLayout {
    public static final String IO_WORKER = "net/minecraft/world/level/chunk/storage/IOWorker";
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
    private static final String VERSION_WRAP_OUT_DESC =
            "(Ljava/io/OutputStream;)Ljava/io/OutputStream;";
    private static final String NBT_IO_WRITE_DESC =
            "(Lnet/minecraft/nbt/CompoundTag;Ljava/io/DataOutput;)V";
    private static final String REGION_FILE_WRITE_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;Ljava/nio/ByteBuffer;)V";

    private static final Set<String> LOAD_ASYNC_NAMES = Set.of("loadAsync", "m_156587_");
    private static final Set<String> SUBMIT_TASK_NAMES = Set.of("submitTask", "m_63545_");
    private static final Set<String> SCAN_CHUNK_NAMES = Set.of("scanChunk", "m_196358_");
    private static final Set<String> RUN_STORE_NAMES = Set.of("runStore", "m_63535_");
    private static final Set<String> PENDING_WRITES_NAMES = Set.of("pendingWrites", "f_63519_");
    private static final Set<String> REGION_STORAGE_WRITE_NAMES = Set.of("write", "m_63708_");
    private static final Set<String> GET_CHUNK_OUT_NAMES = Set.of("getChunkDataOutputStream", "m_63678_");
    private static final Set<String> VERSION_WRAP_NAMES = Set.of("wrap", "m_63762_");
    private static final Set<String> NBT_IO_WRITE_NAMES = Set.of("write", "m_128941_");
    private static final Set<String> REGION_FILE_WRITE_NAMES = Set.of("write", "m_63654_");

    private StorageFixLayout() {
    }

    public static List<String> ioWorkerProblems(Function<String, ClassNode> loader) {
        List<String> problems = new ArrayList<>();
        ClassNode worker = loader.apply(IO_WORKER);
        if (worker == null) {
            problems.add("IOWorker class missing or unreadable");
            return problems;
        }
        FieldNode pendingWrites = findField(worker, PENDING_WRITES_NAMES, "Ljava/util/Map;", false);
        if (pendingWrites == null) {
            problems.add("IOWorker.pendingWrites (instance Map) missing");
        }
        if (findMethod(worker, SUBMIT_TASK_NAMES, SUBMIT_TASK_DESC, false) == null) {
            problems.add("IOWorker.submitTask (instance method) missing");
        }
        if (findMethod(worker, SCAN_CHUNK_NAMES, SCAN_CHUNK_DESC, false) == null) {
            problems.add("IOWorker.scanChunk (instance method) missing");
        }
        if (findMethod(worker, Set.of("close"), "()V", false) == null) {
            problems.add("IOWorker.close()V (instance method) missing");
        }
        MethodNode runStore = findMethod(worker, RUN_STORE_NAMES, RUN_STORE_DESC, false);
        if (runStore == null || runStore.instructions == null) {
            problems.add("IOWorker.runStore (instance method) missing");
        } else if (countCalls(runStore, REGION_FILE_STORAGE, REGION_STORAGE_WRITE_NAMES,
                REGION_STORAGE_WRITE_DESC, false) != 1) {
            problems.add("Expected exactly 1 RegionFileStorage.write call inside IOWorker.runStore");
        }
        MethodNode loadAsync = findMethod(worker, LOAD_ASYNC_NAMES, LOAD_ASYNC_DESC, false);
        if (loadAsync == null) {
            problems.add("IOWorker.loadAsync (instance method) missing");
        } else if (loadAsync.instructions == null) {
            problems.add("IOWorker.loadAsync has no bytecode");
        } else {
            int submitCalls = countCalls(loadAsync, IO_WORKER, SUBMIT_TASK_NAMES, SUBMIT_TASK_DESC, false);
            if (submitCalls != 1) {
                problems.add("Expected exactly 1 submitTask call inside IOWorker.loadAsync, found " + submitCalls);
            }
        }
        ClassNode storage = loader.apply(REGION_FILE_STORAGE);
        if (storage == null) {
            problems.add("RegionFileStorage class missing or unreadable");
        } else if (findMethod(storage, REGION_STORAGE_WRITE_NAMES, REGION_STORAGE_WRITE_DESC, false) == null) {
            problems.add("RegionFileStorage.write (instance method) missing");
        }
        return problems;
    }

    public static List<String> regionAbortProblems(Function<String, ClassNode> loader) {
        List<String> problems = new ArrayList<>();
        ClassNode storage = loader.apply(REGION_FILE_STORAGE);
        if (storage == null) {
            problems.add("RegionFileStorage class missing or unreadable");
        } else {
            checkRegionFileStorageWrite(storage, problems);
        }

        ClassNode regionFile = loader.apply(REGION_FILE);
        if (regionFile == null) {
            problems.add("RegionFile class missing or unreadable");
        } else {
            MethodNode getOut = findMethod(regionFile, GET_CHUNK_OUT_NAMES, GET_CHUNK_OUT_DESC, false);
            if (getOut == null || getOut.instructions == null) {
                problems.add("RegionFile.getChunkDataOutputStream (instance method) missing");
            } else if (countCalls(getOut, REGION_FILE_VERSION, VERSION_WRAP_NAMES,
                    VERSION_WRAP_OUT_DESC, false) != 1) {
                problems.add("Expected exactly 1 RegionFileVersion.wrap(OutputStream) call in "
                        + "RegionFile.getChunkDataOutputStream");
            }
            if (findMethod(regionFile, REGION_FILE_WRITE_NAMES, REGION_FILE_WRITE_DESC, false) == null) {
                problems.add("RegionFile.write(ChunkPos, ByteBuffer) (instance method) missing");
            }
        }

        ClassNode chunkBuffer = loader.apply(REGION_FILE_CHUNK_BUFFER);
        if (chunkBuffer == null) {
            problems.add("RegionFile$ChunkBuffer class missing or unreadable");
        } else {
            MethodNode close = findMethod(chunkBuffer, Set.of("close"), "()V", false);
            if (close == null || close.instructions == null) {
                problems.add("RegionFile$ChunkBuffer.close()V (instance method) missing");
            } else if (countCalls(close, REGION_FILE, REGION_FILE_WRITE_NAMES, REGION_FILE_WRITE_DESC, false) != 1) {
                problems.add("RegionFile$ChunkBuffer.close() must call RegionFile.write(ChunkPos, ByteBuffer) once");
            }
        }
        return problems;
    }

    private static void checkRegionFileStorageWrite(ClassNode storage, List<String> problems) {
        MethodNode write = findMethod(storage, REGION_STORAGE_WRITE_NAMES, REGION_STORAGE_WRITE_DESC, false);
        if (write == null) {
            problems.add("RegionFileStorage.write (instance method) missing");
            return;
        }
        if (write.instructions == null) {
            problems.add("RegionFileStorage.write has no bytecode");
            return;
        }
        List<MethodInsnNode> openCalls = findCalls(
                write, REGION_FILE, GET_CHUNK_OUT_NAMES, GET_CHUNK_OUT_DESC, false);
        if (openCalls.size() != 1) {
            problems.add("Expected exactly 1 RegionFile.getChunkDataOutputStream call in "
                    + "RegionFileStorage.write, found " + openCalls.size());
            return;
        }
        int streamSlot = findStoredLocalSlot(openCalls.get(0));
        if (streamSlot < 0) {
            problems.add("RegionFileStorage.write does not store getChunkDataOutputStream result in a local slot");
            return;
        }

        List<MethodInsnNode> nbtWrites = findCalls(write, NBT_IO, NBT_IO_WRITE_NAMES, NBT_IO_WRITE_DESC, true);
        if (nbtWrites.size() != 1) {
            problems.add("Expected exactly 1 static NbtIo.write call in RegionFileStorage.write, found "
                    + nbtWrites.size());
            return;
        }
        MethodInsnNode nbtWriteCall = nbtWrites.get(0);
        int outputArgSlot = findReceiverLocalSlot(nbtWriteCall);
        if (outputArgSlot != streamSlot) {
            problems.add("NbtIo.write output argument in RegionFileStorage.write does not load stream slot "
                    + streamSlot + " (found " + outputArgSlot + ")");
            return;
        }

        List<TryCatchBlockNode> catchAllBlocks = findCoveringCatchAllBlocks(write, nbtWriteCall);
        if (catchAllBlocks.isEmpty()) {
            problems.add("NbtIo.write call in RegionFileStorage.write is not covered by a catch-all handler");
            return;
        }

        List<MethodInsnNode> closeCalls = findCalls(write, "java/io/DataOutputStream", Set.of("close"), "()V", false);
        if (closeCalls.size() < 2) {
            problems.add("Expected at least 2 DataOutputStream.close calls in RegionFileStorage.write, found "
                    + closeCalls.size());
            return;
        }
        for (MethodInsnNode close : closeCalls) {
            if (findReceiverLocalSlot(close) != streamSlot) {
                problems.add("DataOutputStream.close call in RegionFileStorage.write does not close stream slot "
                        + streamSlot);
                return;
            }
        }

        boolean verifiedCatchCleanup = false;
        for (TryCatchBlockNode block : catchAllBlocks) {
            if (hasVerifiedCleanupHandler(write, block.handler, streamSlot)) {
                verifiedCatchCleanup = true;
                break;
            }
        }
        if (!verifiedCatchCleanup) {
            problems.add("RegionFileStorage.write catch-all handler does not guard non-null close of stream slot "
                    + streamSlot + " and rethrow");
        }
    }

    /**
     * Verifies javac's try-with-resources cleanup sequence:
     * {@code ASTORE exSlot; ALOAD streamSlot; IFNULL skip; ALOAD streamSlot; INVOKEVIRTUAL close; ...;
     * skip: ALOAD exSlot; ATHROW}.
     */
    private static boolean hasVerifiedCleanupHandler(MethodNode method, LabelNode handler, int streamSlot) {
        AbstractInsnNode cursor = nextRealInsn(handler);
        if (!(cursor instanceof VarInsnNode storeEx) || storeEx.getOpcode() != Opcodes.ASTORE) {
            return false;
        }
        int exSlot = storeEx.var;

        cursor = nextRealInsn(cursor.getNext());
        if (!(cursor instanceof VarInsnNode loadStream1)
                || loadStream1.getOpcode() != Opcodes.ALOAD
                || loadStream1.var != streamSlot) {
            return false;
        }

        cursor = nextRealInsn(cursor.getNext());
        if (!(cursor instanceof JumpInsnNode ifNull)
                || ifNull.getOpcode() != Opcodes.IFNULL
                || ifNull.label == null) {
            return false;
        }
        int skipIndex = method.instructions.indexOf(ifNull.label);
        if (skipIndex < 0) {
            return false;
        }

        boolean sawCloseBeforeSkip = false;
        for (AbstractInsnNode insn = cursor.getNext(); insn != null; insn = insn.getNext()) {
            int idx = method.instructions.indexOf(insn);
            if (idx >= skipIndex) {
                break;
            }
            if (insn instanceof MethodInsnNode call
                    && matchesCall(call, "java/io/DataOutputStream", Set.of("close"), "()V", false)
                    && findReceiverLocalSlot(call) == streamSlot) {
                sawCloseBeforeSkip = true;
                break;
            }
        }
        if (!sawCloseBeforeSkip) {
            return false;
        }

        AbstractInsnNode afterSkip = nextRealInsn(ifNull.label);
        if (!(afterSkip instanceof VarInsnNode loadEx)
                || loadEx.getOpcode() != Opcodes.ALOAD
                || loadEx.var != exSlot) {
            return false;
        }
        AbstractInsnNode throwInsn = nextRealInsn(afterSkip.getNext());
        return throwInsn != null && throwInsn.getOpcode() == Opcodes.ATHROW;
    }

    private static AbstractInsnNode nextRealInsn(AbstractInsnNode start) {
        for (AbstractInsnNode insn = start; insn != null; insn = insn.getNext()) {
            if (insn.getType() != AbstractInsnNode.LABEL
                    && insn.getType() != AbstractInsnNode.LINE
                    && insn.getType() != AbstractInsnNode.FRAME) {
                return insn;
            }
        }
        return null;
    }

    private static int findStoredLocalSlot(AbstractInsnNode call) {
        AbstractInsnNode next = nextRealInsn(call.getNext());
        if (next != null && next.getOpcode() == Opcodes.ASTORE && next instanceof VarInsnNode varInsn) {
            return varInsn.var;
        }
        return -1;
    }

    private static int findReceiverLocalSlot(AbstractInsnNode call) {
        for (AbstractInsnNode prev = call.getPrevious(); prev != null; prev = prev.getPrevious()) {
            if (prev.getOpcode() == Opcodes.ALOAD && prev instanceof VarInsnNode varInsn) {
                return varInsn.var;
            }
            if (prev.getType() != AbstractInsnNode.LABEL
                    && prev.getType() != AbstractInsnNode.LINE
                    && prev.getType() != AbstractInsnNode.FRAME) {
                return -1;
            }
        }
        return -1;
    }

    private static List<TryCatchBlockNode> findCoveringCatchAllBlocks(MethodNode method, AbstractInsnNode target) {
        List<TryCatchBlockNode> result = new ArrayList<>();
        if (method.tryCatchBlocks == null || method.tryCatchBlocks.isEmpty()) {
            return result;
        }
        int targetIndex = method.instructions.indexOf(target);
        if (targetIndex < 0) {
            return result;
        }
        for (TryCatchBlockNode block : method.tryCatchBlocks) {
            boolean catchAll = block.type == null || "java/lang/Throwable".equals(block.type);
            if (!catchAll || block.start == null || block.end == null || block.handler == null) {
                continue;
            }
            int startIndex = method.instructions.indexOf(block.start);
            int endIndex = method.instructions.indexOf(block.end);
            if (startIndex >= 0 && endIndex >= 0 && targetIndex >= startIndex && targetIndex < endIndex) {
                result.add(block);
            }
        }
        return result;
    }

    private static FieldNode findField(ClassNode owner, Set<String> names, String desc, boolean isStatic) {
        if (owner.fields == null) {
            return null;
        }
        for (FieldNode field : owner.fields) {
            boolean staticMatch = ((field.access & Opcodes.ACC_STATIC) != 0) == isStatic;
            if (staticMatch && names.contains(field.name) && desc.equals(field.desc)) {
                return field;
            }
        }
        return null;
    }

    private static MethodNode findMethod(ClassNode owner, Set<String> names, String desc, boolean isStatic) {
        if (owner.methods == null) {
            return null;
        }
        for (MethodNode method : owner.methods) {
            boolean staticMatch = ((method.access & Opcodes.ACC_STATIC) != 0) == isStatic;
            if (staticMatch && names.contains(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }

    private static List<MethodInsnNode> findCalls(
            MethodNode method,
            String owner,
            Set<String> names,
            String desc,
            boolean isStatic
    ) {
        List<MethodInsnNode> calls = new ArrayList<>();
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode call && matchesCall(call, owner, names, desc, isStatic)) {
                calls.add(call);
            }
        }
        return calls;
    }

    private static int countCalls(
            MethodNode method,
            String owner,
            Set<String> names,
            String desc,
            boolean isStatic
    ) {
        return findCalls(method, owner, names, desc, isStatic).size();
    }

    private static boolean matchesCall(
            MethodInsnNode call,
            String owner,
            Set<String> names,
            String desc,
            boolean isStatic
    ) {
        int opcode = call.getOpcode();
        boolean staticMatch = isStatic
                ? opcode == Opcodes.INVOKESTATIC
                : (opcode == Opcodes.INVOKEVIRTUAL || opcode == Opcodes.INVOKESPECIAL);
        return staticMatch
                && owner.equals(call.owner)
                && names.contains(call.name)
                && desc.equals(call.desc);
    }
}
