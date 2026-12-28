package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.*;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import dev.hoyin1600p.vhaccelerator.storagefix.StorageFixLayout;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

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
    void layoutPreflightAcceptsRealForgeClassesAndRejectsAlteredShapes() {
        Function<String, ClassNode> realLoader = StorageFixGateAndLayoutTest::loadClassNode;
        assertEquals(List.of(), StorageFixLayout.ioWorkerProblems(realLoader));
        assertEquals(List.of(), StorageFixLayout.regionAbortProblems(realLoader));

        // Missing submitTask inside IOWorker.loadAsync must fail closed.
        assertFalse(StorageFixLayout.ioWorkerProblems(name -> {
            if (!StorageFixLayout.IO_WORKER.equals(name)) {
                return null;
            }
            ClassNode node = new ClassNode();
            node.name = name;
            node.fields.add(new org.objectweb.asm.tree.FieldNode(
                    Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL,
                    "pendingWrites",
                    "Ljava/util/Map;",
                    null,
                    null
            ));
            MethodNode loadAsync = new MethodNode(
                    Opcodes.ACC_PROTECTED,
                    "loadAsync",
                    "(Lnet/minecraft/world/level/ChunkPos;)Ljava/util/concurrent/CompletableFuture;",
                    null,
                    null
            );
            node.methods.add(loadAsync);
            return node;
        }).isEmpty());

        // Missing RegionFile.write must fail closed for the paired abort guard.
        assertFalse(StorageFixLayout.regionAbortProblems(name -> {
            if (StorageFixLayout.REGION_FILE.equals(name)) {
                ClassNode empty = new ClassNode();
                empty.name = name;
                return empty;
            }
            return realLoader.apply(name);
        }).isEmpty());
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
