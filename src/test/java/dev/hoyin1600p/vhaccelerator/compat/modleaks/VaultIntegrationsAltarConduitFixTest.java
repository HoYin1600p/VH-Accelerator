package dev.hoyin1600p.vhaccelerator.compat.modleaks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.compat.MixinTargetPreflight;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

final class VaultIntegrationsAltarConduitFixTest {
    public interface FakeManagedGridNodeApi {
        void destroy();

        Object getNode();
    }

    private static final class FakeAeNode implements FakeManagedGridNodeApi {
        Object liveGridNode = new Object();
        int destroyCalls;
        boolean throwOnDestroy;
        boolean throwOnGetNode;

        @Override
        public void destroy() {
            destroyCalls++;
            if (throwOnDestroy) {
                throw new IllegalStateException("simulated destroy failure");
            }
            liveGridNode = null;
        }

        @Override
        public Object getNode() {
            if (throwOnGetNode) {
                throw new IllegalStateException("simulated getNode failure");
            }
            return liveGridNode;
        }
    }

    private static final class MissingDestroyAeNode {
    }

    private static final class FakeAltarConduitBlockEntity {
        boolean removed;
        Object aeController;

        public Optional<Object> getAEController() {
            return Optional.ofNullable(aeController);
        }
    }

    private static final class FakeOtherBlockEntity {
    }

    private static class FakeNetworkNodeBase {
        protected Object level;
        protected Object pos;
    }

    private static final class FakeAltarConduitNode extends FakeNetworkNodeBase {
        private FakeAltarConduitBlockEntity altarConduit;
        private Object aeNode;
        private Object aeConnection;
        int setupAeCalls;
        boolean throwInSetupAe;

        @SuppressWarnings("unused")
        private void setupAE(Object lvl, Object position) {
            setupAeCalls++;
            if (throwInSetupAe) {
                throw new IllegalStateException("simulated setupAE failure");
            }
            this.aeNode = new FakeAeNode();
        }
    }

    private static final class FakeLevelBridge implements VaultIntegrationsAltarConduitFix.LevelBridge {
        boolean serverLevel = true;
        boolean serverThread = true;
        boolean clientSide = false;
        boolean loaded = true;
        Object blockEntity;
        int removeNodeCalls;
        Object lastRemovedPos;

        @Override
        public boolean isServerLevel(Object level) {
            return serverLevel && level != null;
        }

        @Override
        public boolean isServerThread(Object level) {
            return serverThread;
        }

        @Override
        public boolean isClientSide(Object level) {
            return clientSide || level == null;
        }

        @Override
        public boolean isLoaded(Object level, Object pos) {
            return loaded && level != null && pos != null;
        }

        @Override
        public Object getBlockEntity(Object level, Object pos) {
            return blockEntity;
        }

        @Override
        public boolean isRemoved(Object be) {
            if (be instanceof FakeAltarConduitBlockEntity conduit) {
                return conduit.removed;
            }
            return false;
        }

        @Override
        public void removeNetworkNode(Object conduitNode, Object level, Object pos) {
            removeNodeCalls++;
            lastRemovedPos = pos;
        }
    }

    @BeforeEach
    void reset() {
        ModLeakFixMetrics.resetForTest();
        VaultIntegrationsAltarConduitFix.resetForTest();
    }

    @Test
    void destroyAeNodeIsIdempotentAndClearsConnectionAndIncrementsMetrics() {
        FakeAltarConduitNode node = new FakeAltarConduitNode();
        FakeAeNode ae = new FakeAeNode();
        node.aeNode = ae;
        node.aeConnection = new Object();

        assertTrue(VaultIntegrationsAltarConduitFix.destroyAeNode(node));
        assertEquals(1, ae.destroyCalls);
        assertNull(node.aeNode);
        assertNull(node.aeConnection);
        assertEquals(1L, ModLeakFixMetrics.vaultIntegrationsAltarConduitGridsDestroyed());

        // Second call is an idempotent no-op.
        assertFalse(VaultIntegrationsAltarConduitFix.destroyAeNode(node));
        assertEquals(1, ae.destroyCalls);
        assertEquals(1L, ModLeakFixMetrics.vaultIntegrationsAltarConduitGridsDestroyed());
    }

    @Test
    void destroyAeNodeSkipsMetricWhenAlreadyDestroyedOrWhenDestroyFailsOrMissing() {
        // Post-disconnect() path: AltarConduitNode.disconnect() already called aeNode.destroy(),
        // leaving ManagedGridNode.getNode() == null while AltarConduitNode.aeNode is still non-null.
        FakeAltarConduitNode node = new FakeAltarConduitNode();
        FakeAeNode alreadyDestroyed = new FakeAeNode();
        alreadyDestroyed.destroy();
        assertEquals(1, alreadyDestroyed.destroyCalls);
        assertNull(alreadyDestroyed.getNode());
        node.aeNode = alreadyDestroyed;
        node.aeConnection = new Object();

        assertFalse(VaultIntegrationsAltarConduitFix.destroyAeNode(node));
        assertNull(node.aeNode);
        assertNull(node.aeConnection);
        assertEquals(1, alreadyDestroyed.destroyCalls, "must not re-invoke destroy on already-destroyed node");
        assertEquals(0L, ModLeakFixMetrics.vaultIntegrationsAltarConduitGridsDestroyed(),
                "normal disconnect() block break must not inflate leak metrics");

        // destroy() throws -> still clears fields, must not increment metrics.
        FakeAeNode throwing = new FakeAeNode();
        throwing.throwOnDestroy = true;
        node.aeNode = throwing;
        node.aeConnection = new Object();
        assertFalse(VaultIntegrationsAltarConduitFix.destroyAeNode(node));
        assertNull(node.aeNode);
        assertNull(node.aeConnection);
        assertEquals(0L, ModLeakFixMetrics.vaultIntegrationsAltarConduitGridsDestroyed());

        // getNode() throws -> destroy() MUST still be attempted, fields cleared in finally, no false metric.
        FakeAeNode throwingGetNode = new FakeAeNode();
        throwingGetNode.throwOnGetNode = true;
        node.aeNode = throwingGetNode;
        node.aeConnection = new Object();
        assertFalse(VaultIntegrationsAltarConduitFix.destroyAeNode(node));
        assertEquals(1, throwingGetNode.destroyCalls, "destroy() must still be attempted when getNode() throws");
        assertNull(throwingGetNode.liveGridNode, "live AE node must be destroyed even when getNode() throws");
        assertNull(node.aeNode);
        assertNull(node.aeConnection);
        assertEquals(0L, ModLeakFixMetrics.vaultIntegrationsAltarConduitGridsDestroyed());

        // Missing destroy() method -> still clears fields, must not increment metrics.
        node.aeNode = new MissingDestroyAeNode();
        node.aeConnection = new Object();
        assertFalse(VaultIntegrationsAltarConduitFix.destroyAeNode(node));
        assertNull(node.aeNode);
        assertNull(node.aeConnection);
        assertEquals(0L, ModLeakFixMetrics.vaultIntegrationsAltarConduitGridsDestroyed());
    }

    @Test
    void blockBreakDisconnectOrderRemovesNodeOnceAndLeavesMetricsAtZero() {
        FakeAltarConduitNode node = new FakeAltarConduitNode();
        node.level = "serverLevel";
        node.pos = "pos-break";
        FakeAltarConduitBlockEntity be = new FakeAltarConduitBlockEntity();
        FakeAeNode ae = new FakeAeNode();
        node.aeNode = ae;
        node.aeConnection = new Object();
        FakeLevelBridge bridge = new FakeLevelBridge();
        bridge.blockEntity = be;

        // 1. Stock disconnect() destroys aeNode first (leaving aeNode non-null while getNode() == null).
        ae.destroy();
        // 2. Stock disconnect() -> RS invalidate -> onDisconnected(net): HEAD clears fields, AFTER skips removeNode.
        assertFalse(VaultIntegrationsAltarConduitFix.destroyAeNode(node));
        assertTrue(VaultIntegrationsAltarConduitFix.shouldSkipRemoveNodeOnDisconnect(node, bridge));
        // 3. Stock disconnect() calls onDisconnected(null): HEAD is no-op, AFTER skips removeNode.
        assertFalse(VaultIntegrationsAltarConduitFix.destroyAeNode(node));
        assertTrue(VaultIntegrationsAltarConduitFix.shouldSkipRemoveNodeOnDisconnect(node, bridge));
        // 4. Stock disconnect() unconditionally calls NetworkNodeManager.removeNode(pos) directly.
        bridge.removeNetworkNode(node, node.level, node.pos);
        // 5. disconnect() TAIL hook runs.
        assertFalse(VaultIntegrationsAltarConduitFix.destroyAeNode(node));

        assertEquals(1, ae.destroyCalls);
        assertEquals(1, bridge.removeNodeCalls);
        assertNull(node.aeNode);
        assertNull(node.aeConnection);
        assertEquals(0L, ModLeakFixMetrics.vaultIntegrationsAltarConduitGridsDestroyed());
    }

    @Test
    void shouldCancelSetupAeDestroysPriorNodeAndSkipsRsOrUnboundConduits() {
        FakeAltarConduitNode node = new FakeAltarConduitNode();
        FakeAeNode prior = new FakeAeNode();
        node.aeNode = prior;
        node.aeConnection = new Object();

        FakeAltarConduitBlockEntity rsOrUnboundBe = new FakeAltarConduitBlockEntity();
        rsOrUnboundBe.aeController = null;
        FakeLevelBridge bridge = new FakeLevelBridge();
        bridge.blockEntity = rsOrUnboundBe;

        // RS-linked / unbound conduit: destroys any stale node first and cancels setupAE.
        assertTrue(VaultIntegrationsAltarConduitFix.shouldCancelSetupAE(node, "level", "pos", bridge));
        assertEquals(1, prior.destroyCalls);
        assertNull(node.aeNode);
        assertNull(node.aeConnection);
        assertEquals(1L, ModLeakFixMetrics.vaultIntegrationsAltarConduitGridsDestroyed());

        // Client side or unloaded chunk also cancels setupAE.
        bridge.clientSide = true;
        assertTrue(VaultIntegrationsAltarConduitFix.shouldCancelSetupAE(node, "level", "pos", bridge));
        bridge.clientSide = false;
        bridge.loaded = false;
        assertTrue(VaultIntegrationsAltarConduitFix.shouldCancelSetupAE(node, "level", "pos", bridge));

        // AE2-linked live conduit allows setupAE (and destroys any stale node before allowing).
        bridge.loaded = true;
        rsOrUnboundBe.aeController = new Object();
        FakeAeNode stale = new FakeAeNode();
        node.aeNode = stale;
        assertFalse(VaultIntegrationsAltarConduitFix.shouldCancelSetupAE(node, "level", "pos", bridge));
        assertEquals(1, stale.destroyCalls);
        assertNull(node.aeNode);
        assertEquals(2L, ModLeakFixMetrics.vaultIntegrationsAltarConduitGridsDestroyed());

        // Removed or foreign block entity cancels setupAE.
        rsOrUnboundBe.removed = true;
        assertTrue(VaultIntegrationsAltarConduitFix.shouldCancelSetupAE(node, "level", "pos", bridge));
        bridge.blockEntity = new FakeOtherBlockEntity();
        assertTrue(VaultIntegrationsAltarConduitFix.shouldCancelSetupAE(node, "level", "pos", bridge));
    }

    @Test
    void shouldCancelSetupAeFallsBackToAltarConduitFieldWhenBlockEntityNotYetIndexed() {
        FakeAltarConduitNode node = new FakeAltarConduitNode();
        FakeAltarConduitBlockEntity be = new FakeAltarConduitBlockEntity();
        be.aeController = new Object();
        node.altarConduit = be;

        FakeLevelBridge bridge = new FakeLevelBridge();
        bridge.blockEntity = null;

        assertFalse(VaultIntegrationsAltarConduitFix.shouldCancelSetupAE(node, "level", "pos", bridge));
        be.removed = true;
        assertTrue(VaultIntegrationsAltarConduitFix.shouldCancelSetupAE(node, "level", "pos", bridge));
    }

    @Test
    void ensureAeNodeForUpdateLazilyCreatesNodeForLiveAe2ConduitOnly() {
        FakeAltarConduitNode node = new FakeAltarConduitNode();
        node.level = "serverLevel";
        node.pos = "pos";

        FakeAltarConduitBlockEntity be = new FakeAltarConduitBlockEntity();
        FakeLevelBridge bridge = new FakeLevelBridge();
        bridge.blockEntity = be;

        // No AE2 controller -> does not invoke setupAE.
        VaultIntegrationsAltarConduitFix.ensureAeNodeForUpdate(node, bridge);
        assertEquals(0, node.setupAeCalls);
        assertNull(node.aeNode);

        // AE2 controller present + aeNode == null -> lazily invokes setupAE.
        be.aeController = new Object();
        VaultIntegrationsAltarConduitFix.ensureAeNodeForUpdate(node, bridge);
        assertEquals(1, node.setupAeCalls);
        assertNotNull(node.aeNode);

        // Already has aeNode -> no-op.
        Object existing = node.aeNode;
        VaultIntegrationsAltarConduitFix.ensureAeNodeForUpdate(node, bridge);
        assertEquals(1, node.setupAeCalls);
        assertSame(existing, node.aeNode);
    }

    @Test
    void ensureAeNodeForUpdateBacksOffAfterSetupAeFailureAndRecoversAfterCooldown() {
        FakeAltarConduitNode node = new FakeAltarConduitNode();
        node.level = "serverLevel";
        node.pos = "pos";
        node.throwInSetupAe = true;

        FakeAltarConduitBlockEntity be = new FakeAltarConduitBlockEntity();
        be.aeController = new Object();
        FakeLevelBridge bridge = new FakeLevelBridge();
        bridge.blockEntity = be;

        // First call throws -> enters 5s backoff window.
        long startNanos = 1_000_000_000L;
        VaultIntegrationsAltarConduitFix.ensureAeNodeForUpdate(node, bridge, startNanos);
        assertEquals(1, node.setupAeCalls);
        assertNull(node.aeNode);

        // Immediate subsequent ticks inside the 5s window do not spin setupAE.
        VaultIntegrationsAltarConduitFix.ensureAeNodeForUpdate(node, bridge, startNanos + 50_000_000L);
        VaultIntegrationsAltarConduitFix.ensureAeNodeForUpdate(
                node, bridge, startNanos + VaultIntegrationsAltarConduitFix.SETUP_AE_FAILURE_BACKOFF_NANOS - 1L);
        assertEquals(1, node.setupAeCalls);

        // Once the 5s window elapses and error clears, setupAE succeeds cleanly and clears backoff.
        node.throwInSetupAe = false;
        VaultIntegrationsAltarConduitFix.ensureAeNodeForUpdate(
                node, bridge, startNanos + VaultIntegrationsAltarConduitFix.SETUP_AE_FAILURE_BACKOFF_NANOS);
        assertEquals(2, node.setupAeCalls);
        assertNotNull(node.aeNode);
    }

    @Test
    void shouldSkipRemoveNodeOnDisconnectSkipsOnlyForLoadedLiveConduit() {
        FakeAltarConduitNode node = new FakeAltarConduitNode();
        node.level = "serverLevel";
        node.pos = "pos";

        FakeAltarConduitBlockEntity be = new FakeAltarConduitBlockEntity();
        FakeLevelBridge bridge = new FakeLevelBridge();
        bridge.blockEntity = be;

        assertTrue(VaultIntegrationsAltarConduitFix.shouldSkipRemoveNodeOnDisconnect(node, bridge));

        be.removed = true;
        assertFalse(VaultIntegrationsAltarConduitFix.shouldSkipRemoveNodeOnDisconnect(node, bridge));

        be.removed = false;
        bridge.loaded = false;
        assertFalse(VaultIntegrationsAltarConduitFix.shouldSkipRemoveNodeOnDisconnect(node, bridge));

        bridge.loaded = true;
        bridge.blockEntity = new FakeOtherBlockEntity();
        assertFalse(VaultIntegrationsAltarConduitFix.shouldSkipRemoveNodeOnDisconnect(node, bridge));
    }

    @Test
    void handleUnloadedOrOrphanUpdateCleansUpOnUnloadAndRemovesOrphans() {
        FakeAltarConduitNode node = new FakeAltarConduitNode();
        node.level = "serverLevel";
        node.pos = "pos-42";
        FakeAltarConduitBlockEntity be = new FakeAltarConduitBlockEntity();
        node.altarConduit = be;
        FakeAeNode ae = new FakeAeNode();
        node.aeNode = ae;
        node.aeConnection = new Object();

        FakeLevelBridge bridge = new FakeLevelBridge();
        bridge.blockEntity = be;

        // Live, loaded conduit proceeds normally.
        assertFalse(VaultIntegrationsAltarConduitFix.handleUnloadedOrOrphanUpdate(node, bridge));
        assertEquals(0, ae.destroyCalls);
        assertSame(be, node.altarConduit);
        assertEquals(0, bridge.removeNodeCalls);

        // Chunk unload destroys aeNode, clears altarConduit, cancels update, and keeps RS node registered.
        bridge.loaded = false;
        assertTrue(VaultIntegrationsAltarConduitFix.handleUnloadedOrOrphanUpdate(node, bridge));
        assertEquals(1, ae.destroyCalls);
        assertNull(node.aeNode);
        assertNull(node.aeConnection);
        assertNull(node.altarConduit);
        assertEquals(0, bridge.removeNodeCalls);

        // Off-thread update must not misclassify a live conduit (getBlockEntity returns null off-thread in 1.18.2).
        bridge.loaded = true;
        bridge.serverThread = false;
        bridge.blockEntity = null;
        FakeAeNode offThreadAe = new FakeAeNode();
        node.aeNode = offThreadAe;
        node.altarConduit = be;
        assertFalse(VaultIntegrationsAltarConduitFix.handleUnloadedOrOrphanUpdate(node, bridge));
        assertEquals(0, offThreadAe.destroyCalls);
        assertSame(offThreadAe, node.aeNode);
        assertEquals(0, bridge.removeNodeCalls);

        // Loaded chunk on server thread with missing/removed BE destroys aeNode, clears altarConduit, removes RS node.
        bridge.serverThread = true;
        bridge.loaded = true;
        bridge.blockEntity = null;
        FakeAeNode orphanAe = new FakeAeNode();
        node.aeNode = orphanAe;
        node.altarConduit = be;
        assertTrue(VaultIntegrationsAltarConduitFix.handleUnloadedOrOrphanUpdate(node, bridge));
        assertEquals(1, orphanAe.destroyCalls);
        assertNull(node.aeNode);
        assertNull(node.altarConduit);
        assertEquals(1, bridge.removeNodeCalls);
        assertEquals("pos-42", bridge.lastRemovedPos);
    }

    @Test
    void asmPreflightAcceptsVulnerableShapeAndSkipsParadise1024AndMissingFields() {
        Map<String, ClassNode> valid = validFixtureClasses();
        MixinTargetPreflight.ClassLookup lookup = valid::get;
        assertEquals(List.of(), VaultIntegrationsAltarConduitLayouts.problems(lookup));

        // 1.0.19-paradise style: AltarConduitNode extends java/lang/Object instead of RS NetworkNode.
        Map<String, ClassNode> paradise = validFixtureClasses();
        paradise.get(VaultIntegrationsAltarConduitLayouts.ALTAR_CONDUIT_NODE).superName = "java/lang/Object";
        List<String> paradiseProblems = VaultIntegrationsAltarConduitLayouts.problems(paradise::get);
        assertFalse(paradiseProblems.isEmpty());
        assertTrue(paradiseProblems.get(0).contains("does not extend"));

        // 1.0.24+ style: AltarConduitNode class deleted.
        Map<String, ClassNode> v1024 = validFixtureClasses();
        v1024.remove(VaultIntegrationsAltarConduitLayouts.ALTAR_CONDUIT_NODE);
        List<String> v1024Problems = VaultIntegrationsAltarConduitLayouts.problems(v1024::get);
        assertFalse(v1024Problems.isEmpty());
        assertTrue(v1024Problems.get(0).contains("missing target class"));

        // Missing aeNode field.
        Map<String, ClassNode> missingField = validFixtureClasses();
        missingField.get(VaultIntegrationsAltarConduitLayouts.ALTAR_CONDUIT_NODE).fields
                .removeIf(field -> "aeNode".equals(field.name));
        List<String> fieldProblems = VaultIntegrationsAltarConduitLayouts.problems(missingField::get);
        assertFalse(fieldProblems.isEmpty());
        assertTrue(fieldProblems.stream().anyMatch(p -> p.contains("aeNode")));

        // Missing getAEController on AltarConduitBlockEntity.
        Map<String, ClassNode> missingBeMethod = validFixtureClasses();
        missingBeMethod.get(VaultIntegrationsAltarConduitLayouts.ALTAR_CONDUIT_BLOCK_ENTITY).methods.clear();
        List<String> beProblems = VaultIntegrationsAltarConduitLayouts.problems(missingBeMethod::get);
        assertFalse(beProblems.isEmpty());
        assertTrue(beProblems.stream().anyMatch(p -> p.contains("getAEController")));

        // Missing getNode on IManagedGridNode.
        Map<String, ClassNode> missingGetNode = validFixtureClasses();
        missingGetNode.get(VaultIntegrationsAltarConduitLayouts.AE_MANAGED_GRID_NODE).methods
                .removeIf(method -> "getNode".equals(method.name));
        List<String> getNodeProblems = VaultIntegrationsAltarConduitLayouts.problems(missingGetNode::get);
        assertFalse(getNodeProblems.isEmpty());
        assertTrue(getNodeProblems.stream().anyMatch(p -> p.contains("getNode")));

        // Upstream-patched onDisconnected calling IManagedGridNode.destroy() -> preflight must skip.
        Map<String, ClassNode> patchedDisconnect = validFixtureClasses();
        findMethod(patchedDisconnect.get(VaultIntegrationsAltarConduitLayouts.ALTAR_CONDUIT_NODE), "onDisconnected")
                .instructions.add(new MethodInsnNode(
                        Opcodes.INVOKEINTERFACE,
                        VaultIntegrationsAltarConduitLayouts.AE_MANAGED_GRID_NODE,
                        "destroy",
                        "()V",
                        true));
        List<String> patchedDisconnectProblems = VaultIntegrationsAltarConduitLayouts.problems(patchedDisconnect::get);
        assertFalse(patchedDisconnectProblems.isEmpty());
        assertTrue(patchedDisconnectProblems.stream().anyMatch(p -> p.contains("already calls IManagedGridNode.destroy")));

        // Refactored onDisconnected no longer calling INetworkNodeManager.removeNode -> preflight must skip.
        Map<String, ClassNode> noRemoveNode = validFixtureClasses();
        findMethod(noRemoveNode.get(VaultIntegrationsAltarConduitLayouts.ALTAR_CONDUIT_NODE), "onDisconnected")
                .instructions.clear();
        List<String> noRemoveProblems = VaultIntegrationsAltarConduitLayouts.problems(noRemoveNode::get);
        assertFalse(noRemoveProblems.isEmpty());
        assertTrue(noRemoveProblems.stream().anyMatch(p -> p.contains("no longer calls INetworkNodeManager.removeNode")));

        // Upstream-patched setupAE checking getAEController -> preflight must skip.
        Map<String, ClassNode> patchedSetupAe = validFixtureClasses();
        findMethod(patchedSetupAe.get(VaultIntegrationsAltarConduitLayouts.ALTAR_CONDUIT_NODE), "setupAE")
                .instructions.add(new MethodInsnNode(
                        Opcodes.INVOKEVIRTUAL,
                        VaultIntegrationsAltarConduitLayouts.ALTAR_CONDUIT_BLOCK_ENTITY,
                        "getAEController",
                        "()Ljava/util/Optional;",
                        false));
        List<String> patchedSetupProblems = VaultIntegrationsAltarConduitLayouts.problems(patchedSetupAe::get);
        assertFalse(patchedSetupProblems.isEmpty());
        assertTrue(patchedSetupProblems.stream().anyMatch(p -> p.contains("already checks controller presence")));
    }

    private static MethodNode findMethod(ClassNode node, String name) {
        return node.methods.stream()
                .filter(method -> name.equals(method.name))
                .findFirst()
                .orElseThrow();
    }

    private static Map<String, ClassNode> validFixtureClasses() {
        ClassNode conduitNode = new ClassNode();
        conduitNode.name = VaultIntegrationsAltarConduitLayouts.ALTAR_CONDUIT_NODE;
        conduitNode.superName = VaultIntegrationsAltarConduitLayouts.RS_NETWORK_NODE;
        conduitNode.fields.add(new FieldNode(Opcodes.ACC_PRIVATE, "aeNode",
                "Lappeng/api/networking/IManagedGridNode;", null, null));
        conduitNode.fields.add(new FieldNode(Opcodes.ACC_PRIVATE, "aeConnection",
                "Lappeng/api/networking/IGridConnection;", null, null));
        conduitNode.fields.add(new FieldNode(Opcodes.ACC_PRIVATE, "altarConduit",
                "Liskallia/vaultintegrations/block/entity/AltarConduitBlockEntity;", null, null));
        conduitNode.methods.add(new MethodNode(Opcodes.ACC_PRIVATE, "setupAE",
                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V", null, null));
        MethodNode onDisconnected = new MethodNode(Opcodes.ACC_PUBLIC, "onDisconnected",
                "(Lcom/refinedmods/refinedstorage/api/network/INetwork;)V", null, null);
        onDisconnected.instructions.add(new MethodInsnNode(
                Opcodes.INVOKEINTERFACE,
                VaultIntegrationsAltarConduitLayouts.RS_NETWORK_NODE_MANAGER,
                "removeNode",
                "(Lnet/minecraft/core/BlockPos;)V",
                true));
        conduitNode.methods.add(onDisconnected);
        conduitNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "disconnect", "()V", null, null));
        conduitNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "update", "()V", null, null));
        conduitNode.methods.add(new MethodNode(Opcodes.ACC_PRIVATE, "updateAEConnections",
                "()Lnet/minecraft/core/BlockPos;", null, null));
        conduitNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "onConnected",
                "(Lcom/refinedmods/refinedstorage/api/network/INetwork;)V", null, null));

        ClassNode managedGridNode = new ClassNode();
        managedGridNode.name = VaultIntegrationsAltarConduitLayouts.AE_MANAGED_GRID_NODE;
        managedGridNode.superName = "java/lang/Object";
        managedGridNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "destroy", "()V", null, null));
        managedGridNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "getNode", "()Lappeng/api/networking/IGridNode;", null, null));

        ClassNode blockEntity = new ClassNode();
        blockEntity.name = VaultIntegrationsAltarConduitLayouts.ALTAR_CONDUIT_BLOCK_ENTITY;
        blockEntity.superName = "java/lang/Object";
        blockEntity.methods.add(new MethodNode(Opcodes.ACC_PUBLIC,
                "getAEController", "()Ljava/util/Optional;", null, null));

        Map<String, ClassNode> map = new HashMap<>();
        map.put(conduitNode.name, conduitNode);
        map.put(managedGridNode.name, managedGridNode);
        map.put(blockEntity.name, blockEntity);
        return map;
    }
}
