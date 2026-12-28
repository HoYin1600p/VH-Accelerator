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

/**
 * Verifies the untransformed Minecraft 1.18.2 / Forge 40.3.x storage class
 * shapes required by the always-on {@code fix.storage.*} mixins (supporting
 * both official and SRG names).
 */
public final class StorageFixLayout {
    public static final String IO_WORKER = "net/minecraft/world/level/chunk/storage/IOWorker";
    public static final String REGION_FILE_STORAGE = "net/minecraft/world/level/chunk/storage/RegionFileStorage";
    public static final String REGION_FILE = "net/minecraft/world/level/chunk/storage/RegionFile";
    public static final String NBT_IO = "net/minecraft/nbt/NbtIo";

    private static final String LOAD_ASYNC_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;)Ljava/util/concurrent/CompletableFuture;";
    private static final String SUBMIT_TASK_DESC =
            "(Ljava/util/function/Supplier;)Ljava/util/concurrent/CompletableFuture;";
    private static final String REGION_STORAGE_WRITE_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/CompoundTag;)V";
    private static final String NBT_IO_WRITE_DESC =
            "(Lnet/minecraft/nbt/CompoundTag;Ljava/io/DataOutput;)V";
    private static final String REGION_FILE_WRITE_DESC =
            "(Lnet/minecraft/world/level/ChunkPos;Ljava/nio/ByteBuffer;)V";

    private static final Set<String> LOAD_ASYNC_NAMES = Set.of("loadAsync", "m_156587_");
    private static final Set<String> SUBMIT_TASK_NAMES = Set.of("submitTask", "m_63545_");
    private static final Set<String> PENDING_WRITES_NAMES = Set.of("pendingWrites", "f_63519_");
    private static final Set<String> REGION_STORAGE_WRITE_NAMES = Set.of("write", "m_63708_");
    private static final Set<String> NBT_IO_WRITE_NAMES = Set.of("write", "m_128941_");
    private static final Set<String> REGION_FILE_WRITE_NAMES = Set.of("write", "m_63654_");

    private StorageFixLayout() {
    }

    public static List<String> ioWorkerProblems(Function<String, ClassNode> loader) {
        List<String> problems = new ArrayList<>();
        ClassNode worker = loader.apply(IO_WORKER);
        if (worker == null) {
            problems.add("IOWorker class missing");
            return problems;
        }
        FieldNode pendingWrites = findField(worker, PENDING_WRITES_NAMES, "Ljava/util/Map;");
        if (pendingWrites == null) {
            problems.add("IOWorker.pendingWrites (Map) missing");
        }
        MethodNode loadAsync = findMethod(worker, LOAD_ASYNC_NAMES, LOAD_ASYNC_DESC);
        if (loadAsync == null) {
            problems.add("IOWorker.loadAsync missing");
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
            problems.add("RegionFileStorage class missing");
        } else {
            MethodNode write = findMethod(storage, REGION_STORAGE_WRITE_NAMES, REGION_STORAGE_WRITE_DESC);
            if (write == null) {
                problems.add("RegionFileStorage.write missing");
            } else if (write.instructions == null) {
                problems.add("RegionFileStorage.write has no bytecode");
            } else {
                MethodInsnNode nbtWriteCall = findCall(write, NBT_IO, NBT_IO_WRITE_NAMES, NBT_IO_WRITE_DESC, true);
                if (nbtWriteCall == null) {
                    problems.add("NbtIo.write call missing from RegionFileStorage.write");
                } else if (!isCoveredByTryCatch(write, nbtWriteCall)) {
                    problems.add("NbtIo.write call in RegionFileStorage.write is not covered by a try-catch handler");
                }
                int closeCalls = countCalls(write, "java/io/DataOutputStream", Set.of("close"), "()V", false);
                if (closeCalls < 2) {
                    problems.add("Expected at least 2 DataOutputStream.close calls in RegionFileStorage.write, found "
                            + closeCalls);
                }
            }
        }

        ClassNode regionFile = loader.apply(REGION_FILE);
        if (regionFile == null) {
            problems.add("RegionFile class missing");
        } else if (findMethod(regionFile, REGION_FILE_WRITE_NAMES, REGION_FILE_WRITE_DESC) == null) {
            problems.add("RegionFile.write(ChunkPos, ByteBuffer) missing");
        }
        return problems;
    }

    private static FieldNode findField(ClassNode owner, Set<String> names, String desc) {
        if (owner.fields == null) {
            return null;
        }
        for (FieldNode field : owner.fields) {
            if (names.contains(field.name) && desc.equals(field.desc)) {
                return field;
            }
        }
        return null;
    }

    private static MethodNode findMethod(ClassNode owner, Set<String> names, String desc) {
        if (owner.methods == null) {
            return null;
        }
        for (MethodNode method : owner.methods) {
            if (names.contains(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }

    private static MethodInsnNode findCall(
            MethodNode method,
            String owner,
            Set<String> names,
            String desc,
            boolean isStatic
    ) {
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode call
                    && matchesCall(call, owner, names, desc, isStatic)) {
                return call;
            }
        }
        return null;
    }

    private static int countCalls(
            MethodNode method,
            String owner,
            Set<String> names,
            String desc,
            boolean isStatic
    ) {
        int count = 0;
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode call
                    && matchesCall(call, owner, names, desc, isStatic)) {
                count++;
            }
        }
        return count;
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

    private static boolean isCoveredByTryCatch(MethodNode method, AbstractInsnNode target) {
        if (method.tryCatchBlocks == null || method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        int targetIndex = method.instructions.indexOf(target);
        if (targetIndex < 0) {
            return false;
        }
        for (TryCatchBlockNode block : method.tryCatchBlocks) {
            if (block.start == null || block.end == null || block.handler == null) {
                continue;
            }
            int startIndex = method.instructions.indexOf(block.start);
            int endIndex = method.instructions.indexOf(block.end);
            if (startIndex >= 0 && endIndex >= 0 && targetIndex >= startIndex && targetIndex < endIndex) {
                return true;
            }
        }
        return false;
    }
}
