package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.*;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import dev.hoyin1600p.vhaccelerator.mixin.VHAcceleratorMixinPlugin;
import dev.hoyin1600p.vhaccelerator.storagefix.StorageFixLayout;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;

class StorageFixGateAndLayoutTest {
    private static final String IO_WORKER_COPY =
            "dev.hoyin1600p.vhaccelerator.mixin.fix.storage.IOWorkerPendingWriteCopyMixin";
    private static final String REGION_WRITE_INVOKER =
            "dev.hoyin1600p.vhaccelerator.mixin.fix.storage.RegionFileStorageWriteInvoker";
    private static final String REGION_ABORT =
            "dev.hoyin1600p.vhaccelerator.mixin.fix.storage.RegionFileStorageAbortMixin";
    private static final String REGION_DISCARD =
            "dev.hoyin1600p.vhaccelerator.mixin.fix.storage.RegionFileDiscardWriteMixin";
    private static final String REGION_BUFFER_ABORT =
            "dev.hoyin1600p.vhaccelerator.mixin.fix.storage.RegionFileChunkBufferAbortMixin";
    private static final String CHUNK_MAP_ASYNC =
            "dev.hoyin1600p.vhaccelerator.mixin.chunkio.ChunkMapAsyncReadMixin";
    private static final String CHUNK_STORAGE_ACCESSOR =
            "dev.hoyin1600p.vhaccelerator.mixin.chunkio.ChunkStorageAccessor";
    private static final String IO_WORKER_INVOKER =
            "dev.hoyin1600p.vhaccelerator.mixin.chunkio.IOWorkerInvoker";

    @Test
    void storageSafetyFixesStayAlwaysOnWhileAsyncReadSchedulingObeysToggle() {
        for (boolean client : new boolean[] {false, true}) {
            GateFactsBuilder off = new GateFactsBuilder();
            off.physicalClient = client;
            off.modListKnown = false;
            off.modDiscoveryFailed = true;
            off.commonMasterEnabled = false;
            off.asyncChunkDiskReads = false;
            off.vaultHuntersLoaded = false;

            MixinGateRules rules = new MixinGateRules(off.build(), gateInputs());
            assertTrue(rules.shouldApply(IO_WORKER_COPY));
            assertTrue(rules.shouldApply(REGION_WRITE_INVOKER));
            assertTrue(rules.shouldApply(REGION_ABORT));
            assertTrue(rules.shouldApply(REGION_DISCARD));
            assertTrue(rules.shouldApply(REGION_BUFFER_ABORT));
            assertFalse(rules.shouldApply(CHUNK_MAP_ASYNC));

            GateFactsBuilder on = new GateFactsBuilder();
            on.physicalClient = client;
            on.modListKnown = true;
            on.modDiscoveryFailed = false;
            on.commonMasterEnabled = true;
            on.asyncChunkDiskReads = true;

            MixinGateRules onRules = new MixinGateRules(on.build(), gateInputs());
            assertTrue(onRules.shouldApply(IO_WORKER_COPY));
            assertTrue(onRules.shouldApply(REGION_WRITE_INVOKER));
            assertTrue(onRules.shouldApply(REGION_ABORT));
            assertTrue(onRules.shouldApply(REGION_DISCARD));
            assertTrue(onRules.shouldApply(REGION_BUFFER_ABORT));
            assertTrue(onRules.shouldApply(CHUNK_MAP_ASYNC));
        }
    }

    @Test
    void layoutPreflightAcceptsOfficialAndSrgForgeClasses() {
        Function<String, ClassNode> officialLoader = StorageFixGateAndLayoutTest::loadClassNode;
        assertEquals(List.of(), StorageFixLayout.ioWorkerProblems(officialLoader));
        assertEquals(List.of(), StorageFixLayout.regionAbortProblems(officialLoader));

        Function<String, ClassNode> srgLoader = name -> {
            ClassNode node = loadClassNode(name);
            if (node == null) {
                return null;
            }
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                renameField(node, "LOGGER", "f_63515_");
                renameField(node, "shutdownRequested", "f_63516_");
                renameField(node, "mailbox", "f_63517_");
                renameField(node, "storage", "f_63518_");
                renameField(node, "pendingWrites", "f_63519_");
                renameMethod(node, "loadAsync", "m_156587_");
                renameMethod(node, "submitTask", "m_63545_");
                renameMethod(node, "scanChunk", "m_196358_");
                renameMethod(node, "runStore", "m_63535_");
                rewriteCalls(node, StorageFixLayout.IO_WORKER, "submitTask", "m_63545_");
                rewriteCalls(node, StorageFixLayout.REGION_FILE_STORAGE, "write", "m_63708_");
                rewriteCalls(node, StorageFixLayout.PROCESSOR_MAILBOX, "ask", "m_18720_");
                rewriteFieldReads(node, StorageFixLayout.IO_WORKER_PENDING_STORE, "data", "f_63565_");
                rewriteFieldReads(node, StorageFixLayout.IO_WORKER_PENDING_STORE, "result", "f_63566_");
                rewriteIndyHandles(node, StorageFixLayout.IO_WORKER, "lambda$loadAsync$2", "m_156589_");
                rewriteIndyHandles(node, StorageFixLayout.IO_WORKER, "lambda$close$14", "m_196933_");
            } else if (StorageFixLayout.IO_WORKER_PENDING_STORE.equals(name)) {
                renameField(node, "data", "f_63565_");
                renameField(node, "result", "f_63566_");
            } else if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                renameMethod(node, "write", "m_63708_");
                rewriteCalls(node, StorageFixLayout.REGION_FILE_STORAGE, "getRegionFile", "m_63711_");
                rewriteCalls(node, StorageFixLayout.REGION_FILE, "clear", "m_156613_");
                rewriteCalls(node, StorageFixLayout.REGION_FILE, "getChunkDataOutputStream", "m_63678_");
                rewriteCalls(node, StorageFixLayout.NBT_IO, "write", "m_128941_");
            } else if (StorageFixLayout.REGION_FILE.equals(name)) {
                renameField(node, "version", "f_63623_");
                renameMethod(node, "write", "m_63654_");
                renameMethod(node, "getChunkDataOutputStream", "m_63678_");
                rewriteCalls(node, StorageFixLayout.REGION_FILE_VERSION, "wrap", "m_63762_");
            } else if (StorageFixLayout.REGION_FILE_CHUNK_BUFFER.equals(name)) {
                renameField(node, "this$0", "f_63692_");
                renameField(node, "pos", "f_63693_");
                rewriteCalls(node, StorageFixLayout.REGION_FILE, "write", "m_63654_");
            }
            return node;
        };
        assertEquals(List.of(), StorageFixLayout.ioWorkerProblems(srgLoader));
        assertEquals(List.of(), StorageFixLayout.regionAbortProblems(srgLoader));
    }

    @Test
    void layoutPreflightRejectsIncompatibleShapesAndControlFlow() {
        Function<String, ClassNode> realLoader = StorageFixGateAndLayoutTest::loadClassNode;

        // Null class nodes.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> null).isEmpty());
        assertFalse(StorageFixLayout.regionAbortProblems(name -> null).isEmpty());

        // Missing pendingWrites, wrong static modifier, missing scanChunk, missing submitTask, missing runStore.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                node.fields.removeIf(f -> "pendingWrites".equals(f.name));
            }
            return node;
        }).isEmpty());
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                for (FieldNode f : node.fields) {
                    if ("pendingWrites".equals(f.name)) {
                        f.access |= Opcodes.ACC_STATIC;
                    }
                }
            }
            return node;
        }).isEmpty());
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                node.methods.removeIf(m -> "scanChunk".equals(m.name));
            }
            return node;
        }).isEmpty());
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode loadAsync = node.methods.stream()
                        .filter(m -> "loadAsync".equals(m.name)).findFirst().orElseThrow();
                loadAsync.instructions.clear();
            }
            return node;
        }).isEmpty());
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                node.methods.removeIf(m -> "runStore".equals(m.name));
            }
            return node;
        }).isEmpty());

        // Missing ProcessorMailbox.close() inside IOWorker.close() must fail preflight.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode close = node.methods.stream()
                        .filter(m -> "close".equals(m.name)).findFirst().orElseThrow();
                for (AbstractInsnNode insn = close.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode call
                            && StorageFixLayout.PROCESSOR_MAILBOX.equals(call.owner)
                            && "close".equals(call.name)) {
                        close.instructions.remove(call);
                        break;
                    }
                }
            }
            return node;
        }).isEmpty());

        // Missing CompletableFuture.join() drain before ProcessorMailbox.close() must fail preflight.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode close = node.methods.stream()
                        .filter(m -> "close".equals(m.name)).findFirst().orElseThrow();
                for (AbstractInsnNode insn = close.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode call
                            && "java/util/concurrent/CompletableFuture".equals(call.owner)
                            && "join".equals(call.name)) {
                        close.instructions.remove(call);
                        break;
                    }
                }
            }
            return node;
        }).isEmpty());

        // Missing IOWorker$PendingStore.result field must fail preflight.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER_PENDING_STORE.equals(name)) {
                node.fields.removeIf(f -> "result".equals(f.name) || "f_63566_".equals(f.name));
            }
            return node;
        }).isEmpty());

        // Draining a different mailbox field than the one closed must fail preflight.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode close = node.methods.stream()
                        .filter(m -> "close".equals(m.name)).findFirst().orElseThrow();
                for (AbstractInsnNode insn = close.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof FieldInsnNode fi
                            && fi.getOpcode() == Opcodes.GETFIELD
                            && StorageFixLayout.IO_WORKER.equals(fi.owner)
                            && "Lnet/minecraft/util/thread/ProcessorMailbox;".equals(fi.desc)) {
                        fi.name = "otherMailbox";
                        break;
                    }
                }
            }
            return node;
        }).isEmpty());

        // Caught pre-write IOException inside IOWorker.runStore's protected Exception range must fail preflight.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode runStore = node.methods.stream()
                        .filter(m -> "runStore".equals(m.name)).findFirst().orElseThrow();
                TryCatchBlockNode catchBlock = runStore.tryCatchBlocks.get(0);
                LabelNode normalWrite = new LabelNode();
                AbstractInsnNode athrow = new InsnNode(Opcodes.ATHROW);
                runStore.instructions.insert(catchBlock.start, normalWrite);
                runStore.instructions.insert(catchBlock.start, athrow);
                runStore.instructions.insert(catchBlock.start, new MethodInsnNode(
                        Opcodes.INVOKESPECIAL, "java/io/IOException", "<init>", "()V", false));
                runStore.instructions.insert(catchBlock.start, new InsnNode(Opcodes.DUP));
                runStore.instructions.insert(catchBlock.start, new TypeInsnNode(Opcodes.NEW, "java/io/IOException"));
                runStore.instructions.insert(catchBlock.start, new JumpInsnNode(Opcodes.IFNULL, normalWrite));
                runStore.instructions.insert(catchBlock.start, new VarInsnNode(Opcodes.ALOAD, 1));
                int startIdx = runStore.instructions.indexOf(catchBlock.start);
                int endIdx = runStore.instructions.indexOf(catchBlock.end);
                int throwIdx = runStore.instructions.indexOf(athrow);
                assertTrue(startIdx <= throwIdx && throwIdx < endIdx,
                        "synthetic ATHROW must lie inside the Exception handler range");
                assertValidBytecode(StorageFixLayout.IO_WORKER, runStore);
            }
            return node;
        }).isEmpty());

        // Alternate pending-hit return inside IOWorker.loadAsync bypassing submitTask must fail preflight.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode loadAsync = node.methods.stream()
                        .filter(m -> "loadAsync".equals(m.name)).findFirst().orElseThrow();
                AbstractInsnNode first = loadAsync.instructions.getFirst();
                LabelNode normalLoad = new LabelNode();
                loadAsync.instructions.insertBefore(first, new VarInsnNode(Opcodes.ALOAD, 1));
                loadAsync.instructions.insertBefore(first, new JumpInsnNode(Opcodes.IFNULL, normalLoad));
                loadAsync.instructions.insertBefore(first, new InsnNode(Opcodes.ACONST_NULL));
                loadAsync.instructions.insertBefore(first, new MethodInsnNode(
                        Opcodes.INVOKESTATIC,
                        "java/util/concurrent/CompletableFuture",
                        "completedFuture",
                        "(Ljava/lang/Object;)Ljava/util/concurrent/CompletableFuture;",
                        false));
                loadAsync.instructions.insertBefore(first, new InsnNode(Opcodes.ARETURN));
                loadAsync.instructions.insertBefore(first, normalLoad);
                assertValidBytecode(StorageFixLayout.IO_WORKER, loadAsync);
            }
            return node;
        }).isEmpty());

        // Narrowed catch type (IOException instead of Exception) in IOWorker.runStore must fail preflight.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode runStore = node.methods.stream()
                        .filter(m -> "runStore".equals(m.name)).findFirst().orElseThrow();
                runStore.tryCatchBlocks.get(0).type = "java/io/IOException";
                assertValidBytecode(StorageFixLayout.IO_WORKER, runStore);
            }
            return node;
        }).isEmpty());

        // Missing completeExceptionally in IOWorker.runStore's catch handler must fail preflight.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode runStore = node.methods.stream()
                        .filter(m -> "runStore".equals(m.name)).findFirst().orElseThrow();
                for (AbstractInsnNode insn = runStore.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode call
                            && "java/util/concurrent/CompletableFuture".equals(call.owner)
                            && "completeExceptionally".equals(call.name)) {
                        runStore.instructions.insertBefore(call, new InsnNode(Opcodes.POP));
                        runStore.instructions.insertBefore(call, new InsnNode(Opcodes.POP));
                        runStore.instructions.insertBefore(call, new InsnNode(Opcodes.ICONST_0));
                        runStore.instructions.remove(call);
                        break;
                    }
                }
                assertValidBytecode(StorageFixLayout.IO_WORKER, runStore);
            }
            return node;
        }).isEmpty());

        // Overwriting exception local (slot 3) or PendingStore local (slot 2) in runStore catch must fail preflight.
        for (int overwrittenSlot : new int[] {2, 3}) {
            assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
                ClassNode node = realLoader.apply(name);
                if (StorageFixLayout.IO_WORKER.equals(name)) {
                    MethodNode runStore = node.methods.stream()
                            .filter(m -> "runStore".equals(m.name)).findFirst().orElseThrow();
                    for (AbstractInsnNode insn = runStore.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                        if (insn instanceof MethodInsnNode call
                                && "org/slf4j/Logger".equals(call.owner)
                                && "error".equals(call.name)) {
                            runStore.instructions.insert(call, new VarInsnNode(Opcodes.ASTORE, overwrittenSlot));
                            runStore.instructions.insert(call, new InsnNode(Opcodes.ACONST_NULL));
                            break;
                        }
                    }
                    assertValidBytecode(StorageFixLayout.IO_WORKER, runStore);
                }
                return node;
            }).isEmpty());
        }

        // Inverted IOWorker.close() CAS branch (IFNE -> IFEQ) must fail preflight.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode close = node.methods.stream()
                        .filter(m -> "close".equals(m.name)).findFirst().orElseThrow();
                for (AbstractInsnNode insn = close.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.IFNE) {
                        jump.setOpcode(Opcodes.IFEQ);
                        break;
                    }
                }
                assertValidBytecode(StorageFixLayout.IO_WORKER, close);
            }
            return node;
        }).isEmpty());

        // Swapping INVOKEVIRTUAL submitTask to INVOKESPECIAL inside IOWorker.loadAsync must fail preflight.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode loadAsync = node.methods.stream()
                        .filter(m -> "loadAsync".equals(m.name)).findFirst().orElseThrow();
                for (AbstractInsnNode insn = loadAsync.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode call && "submitTask".equals(call.name)) {
                        call.setOpcode(Opcodes.INVOKESPECIAL);
                        break;
                    }
                }
                assertValidBytecode(StorageFixLayout.IO_WORKER, loadAsync);
            }
            return node;
        }).isEmpty());

        // Inverted null-tag branch in RegionFileStorage.write (IFNONNULL -> IFNULL) must fail preflight.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                MethodNode write = node.methods.stream()
                        .filter(m -> "write".equals(m.name)).findFirst().orElseThrow();
                for (AbstractInsnNode insn = write.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.IFNONNULL) {
                        jump.setOpcode(Opcodes.IFNULL);
                        break;
                    }
                }
                assertValidBytecode(StorageFixLayout.REGION_FILE_STORAGE, write);
            }
            return node;
        }).isEmpty());

        // Secondary catch-all range extended through primary ATHROW must fail preflight.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                MethodNode write = node.methods.stream()
                        .filter(m -> "write".equals(m.name)).findFirst().orElseThrow();
                AbstractInsnNode athrow = null;
                for (AbstractInsnNode insn = write.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn.getOpcode() == Opcodes.ATHROW) {
                        athrow = insn;
                        break;
                    }
                }
                assertNotNull(athrow);
                LabelNode afterAthrow = new LabelNode();
                write.instructions.insert(athrow, afterAthrow);
                write.tryCatchBlocks.get(1).end = afterAthrow;
                assertValidBytecode(StorageFixLayout.REGION_FILE_STORAGE, write);
            }
            return node;
        }).isEmpty());

        // Secondary handler reusing primary exception slot for addSuppressed (self-suppression) must fail preflight.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                MethodNode write = node.methods.stream()
                        .filter(m -> "write".equals(m.name)).findFirst().orElseThrow();
                AbstractInsnNode primaryStore = write.tryCatchBlocks.get(0).handler.getNext();
                while (primaryStore != null && primaryStore.getOpcode() != Opcodes.ASTORE) {
                    primaryStore = primaryStore.getNext();
                }
                assertNotNull(primaryStore);
                int primaryExSlot = ((VarInsnNode) primaryStore).var;
                AbstractInsnNode secStore = write.tryCatchBlocks.get(1).handler.getNext();
                while (secStore != null && secStore.getOpcode() != Opcodes.ASTORE) {
                    secStore = secStore.getNext();
                }
                assertNotNull(secStore);
                int secSlot = ((VarInsnNode) secStore).var;
                ((VarInsnNode) secStore).var = primaryExSlot;
                for (AbstractInsnNode insn = secStore.getNext(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof VarInsnNode vi && vi.getOpcode() == Opcodes.ALOAD && vi.var == secSlot) {
                        vi.var = primaryExSlot;
                        break;
                    }
                }
                assertValidBytecode(StorageFixLayout.REGION_FILE_STORAGE, write);
            }
            return node;
        }).isEmpty());

        // NbtIo.write output argument loaded from a different local slot than the opened stream.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                MethodNode write = node.methods.stream()
                        .filter(m -> "write".equals(m.name)).findFirst().orElseThrow();
                for (AbstractInsnNode insn = write.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode call
                            && StorageFixLayout.NBT_IO.equals(call.owner)
                            && "write".equals(call.name)) {
                        AbstractInsnNode prev = call.getPrevious();
                        while (prev != null && prev.getOpcode() != Opcodes.ALOAD) {
                            prev = prev.getPrevious();
                        }
                        assertNotNull(prev);
                        ((VarInsnNode) prev).var = 99;
                        break;
                    }
                }
            }
            return node;
        }).isEmpty());

        // Only 1 DataOutputStream.close() call.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                MethodNode write = node.methods.stream()
                        .filter(m -> "write".equals(m.name)).findFirst().orElseThrow();
                for (AbstractInsnNode insn = write.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode call
                            && "java/io/DataOutputStream".equals(call.owner)
                            && "close".equals(call.name)) {
                        write.instructions.remove(call);
                        break;
                    }
                }
            }
            return node;
        }).isEmpty());

        // Try-catch catches only IOException instead of catch-all.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                MethodNode write = node.methods.stream()
                        .filter(m -> "write".equals(m.name)).findFirst().orElseThrow();
                for (TryCatchBlockNode block : write.tryCatchBlocks) {
                    block.type = "java/io/IOException";
                }
            }
            return node;
        }).isEmpty());

        // Inverted IFNULL -> IFNONNULL in catch-all cleanup handler must fail preflight.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                MethodNode write = node.methods.stream()
                        .filter(m -> "write".equals(m.name)).findFirst().orElseThrow();
                for (TryCatchBlockNode block : write.tryCatchBlocks) {
                    if (block.type == null || "java/lang/Throwable".equals(block.type)) {
                        for (AbstractInsnNode insn = block.handler; insn != null; insn = insn.getNext()) {
                            if (insn instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.IFNULL) {
                                jump.setOpcode(Opcodes.IFNONNULL);
                                break;
                            }
                        }
                    }
                }
            }
            return node;
        }).isEmpty());

        // Bypassed close inside catch-all cleanup handler must fail preflight.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                MethodNode write = node.methods.stream()
                        .filter(m -> "write".equals(m.name)).findFirst().orElseThrow();
                for (TryCatchBlockNode block : write.tryCatchBlocks) {
                    if (block.type == null || "java/lang/Throwable".equals(block.type)) {
                        for (AbstractInsnNode insn = block.handler; insn != null; insn = insn.getNext()) {
                            if (insn instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.IFNULL) {
                                write.instructions.insert(jump, new JumpInsnNode(Opcodes.IFNE, jump.label));
                                write.instructions.insert(jump, new InsnNode(Opcodes.ICONST_1));
                                break;
                            }
                        }
                    }
                }
            }
            return node;
        }).isEmpty());

        // Bypassed close on the normal path after NbtIo.write must fail preflight.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                MethodNode write = node.methods.stream()
                        .filter(m -> "write".equals(m.name)).findFirst().orElseThrow();
                for (AbstractInsnNode insn = write.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode call
                            && StorageFixLayout.NBT_IO.equals(call.owner)
                            && "write".equals(call.name)) {
                        for (AbstractInsnNode next = call.getNext(); next != null; next = next.getNext()) {
                            if (next instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.IFNULL) {
                                write.instructions.insert(jump, new JumpInsnNode(Opcodes.IFNE, jump.label));
                                write.instructions.insert(jump, new InsnNode(Opcodes.ICONST_1));
                                break;
                            }
                        }
                        break;
                    }
                }
            }
            return node;
        }).isEmpty());

        // Earlier typed exception handler covering NbtIo.write before catch-all must fail preflight.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                MethodNode write = node.methods.stream()
                        .filter(m -> "write".equals(m.name)).findFirst().orElseThrow();
                TryCatchBlockNode catchAll = write.tryCatchBlocks.stream()
                        .filter(b -> b.type == null || "java/lang/Throwable".equals(b.type))
                        .findFirst().orElseThrow();
                LabelNode typedHandler = new LabelNode();
                write.instructions.add(typedHandler);
                write.instructions.add(new InsnNode(Opcodes.ATHROW));
                write.tryCatchBlocks.add(0, new TryCatchBlockNode(
                        catchAll.start, catchAll.end, typedHandler, "java/io/IOException"));
            }
            return node;
        }).isEmpty());

        // Primary catch-all range extended through normal DataOutputStream.close() must fail preflight.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                MethodNode write = node.methods.stream()
                        .filter(m -> "write".equals(m.name)).findFirst().orElseThrow();
                MethodInsnNode firstClose = null;
                for (AbstractInsnNode insn = write.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode call
                            && "java/io/DataOutputStream".equals(call.owner)
                            && "close".equals(call.name)) {
                        firstClose = call;
                        break;
                    }
                }
                assertNotNull(firstClose);
                LabelNode extendedEnd = new LabelNode();
                write.instructions.insert(firstClose, extendedEnd);
                write.tryCatchBlocks.get(0).end = extendedEnd;
                assertValidBytecode(StorageFixLayout.REGION_FILE_STORAGE, write);
            }
            return node;
        }).isEmpty());

        // Early conditional return between getChunkDataOutputStream ASTORE and NbtIo.write must fail preflight.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                MethodNode write = node.methods.stream()
                        .filter(m -> "write".equals(m.name)).findFirst().orElseThrow();
                for (AbstractInsnNode insn = write.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode call
                            && StorageFixLayout.REGION_FILE.equals(call.owner)
                            && "getChunkDataOutputStream".equals(call.name)) {
                        AbstractInsnNode store = call.getNext();
                        while (store != null && store.getOpcode() != Opcodes.ASTORE) {
                            store = store.getNext();
                        }
                        assertNotNull(store);
                        LabelNode cont = new LabelNode();
                        write.instructions.insert(store, cont);
                        write.instructions.insert(store, new InsnNode(Opcodes.RETURN));
                        write.instructions.insert(store, new JumpInsnNode(Opcodes.IFEQ, cont));
                        write.instructions.insert(store, new InsnNode(Opcodes.ICONST_0));
                        break;
                    }
                }
            }
            return node;
        }).isEmpty());

        // Verifier-valid alternate incoming branch directly to NbtIo.write must fail preflight.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                MethodNode write = node.methods.stream()
                        .filter(m -> "write".equals(m.name)).findFirst().orElseThrow();
                MethodInsnNode openCall = null;
                MethodInsnNode nbtCall = null;
                int streamSlot = -1;
                for (AbstractInsnNode insn = write.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode call
                            && StorageFixLayout.REGION_FILE.equals(call.owner)
                            && "getChunkDataOutputStream".equals(call.name)) {
                        openCall = call;
                        AbstractInsnNode store = call.getNext();
                        while (store != null && store.getOpcode() != Opcodes.ASTORE) {
                            store = store.getNext();
                        }
                        assertNotNull(store);
                        streamSlot = ((VarInsnNode) store).var;
                    } else if (insn instanceof MethodInsnNode call
                            && StorageFixLayout.NBT_IO.equals(call.owner)
                            && "write".equals(call.name)) {
                        nbtCall = call;
                        break;
                    }
                }
                assertNotNull(openCall);
                assertNotNull(nbtCall);
                assertTrue(streamSlot >= 0);
                // Insert branch before the `ALOAD region` receiver preceding openCall.
                AbstractInsnNode openStart = openCall.getPrevious();
                while (openStart != null && openStart.getOpcode() != Opcodes.ALOAD) {
                    openStart = openStart.getPrevious();
                }
                if (openStart != null && openStart.getPrevious() != null
                        && openStart.getPrevious().getOpcode() == Opcodes.ALOAD) {
                    openStart = openStart.getPrevious();
                }
                assertNotNull(openStart);
                LabelNode normalOpen = new LabelNode();
                LabelNode nbtTarget = new LabelNode();
                write.instructions.insertBefore(openStart, new InsnNode(Opcodes.ICONST_0));
                write.instructions.insertBefore(openStart, new JumpInsnNode(Opcodes.IFEQ, normalOpen));
                write.instructions.insertBefore(openStart, new InsnNode(Opcodes.ACONST_NULL));
                write.instructions.insertBefore(openStart, new VarInsnNode(Opcodes.ASTORE, streamSlot));
                write.instructions.insertBefore(openStart, new VarInsnNode(Opcodes.ALOAD, 2));
                write.instructions.insertBefore(openStart, new VarInsnNode(Opcodes.ALOAD, streamSlot));
                write.instructions.insertBefore(openStart, new JumpInsnNode(Opcodes.GOTO, nbtTarget));
                write.instructions.insertBefore(openStart, normalOpen);
                write.instructions.insertBefore(nbtCall, nbtTarget);
                assertValidBytecode(StorageFixLayout.REGION_FILE_STORAGE, write);
            }
            return node;
        }).isEmpty());

        // Third DataOutputStream.close() reusing stream slot 4 must fail preflight (passes BasicVerifier).
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                MethodNode write = node.methods.stream()
                        .filter(m -> "write".equals(m.name)).findFirst().orElseThrow();
                int streamSlot = -1;
                for (AbstractInsnNode insn = write.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode call
                            && StorageFixLayout.REGION_FILE.equals(call.owner)
                            && "getChunkDataOutputStream".equals(call.name)) {
                        AbstractInsnNode store = call.getNext();
                        while (store != null && store.getOpcode() != Opcodes.ASTORE) {
                            store = store.getNext();
                        }
                        assertNotNull(store);
                        streamSlot = ((VarInsnNode) store).var;
                        break;
                    }
                }
                assertTrue(streamSlot >= 0);
                AbstractInsnNode first = write.instructions.getFirst();
                LabelNode skipExtra = new LabelNode();
                write.instructions.insertBefore(first, new InsnNode(Opcodes.ACONST_NULL));
                write.instructions.insertBefore(first, new VarInsnNode(Opcodes.ASTORE, streamSlot));
                write.instructions.insertBefore(first, new VarInsnNode(Opcodes.ALOAD, streamSlot));
                write.instructions.insertBefore(first, new JumpInsnNode(Opcodes.IFNULL, skipExtra));
                write.instructions.insertBefore(first, new VarInsnNode(Opcodes.ALOAD, streamSlot));
                write.instructions.insertBefore(first, new MethodInsnNode(
                        Opcodes.INVOKEVIRTUAL, "java/io/DataOutputStream", "close", "()V", false));
                write.instructions.insertBefore(first, skipExtra);
                assertValidBytecode(StorageFixLayout.REGION_FILE_STORAGE, write);
            }
            return node;
        }).isEmpty());

        // Early conditional return bypassing RegionFileVersion.wrap in getChunkDataOutputStream must fail preflight.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE.equals(name)) {
                MethodNode getOut = node.methods.stream()
                        .filter(m -> "getChunkDataOutputStream".equals(m.name)).findFirst().orElseThrow();
                AbstractInsnNode first = getOut.instructions.getFirst();
                LabelNode vanilla = new LabelNode();
                getOut.instructions.insertBefore(first, new InsnNode(Opcodes.ICONST_0));
                getOut.instructions.insertBefore(first, new JumpInsnNode(Opcodes.IFEQ, vanilla));
                getOut.instructions.insertBefore(first, new TypeInsnNode(Opcodes.NEW, "java/io/DataOutputStream"));
                getOut.instructions.insertBefore(first, new InsnNode(Opcodes.DUP));
                getOut.instructions.insertBefore(first, new InsnNode(Opcodes.ACONST_NULL));
                getOut.instructions.insertBefore(first, new MethodInsnNode(
                        Opcodes.INVOKESPECIAL, "java/io/DataOutputStream", "<init>", "(Ljava/io/OutputStream;)V", false));
                getOut.instructions.insertBefore(first, new InsnNode(Opcodes.ARETURN));
                getOut.instructions.insertBefore(first, vanilla);
                assertValidBytecode(StorageFixLayout.REGION_FILE, getOut);
            }
            return node;
        }).isEmpty());

        // Missing RegionFileVersion.wrap call in RegionFile.getChunkDataOutputStream.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE.equals(name)) {
                MethodNode getOut = node.methods.stream()
                        .filter(m -> "getChunkDataOutputStream".equals(m.name)).findFirst().orElseThrow();
                getOut.instructions.clear();
            }
            return node;
        }).isEmpty());

        // Valid-stack wrapper replacement (POP + nullOutputStream) before RegionFileVersion.wrap must fail preflight.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE.equals(name)) {
                MethodNode getOut = node.methods.stream()
                        .filter(m -> "getChunkDataOutputStream".equals(m.name)).findFirst().orElseThrow();
                for (AbstractInsnNode insn = getOut.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode call
                            && StorageFixLayout.REGION_FILE_VERSION.equals(call.owner)
                            && "wrap".equals(call.name)) {
                        getOut.instructions.insertBefore(call, new InsnNode(Opcodes.POP));
                        getOut.instructions.insertBefore(call, new MethodInsnNode(
                                Opcodes.INVOKESTATIC,
                                "java/io/OutputStream",
                                "nullOutputStream",
                                "()Ljava/io/OutputStream;",
                                false
                        ));
                        break;
                    }
                }
            }
            return node;
        }).isEmpty());

        // Conditional branch (flag ? nullOutputStream : new ChunkBuffer) jumping to wrap must fail preflight.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE.equals(name)) {
                MethodNode getOut = node.methods.stream()
                        .filter(m -> "getChunkDataOutputStream".equals(m.name)).findFirst().orElseThrow();
                AbstractInsnNode newChunkBuf = null;
                MethodInsnNode wrapCall = null;
                for (AbstractInsnNode insn = getOut.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof TypeInsnNode typeInsn
                            && typeInsn.getOpcode() == Opcodes.NEW
                            && StorageFixLayout.REGION_FILE_CHUNK_BUFFER.equals(typeInsn.desc)) {
                        newChunkBuf = typeInsn;
                    } else if (insn instanceof MethodInsnNode call
                            && StorageFixLayout.REGION_FILE_VERSION.equals(call.owner)
                            && "wrap".equals(call.name)) {
                        wrapCall = call;
                        break;
                    }
                }
                assertNotNull(newChunkBuf);
                assertNotNull(wrapCall);
                LabelNode rawBranch = new LabelNode();
                LabelNode wrapLabel = new LabelNode();
                getOut.instructions.insertBefore(newChunkBuf, new InsnNode(Opcodes.ICONST_0));
                getOut.instructions.insertBefore(newChunkBuf, new JumpInsnNode(Opcodes.IFEQ, rawBranch));
                getOut.instructions.insertBefore(newChunkBuf, new MethodInsnNode(
                        Opcodes.INVOKESTATIC,
                        "java/io/OutputStream",
                        "nullOutputStream",
                        "()Ljava/io/OutputStream;",
                        false
                ));
                getOut.instructions.insertBefore(newChunkBuf, new JumpInsnNode(Opcodes.GOTO, wrapLabel));
                getOut.instructions.insertBefore(newChunkBuf, rawBranch);
                getOut.instructions.insertBefore(wrapCall, wrapLabel);
            }
            return node;
        }).isEmpty());

        // Missing RegionFile$ChunkBuffer.close -> RegionFile.write call.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.REGION_FILE_CHUNK_BUFFER.equals(name)) {
                MethodNode close = node.methods.stream()
                        .filter(m -> "close".equals(m.name)).findFirst().orElseThrow();
                close.instructions.clear();
            }
            return node;
        }).isEmpty());
    }

    @Test
    void layoutPreflightRejectsMixedAliasesUninjectableScanChunkAndContainsFingerprintFailures() {
        Function<String, ClassNode> realLoader = StorageFixGateAndLayoutTest::loadClassNode;

        // L1a: runStore referencing PendingStore.result via mixed official ("result") and SRG ("f_63566_").
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode runStore = node.methods.stream()
                        .filter(m -> "runStore".equals(m.name)).findFirst().orElseThrow();
                int seen = 0;
                for (AbstractInsnNode insn = runStore.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof FieldInsnNode fi
                            && fi.getOpcode() == Opcodes.GETFIELD
                            && StorageFixLayout.IO_WORKER_PENDING_STORE.equals(fi.owner)
                            && "result".equals(fi.name)) {
                        seen++;
                        if (seen == 2) {
                            fi.name = "f_63566_";
                            break;
                        }
                    }
                }
                assertEquals(2, seen, "expected at least two PendingStore.result reads in runStore");
            }
            return node;
        }).isEmpty());

        // L1b: close referencing IOWorker.mailbox via mixed official ("mailbox") and SRG ("f_63517_").
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode close = node.methods.stream()
                        .filter(m -> "close".equals(m.name)).findFirst().orElseThrow();
                boolean mutated = false;
                for (AbstractInsnNode insn = close.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof FieldInsnNode fi
                            && fi.getOpcode() == Opcodes.GETFIELD
                            && StorageFixLayout.IO_WORKER.equals(fi.owner)
                            && "mailbox".equals(fi.name)) {
                        fi.name = "f_63517_";
                        mutated = true;
                        break;
                    }
                }
                assertTrue(mutated, "expected IOWorker.mailbox read in close");
            }
            return node;
        }).isEmpty());

        // L1c: duplicate official + SRG alias field declarations on IOWorker and IOWorker$PendingStore.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                node.fields.add(new FieldNode(
                        Opcodes.ACC_PRIVATE,
                        "f_63517_",
                        "Lnet/minecraft/util/thread/ProcessorMailbox;",
                        null,
                        null
                ));
            }
            return node;
        }).isEmpty());
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER_PENDING_STORE.equals(name)) {
                node.fields.add(new FieldNode(
                        Opcodes.ACC_PRIVATE,
                        "f_63566_",
                        "Ljava/util/concurrent/CompletableFuture;",
                        null,
                        null
                ));
            }
            return node;
        }).isEmpty());

        // L2a: native scanChunk with empty instruction list cannot satisfy @ModifyVariable(HEAD).
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode scanChunk = node.methods.stream()
                        .filter(m -> "scanChunk".equals(m.name)).findFirst().orElseThrow();
                scanChunk.access |= Opcodes.ACC_NATIVE;
                scanChunk.instructions.clear();
            }
            return node;
        }).isEmpty());

        // L2b: @MixinMerged + ACC_FINAL scanChunk is rejected by Mixin InjectionInfo.checkTarget.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode scanChunk = node.methods.stream()
                        .filter(m -> "scanChunk".equals(m.name)).findFirst().orElseThrow();
                scanChunk.access |= Opcodes.ACC_FINAL;
                scanChunk.invisibleAnnotations = List.of(
                        new AnnotationNode("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;"));
            }
            return node;
        }).isEmpty());

        // L3a: ASM MethodTooLargeException during fingerprint serialization skips cleanly with diagnostic.
        List<String> tooLargeProblems = assertDoesNotThrow(() -> StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode loadAsync = node.methods.stream()
                        .filter(m -> "loadAsync".equals(m.name)).findFirst().orElseThrow();
                AbstractInsnNode first = loadAsync.instructions.getFirst();
                for (int i = 0; i < 70_000; i++) {
                    loadAsync.instructions.insertBefore(first, new InsnNode(Opcodes.NOP));
                }
            }
            return node;
        }));
        assertFalse(tooLargeProblems.isEmpty());
        assertTrue(
                tooLargeProblems.stream().anyMatch(p -> p.contains("MethodTooLargeException")),
                () -> "Expected MethodTooLargeException diagnostic, got: " + tooLargeProblems
        );

        // L3b: fatal JVM errors (e.g. OutOfMemoryError) must propagate instead of being swallowed.
        assertThrows(
                OutOfMemoryError.class,
                () -> StorageFixLayout.ioWorkerProblems(name -> {
                    throw new OutOfMemoryError("synthetic");
                })
        );
    }

    @Test
    void sharedPluginDecisionDisablesOnlyAffectedGroupIndependently() {
        Function<String, ClassNode> realLoader = StorageFixGateAndLayoutTest::loadClassNode;
        Function<String, ClassNode> missingIoWorkerOnly = name ->
                StorageFixLayout.IO_WORKER.equals(name) ? null : realLoader.apply(name);
        Function<String, ClassNode> missingRegionFileOnly = name ->
                StorageFixLayout.REGION_FILE.equals(name) ? null : realLoader.apply(name);

        // Missing IOWorker disables isolation, invoker, and all 3 chunkio prefetch mixins,
        // while keeping all 3 region-abort mixins active.
        assertEquals(Boolean.FALSE, VHAcceleratorMixinPlugin.storageLayoutDecision(
                IO_WORKER_COPY,
                () -> StorageFixLayout.ioWorkerProblems(missingIoWorkerOnly).isEmpty(),
                () -> StorageFixLayout.regionAbortProblems(missingIoWorkerOnly).isEmpty()));
        assertEquals(Boolean.FALSE, VHAcceleratorMixinPlugin.storageLayoutDecision(
                REGION_WRITE_INVOKER,
                () -> StorageFixLayout.ioWorkerProblems(missingIoWorkerOnly).isEmpty(),
                () -> StorageFixLayout.regionAbortProblems(missingIoWorkerOnly).isEmpty()));
        assertEquals(Boolean.FALSE, VHAcceleratorMixinPlugin.storageLayoutDecision(
                CHUNK_MAP_ASYNC,
                () -> StorageFixLayout.ioWorkerProblems(missingIoWorkerOnly).isEmpty(),
                () -> StorageFixLayout.regionAbortProblems(missingIoWorkerOnly).isEmpty()));
        assertEquals(Boolean.FALSE, VHAcceleratorMixinPlugin.storageLayoutDecision(
                CHUNK_STORAGE_ACCESSOR,
                () -> StorageFixLayout.ioWorkerProblems(missingIoWorkerOnly).isEmpty(),
                () -> StorageFixLayout.regionAbortProblems(missingIoWorkerOnly).isEmpty()));
        assertEquals(Boolean.FALSE, VHAcceleratorMixinPlugin.storageLayoutDecision(
                IO_WORKER_INVOKER,
                () -> StorageFixLayout.ioWorkerProblems(missingIoWorkerOnly).isEmpty(),
                () -> StorageFixLayout.regionAbortProblems(missingIoWorkerOnly).isEmpty()));
        assertEquals(Boolean.TRUE, VHAcceleratorMixinPlugin.storageLayoutDecision(
                REGION_ABORT,
                () -> StorageFixLayout.ioWorkerProblems(missingIoWorkerOnly).isEmpty(),
                () -> StorageFixLayout.regionAbortProblems(missingIoWorkerOnly).isEmpty()));
        assertEquals(Boolean.TRUE, VHAcceleratorMixinPlugin.storageLayoutDecision(
                REGION_DISCARD,
                () -> StorageFixLayout.ioWorkerProblems(missingIoWorkerOnly).isEmpty(),
                () -> StorageFixLayout.regionAbortProblems(missingIoWorkerOnly).isEmpty()));
        assertEquals(Boolean.TRUE, VHAcceleratorMixinPlugin.storageLayoutDecision(
                REGION_BUFFER_ABORT,
                () -> StorageFixLayout.ioWorkerProblems(missingIoWorkerOnly).isEmpty(),
                () -> StorageFixLayout.regionAbortProblems(missingIoWorkerOnly).isEmpty()));

        // Missing RegionFile disables all 3 region-abort mixins while keeping IOWorker + chunkio active.
        assertEquals(Boolean.TRUE, VHAcceleratorMixinPlugin.storageLayoutDecision(
                IO_WORKER_COPY,
                () -> StorageFixLayout.ioWorkerProblems(missingRegionFileOnly).isEmpty(),
                () -> StorageFixLayout.regionAbortProblems(missingRegionFileOnly).isEmpty()));
        assertEquals(Boolean.TRUE, VHAcceleratorMixinPlugin.storageLayoutDecision(
                CHUNK_MAP_ASYNC,
                () -> StorageFixLayout.ioWorkerProblems(missingRegionFileOnly).isEmpty(),
                () -> StorageFixLayout.regionAbortProblems(missingRegionFileOnly).isEmpty()));
        assertEquals(Boolean.FALSE, VHAcceleratorMixinPlugin.storageLayoutDecision(
                REGION_ABORT,
                () -> StorageFixLayout.ioWorkerProblems(missingRegionFileOnly).isEmpty(),
                () -> StorageFixLayout.regionAbortProblems(missingRegionFileOnly).isEmpty()));
        assertEquals(Boolean.FALSE, VHAcceleratorMixinPlugin.storageLayoutDecision(
                REGION_DISCARD,
                () -> StorageFixLayout.ioWorkerProblems(missingRegionFileOnly).isEmpty(),
                () -> StorageFixLayout.regionAbortProblems(missingRegionFileOnly).isEmpty()));
        assertEquals(Boolean.FALSE, VHAcceleratorMixinPlugin.storageLayoutDecision(
                REGION_BUFFER_ABORT,
                () -> StorageFixLayout.ioWorkerProblems(missingRegionFileOnly).isEmpty(),
                () -> StorageFixLayout.regionAbortProblems(missingRegionFileOnly).isEmpty()));

        // Unrelated mixins return null (not gated by storage preflight).
        assertNull(VHAcceleratorMixinPlugin.storageLayoutDecision(
                "dev.hoyin1600p.vhaccelerator.mixin.fix.ReloadBarrierRaceMixin",
                () -> false,
                () -> false));
    }

    @Test
    void ioWorkerCloseInjectsStrictlyAfterMailboxCloseAndRunStoreRedirectsWrite() {
        ClassNode mixin = loadClassNode(IO_WORKER_COPY.replace('.', '/'));
        assertNotNull(mixin);

        MethodNode closeHandler = mixin.methods.stream()
                .filter(m -> "vhaccelerator$releaseDeferredWaitersOnClose".equals(m.name))
                .findFirst().orElseThrow();
        AnnotationNode inject = findAnnotation(closeHandler, "Lorg/spongepowered/asm/mixin/injection/Inject;");
        assertNotNull(inject, "close release handler must carry @Inject");
        assertEquals(List.of("close()V"), annotationValue(inject, "method"));
        assertEquals(1, annotationValue(inject, "require"));
        @SuppressWarnings("unchecked")
        List<AnnotationNode> ats = (List<AnnotationNode>) annotationValue(inject, "at");
        assertNotNull(ats);
        assertEquals(1, ats.size());
        AnnotationNode at = ats.get(0);
        assertEquals("INVOKE", annotationValue(at, "value"));
        assertEquals("Lnet/minecraft/util/thread/ProcessorMailbox;close()V", annotationValue(at, "target"));
        String[] shift = (String[]) annotationValue(at, "shift");
        assertNotNull(shift, "close @Inject must specify shift = AFTER");
        assertArrayEquals(new String[] {"Lorg/spongepowered/asm/mixin/injection/At$Shift;", "AFTER"}, shift);

        MethodNode storeHandler = mixin.methods.stream()
                .filter(m -> "vhaccelerator$writeWithReleaseSignal".equals(m.name))
                .findFirst().orElseThrow();
        AnnotationNode redirect = findAnnotation(storeHandler, "Lorg/spongepowered/asm/mixin/injection/Redirect;");
        assertNotNull(redirect, "runStore writer handler must carry @Redirect");
        assertEquals(
                List.of("runStore(Lnet/minecraft/world/level/ChunkPos;"
                        + "Lnet/minecraft/world/level/chunk/storage/IOWorker$PendingStore;)V"),
                annotationValue(redirect, "method")
        );
        assertEquals(1, annotationValue(redirect, "require"));
        AnnotationNode redirectAt = (AnnotationNode) annotationValue(redirect, "at");
        assertNotNull(redirectAt);
        assertEquals("INVOKE", annotationValue(redirectAt, "value"));
        assertEquals(
                "Lnet/minecraft/world/level/chunk/storage/RegionFileStorage;write("
                        + "Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/nbt/CompoundTag;)V",
                annotationValue(redirectAt, "target")
        );
    }

    private static AnnotationNode findAnnotation(MethodNode method, String desc) {
        if (method.visibleAnnotations != null) {
            for (AnnotationNode annotation : method.visibleAnnotations) {
                if (desc.equals(annotation.desc)) {
                    return annotation;
                }
            }
        }
        if (method.invisibleAnnotations != null) {
            for (AnnotationNode annotation : method.invisibleAnnotations) {
                if (desc.equals(annotation.desc)) {
                    return annotation;
                }
            }
        }
        return null;
    }

    private static Object annotationValue(AnnotationNode annotation, String key) {
        if (annotation.values == null) {
            return null;
        }
        for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
            if (key.equals(annotation.values.get(i))) {
                return annotation.values.get(i + 1);
            }
        }
        return null;
    }

    private static void assertValidBytecode(String owner, MethodNode method) {
        assertDoesNotThrow(
                () -> new Analyzer<>(new BasicVerifier()).analyze(owner, method),
                () -> "Mutated fixture must be valid JVM bytecode: " + owner + "." + method.name
        );
    }

    private static void rewriteIndyHandles(ClassNode node, String owner, String from, String to) {
        for (MethodNode m : node.methods) {
            if (m.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof org.objectweb.asm.tree.InvokeDynamicInsnNode indy && indy.bsmArgs != null) {
                    for (int i = 0; i < indy.bsmArgs.length; i++) {
                        if (indy.bsmArgs[i] instanceof org.objectweb.asm.Handle h
                                && owner.equals(h.getOwner())
                                && from.equals(h.getName())) {
                            indy.bsmArgs[i] = new org.objectweb.asm.Handle(
                                    h.getTag(), h.getOwner(), to, h.getDesc(), h.isInterface());
                        }
                    }
                }
            }
        }
    }

    private static void rewriteFieldReads(ClassNode node, String owner, String from, String to) {
        for (MethodNode m : node.methods) {
            if (m.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof FieldInsnNode fi && owner.equals(fi.owner) && from.equals(fi.name)) {
                    fi.name = to;
                }
            }
        }
    }

    private static void renameField(ClassNode node, String from, String to) {
        for (FieldNode f : node.fields) {
            if (from.equals(f.name)) {
                f.name = to;
            }
        }
        for (MethodNode m : node.methods) {
            if (m.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof FieldInsnNode fi && node.name.equals(fi.owner) && from.equals(fi.name)) {
                    fi.name = to;
                }
            }
        }
    }

    private static void renameMethod(ClassNode node, String from, String to) {
        for (MethodNode m : node.methods) {
            if (from.equals(m.name)) {
                m.name = to;
            }
        }
    }

    private static void rewriteCalls(ClassNode node, String owner, String from, String to) {
        for (MethodNode m : node.methods) {
            if (m.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode mi && owner.equals(mi.owner) && from.equals(mi.name)) {
                    mi.name = to;
                }
            }
        }
    }

    private static ClassNode loadClassNode(String internalName) {
        try (InputStream in = StorageFixGateAndLayoutTest.class.getClassLoader()
                .getResourceAsStream(internalName + ".class")) {
            if (in == null) {
                return null;
            }
            ClassNode node = new ClassNode();
            new ClassReader(in.readAllBytes()).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        } catch (IOException e) {
            throw new AssertionError("Failed reading class " + internalName, e);
        }
    }

    private static GateInputs gateInputs() {
        return new GateInputs() {
            @Override
            public boolean vhaOwns(BackportFeature feature) {
                return false;
            }

            @Override
            public boolean modernFixDynamicResourcesEnabled() {
                return false;
            }

            @Override
            public boolean modernFixOptionEnabled(String optionKey) {
                return false;
            }

            @Override
            public boolean debugEnabled() {
                return false;
            }

            @Override
            public void modernFixBakeDecision(boolean dynamicResources) {
            }

            @Override
            public void ctmMixinApplied() {
            }

            @Override
            public void buildScapeInteropApplied() {
            }

            @Override
            public boolean startupAdapterSupported(String mixinClassName) {
                return false;
            }
        };
    }
}
