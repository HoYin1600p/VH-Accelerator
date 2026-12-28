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
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.VarInsnNode;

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
                renameField(node, "pendingWrites", "f_63519_");
                renameMethod(node, "loadAsync", "m_156587_");
                renameMethod(node, "submitTask", "m_63545_");
                renameMethod(node, "scanChunk", "m_196358_");
                renameMethod(node, "runStore", "m_63535_");
                rewriteCalls(node, StorageFixLayout.IO_WORKER, "submitTask", "m_63545_");
                rewriteCalls(node, StorageFixLayout.REGION_FILE_STORAGE, "write", "m_63708_");
            } else if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                renameMethod(node, "write", "m_63708_");
                rewriteCalls(node, StorageFixLayout.REGION_FILE, "getChunkDataOutputStream", "m_63678_");
                rewriteCalls(node, StorageFixLayout.NBT_IO, "write", "m_128941_");
            } else if (StorageFixLayout.REGION_FILE.equals(name)) {
                renameMethod(node, "write", "m_63654_");
                renameMethod(node, "getChunkDataOutputStream", "m_63678_");
                rewriteCalls(node, StorageFixLayout.REGION_FILE_VERSION, "wrap", "m_63762_");
            } else if (StorageFixLayout.REGION_FILE_CHUNK_BUFFER.equals(name)) {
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
