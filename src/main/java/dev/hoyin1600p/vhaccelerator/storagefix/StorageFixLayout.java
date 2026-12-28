package dev.hoyin1600p.vhaccelerator.storagefix;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Verifies the untransformed Minecraft 1.18.2 / Forge 40.3.x storage class
 * shapes and cleanup contracts required by the always-on {@code fix.storage.*}
 * mixins (supporting both official and SRG names).
 */
public final class StorageFixLayout {
    public static final String IO_WORKER = "net/minecraft/world/level/chunk/storage/IOWorker";
    public static final String REGION_FILE_STORAGE = "net/minecraft/world/level/chunk/storage/RegionFileStorage";
    public static final String REGION_FILE = "net/minecraft/world/level/chunk/storage/RegionFile";
    public static final String REGION_FILE_CHUNK_BUFFER =
            "net/minecraft/world/level/chunk/storage/RegionFile$ChunkBuffer";
    public static final String NBT_IO = "net/minecraft/nbt/NbtIo";

    private static final String LOAD_ASYNC_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;)Ljava/util/concurrent/CompletableFuture;";
    private static final String SUBMIT_TASK_DESC =
            "(Ljava/util/function/Supplier;)Ljava/util/concurrent/CompletableFuture;";
    private static final String SCAN_CHUNK_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/StreamTagVisitor;)Ljava/util/concurrent/CompletableFuture;";
    private static final String REGION_STORAGE_WRITE_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/CompoundTag;)V";
    private static final String GET_CHUNK_OUT_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;)Ljava/io/DataOutputStream;";
    private static final String NBT_IO_WRITE_DESC =
            "(Lnet/minecraft/nbt/CompoundTag;Ljava/io/DataOutput;)V";
    private static final String REGION_FILE_WRITE_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;Ljava/nio/ByteBuffer;)V";

    private static final Set<String> LOAD_ASYNC_NAMES = Set.of("loadAsync", "m_156587_");
    private static final Set<String> SUBMIT_TASK_NAMES = Set.of("submitTask", "m_63545_");
    private static final Set<String> SCAN_CHUNK_NAMES = Set.of("scanChunk", "m_196358_");
    private static final Set<String> PENDING_WRITES_NAMES = Set.of("pendingWrites", "f_63519_");
    private static final Set<String> REGION_STORAGE_WRITE_NAMES = Set.of("write", "m_63708_");
    private static final Set<String> GET_CHUNK_OUT_NAMES = Set.of("getChunkDataOutputStream", "m_63678_");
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
        MethodNode submitTask = findMethod(worker, SUBMIT_TASK_NAMES, SUBMIT_TASK_DESC, false);
        if (submitTask == null) {
            problems.add("IOWorker.submitTask (instance method) missing");
        }
        MethodNode scanChunk = findMethod(worker, SCAN_CHUNK_NAMES, SCAN_CHUNK_DESC, false);
        if (scanChunk == null) {
            problems.add("IOWorker.scanChunk (instance method) missing");
        }
        MethodNode loadAsync = findMethod(worker, LOAD_ASYNC_NAMES, LOAD_ASYNC_DESC, false);
        if (loadAsync == null) {
            problems.add("IOWorker.loadAsync (instance method) missing");
            return problems;
        }
        if (loadAsync.instructions == null) {
            problems.add("IOWorker.loadAsync has no bytecode");
            return problems;
        }
        int submitCalls = countCalls(loadAsync, IO_WORKER, SUBMIT_TASK_NAMES, SUBMIT_TASK_DESC, false);
        if (submitCalls != 1) {
            problems.add("Expected exactly 1 submitTask call inside IOWorker.loadAsync, found " + submitCalls);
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
        } else if (findMethod(regionFile, REGION_FILE_WRITE_NAMES, REGION_FILE_WRITE_DESC, false) == null) {
            problems.add("RegionFile.write(ChunkPos, ByteBuffer) (instance method) missing");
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
        int normalSameSlotCloses = 0;
        int catchSameSlotCloses = 0;
        for (MethodInsnNode close : closeCalls) {
            int loadedSlot = findReceiverLocalSlot(close);
            if (loadedSlot != streamSlot) {
                problems.add("DataOutputStream.close call in RegionFileStorage.write does not close the "
                        + "opened stream local slot " + streamSlot);
                continue;
            }
            if (isInHandlerRegion(write, close, catchAllBlocks)) {
                catchSameSlotCloses++;
            } else {
                normalSameSlotCloses++;
            }
        }
        if (normalSameSlotCloses < 1 || catchSameSlotCloses < 1) {
            problems.add("RegionFileStorage.write must close stream slot " + streamSlot
                    + " on both normal and catch-all paths (normal=" + normalSameSlotCloses
                    + ", catch=" + catchSameSlotCloses + ")");
        }
    }

    private static int findStoredLocalSlot(AbstractInsnNode call) {
        for (AbstractInsnNode next = call.getNext(); next != null; next = next.getNext()) {
            if (next.getOpcode() == Opcodes.ASTORE && next instanceof VarInsnNode varInsn) {
                return varInsn.var;
            }
            if (next.getType() != AbstractInsnNode.LABEL
                    && next.getType() != AbstractInsnNode.LINE
                    && next.getType() != AbstractInsnNode.FRAME) {
                return -1;
            }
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

    private static boolean isInHandlerRegion(
            MethodNode method,
            AbstractInsnNode target,
            List<TryCatchBlockNode> catchAllBlocks
    ) {
        int targetIndex = method.instructions.indexOf(target);
        if (targetIndex < 0) {
            return false;
        }
        for (TryCatchBlockNode block : catchAllBlocks) {
            int handlerIndex = method.instructions.indexOf(block.handler);
            if (handlerIndex >= 0 && targetIndex >= handlerIndex) {
                return true;
            }
        }
        return false;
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
