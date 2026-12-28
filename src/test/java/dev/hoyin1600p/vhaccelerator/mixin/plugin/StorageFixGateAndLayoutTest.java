package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.*;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import dev.hoyin1600p.vhaccelerator.mixin.VHAcceleratorMixinPlugin;
import dev.hoyin1600p.vhaccelerator.storagefix.StorageFixLayout;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;

class StorageFixGateAndLayoutTest {
    private static final String IO_WORKER_COPY =
            "dev.hoyin1600p.vhaccelerator.mixin.fix.storage.IOWorkerPendingWriteCopyMixin";
    private static final String REGION_ABORT =
            "dev.hoyin1600p.vhaccelerator.mixin.fix.storage.RegionFileStorageAbortMixin";
    private static final String REGION_DISCARD =
            "dev.hoyin1600p.vhaccelerator.mixin.fix.storage.RegionFileDiscardWriteMixin";
    private static final String CHUNK_MAP_ASYNC =
            "dev.hoyin1600p.vhaccelerator.mixin.chunkio.ChunkMapAsyncReadMixin";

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
            assertTrue(rules.shouldApply(REGION_ABORT));
            assertTrue(rules.shouldApply(REGION_DISCARD));
            assertFalse(rules.shouldApply(CHUNK_MAP_ASYNC));

            GateFactsBuilder on = new GateFactsBuilder();
            on.physicalClient = client;
            on.modListKnown = true;
            on.modDiscoveryFailed = false;
            on.commonMasterEnabled = true;
            on.asyncChunkDiskReads = true;

            MixinGateRules onRules = new MixinGateRules(on.build(), gateInputs());
            assertTrue(onRules.shouldApply(IO_WORKER_COPY));
            assertTrue(onRules.shouldApply(REGION_ABORT));
            assertTrue(onRules.shouldApply(REGION_DISCARD));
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
                rewriteCalls(node, StorageFixLayout.IO_WORKER, "submitTask", "m_63545_");
            } else if (StorageFixLayout.REGION_FILE_STORAGE.equals(name)) {
                renameMethod(node, "write", "m_63708_");
                rewriteCalls(node, StorageFixLayout.REGION_FILE, "getChunkDataOutputStream", "m_63678_");
                rewriteCalls(node, StorageFixLayout.NBT_IO, "write", "m_128941_");
            } else if (StorageFixLayout.REGION_FILE.equals(name)) {
                renameMethod(node, "write", "m_63654_");
                renameMethod(node, "getChunkDataOutputStream", "m_63678_");
            } else if (StorageFixLayout.REGION_FILE_CHUNK_BUFFER.equals(name)) {
                rewriteCalls(node, StorageFixLayout.REGION_FILE, "write", "m_63654_");
            }
            return node;
        };
        assertEquals(List.of(), StorageFixLayout.ioWorkerProblems(srgLoader));
        assertEquals(List.of(), StorageFixLayout.regionAbortProblems(srgLoader));
    }

    @Test
    void layoutPreflightRejectsIncompatibleShapesAndNullClasses() {
        Function<String, ClassNode> realLoader = StorageFixGateAndLayoutTest::loadClassNode;

        // Null class nodes.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> null).isEmpty());
        assertFalse(StorageFixLayout.regionAbortProblems(name -> null).isEmpty());

        // Missing pendingWrites field.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                node.fields.removeIf(f -> "pendingWrites".equals(f.name));
            }
            return node;
        }).isEmpty());

        // Wrong static modifier on pendingWrites.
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

        // Missing scanChunk method.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                node.methods.removeIf(m -> "scanChunk".equals(m.name));
            }
            return node;
        }).isEmpty());

        // Missing submitTask call inside loadAsync.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            ClassNode node = realLoader.apply(name);
            if (StorageFixLayout.IO_WORKER.equals(name)) {
                MethodNode loadAsync = node.methods.stream()
                        .filter(m -> "loadAsync".equals(m.name)).findFirst().orElseThrow();
                loadAsync.instructions.clear();
            }
            return node;
        }).isEmpty());

        // Only 1 DataOutputStream.close() call in RegionFileStorage.write.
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

        // Try-catch covering NbtIo.write catches only IOException instead of catch-all (null type).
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

        // Missing RegionFile.write(ChunkPos, ByteBuffer).
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            if (StorageFixLayout.REGION_FILE.equals(name)) {
                ClassNode empty = new ClassNode();
                empty.name = name;
                return empty;
            }
            return realLoader.apply(name);
        }).isEmpty());
    }

    @Test
    void pluginSkipsAsyncPrefetchWhenIoWorkerPreflightFails() throws Exception {
        VHAcceleratorMixinPlugin plugin = new VHAcceleratorMixinPlugin();
        Method helper = VHAcceleratorMixinPlugin.class.getDeclaredMethod(
                "shouldApplyStorageFixForTest",
                String.class,
                Function.class
        );
        helper.setAccessible(true);
        Function<String, ClassNode> missingWorker = name -> null;
        assertFalse((Boolean) helper.invoke(plugin, IO_WORKER_COPY, missingWorker));
        assertFalse((Boolean) helper.invoke(plugin, CHUNK_MAP_ASYNC, missingWorker));
        assertFalse((Boolean) helper.invoke(plugin, REGION_ABORT, missingWorker));
        assertFalse((Boolean) helper.invoke(plugin, REGION_DISCARD, missingWorker));

        Function<String, ClassNode> realLoader = StorageFixGateAndLayoutTest::loadClassNode;
        assertTrue((Boolean) helper.invoke(plugin, IO_WORKER_COPY, realLoader));
        assertTrue((Boolean) helper.invoke(plugin, CHUNK_MAP_ASYNC, realLoader));
        assertTrue((Boolean) helper.invoke(plugin, REGION_ABORT, realLoader));
        assertTrue((Boolean) helper.invoke(plugin, REGION_DISCARD, realLoader));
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
