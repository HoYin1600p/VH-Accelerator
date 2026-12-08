package dev.hoyin1600p.vhaccelerator.compat.refinedstorage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

final class RsUnloadedChunkHandlerTest {
    private static final class FakeLevel {
        final String key;
        boolean serverLevel = true;
        boolean serverThread = true;
        long gameTime;
        final Set<BlockPos> loadedPositions = new HashSet<>();
        final Map<BlockPos, FakeBlockEntity> blockEntities = new HashMap<>();
        int unloadedBlockEntityLookups;

        FakeLevel(String key) {
            this.key = key;
        }
    }

    private static final class FakeBlockEntity {
        boolean removed;
        FakeNode proxyNode;

        FakeBlockEntity(FakeNode proxyNode) {
            this.proxyNode = proxyNode;
        }
    }

    private static final class FakeGraph {
        final FakeNetwork network;
        final Set<FakeNode> entries = new HashSet<>();
        int invalidatePerformCalls;

        FakeGraph(FakeNetwork network) {
            this.network = network;
        }
    }

    private static final class FakeNetwork {
        final FakeLevel level;
        final BlockPos pos;
        final FakeGraph graph;

        FakeNetwork(FakeLevel level, BlockPos pos) {
            this.level = level;
            this.pos = pos.immutable();
            this.graph = new FakeGraph(this);
        }
    }

    private static final class FakeOperator {
        final FakeNetwork targetNetwork;

        FakeOperator(FakeNetwork targetNetwork) {
            this.targetNetwork = targetNetwork;
        }
    }

    private static final class FakeNode implements RsLoadTrackedNode {
        final FakeLevel level;
        final BlockPos pos;
        FakeNetwork network;
        boolean loadedLastTick;
        boolean conducts = true;
        boolean receives = true;
        int updateCalls;

        FakeNode(FakeLevel level, BlockPos pos) {
            this.level = level;
            this.pos = pos.immutable();
        }

        @Override
        public boolean vhaccelerator$wasLoadedLastTick() {
            return loadedLastTick;
        }

        @Override
        public void vhaccelerator$setLoadedLastTick(boolean loaded) {
            this.loadedLastTick = loaded;
        }

        @Override
        public Level vhaccelerator$getNodeLevel() {
            return null;
        }

        @Override
        public BlockPos vhaccelerator$getNodePos() {
            return pos;
        }

        @Override
        public void vhaccelerator$updateNode() {
            updateCalls++;
        }
    }

    private static final class FakeBridge implements RsUnloadedChunkHandler.RuntimeBridge {
        @Override
        public boolean isServerLevel(Object level) {
            return level instanceof FakeLevel fl && fl.serverLevel;
        }

        @Override
        public boolean isServerThread(Object level) {
            return !(level instanceof FakeLevel fl) || fl.serverThread;
        }

        @Override
        public boolean isLoaded(Object level, Object pos) {
            return level instanceof FakeLevel fl && pos instanceof BlockPos bp && fl.loadedPositions.contains(bp);
        }

        @Override
        public long getGameTime(Object level) {
            return level instanceof FakeLevel fl ? fl.gameTime : 0L;
        }

        @Override
        public Object getLevelKey(Object level) {
            return level instanceof FakeLevel fl ? fl.key : null;
        }

        @Override
        public Object immutablePos(Object pos) {
            return pos instanceof BlockPos bp ? bp.immutable() : pos;
        }

        @Override
        public Object relativePos(Object pos, Direction direction) {
            return pos instanceof BlockPos bp ? bp.relative(direction) : null;
        }

        @Override
        public Object getBlockEntity(Object level, Object pos) {
            FakeLevel fl = (FakeLevel) level;
            BlockPos bp = (BlockPos) pos;
            if (!fl.loadedPositions.contains(bp)) {
                fl.unloadedBlockEntityLookups++;
                throw new AssertionError("Attempted getBlockEntity on unloaded position " + bp);
            }
            return fl.blockEntities.get(bp);
        }

        @Override
        public boolean isBlockEntityRemoved(Object blockEntity) {
            return blockEntity instanceof FakeBlockEntity be && be.removed;
        }

        @Override
        public Object getNodeFromBlockEntity(Object blockEntity) {
            return blockEntity instanceof FakeBlockEntity be ? be.proxyNode : null;
        }

        @Override
        public Object getNodeLevel(Object node) {
            return ((FakeNode) node).level;
        }

        @Override
        public Object getNodePos(Object node) {
            return ((FakeNode) node).pos;
        }

        @Override
        public Object getNodeNetwork(Object node) {
            return ((FakeNode) node).network;
        }

        @Override
        public void updateNode(Object node) {
            ((FakeNode) node).updateCalls++;
        }

        @Override
        public boolean canConduct(Object node, Direction direction) {
            return ((FakeNode) node).conducts;
        }

        @Override
        public boolean canReceive(Object node, Direction direction) {
            return ((FakeNode) node).receives;
        }

        @Override
        public Object getNetworkLevel(Object network) {
            return ((FakeNetwork) network).level;
        }

        @Override
        public Object getNetworkPos(Object network) {
            return ((FakeNetwork) network).pos;
        }

        @Override
        public Object getNetworkGraph(Object network) {
            return ((FakeNetwork) network).graph;
        }

        @Override
        public Object getGraphNetwork(Object graph) {
            return ((FakeGraph) graph).network;
        }

        @Override
        public void invalidateGraphPerform(Object graph, Object level, Object pos) {
            ((FakeGraph) graph).invalidatePerformCalls++;
        }

        @Override
        public Object getOperatorTargetNetwork(Object operator) {
            return ((FakeOperator) operator).targetNetwork;
        }
    }

    @Test
    void unloadedNetworkAndGraphInvalidateGuardsSkipUnloadedAndOffThreadCalls() {
        FakeBridge bridge = new FakeBridge();
        FakeLevel level = new FakeLevel("overworld");
        BlockPos controllerPos = new BlockPos(10, 64, 10);
        FakeNetwork network = new FakeNetwork(level, controllerPos);

        // Unloaded on server thread -> skip network tick and mark for state reset; skip graph invalidate.
        assertFalse(RsUnloadedChunkHandler.shouldTickNetwork(level, controllerPos, bridge));
        assertTrue(RsUnloadedChunkHandler.isServerThreadUnloaded(level, controllerPos, bridge));
        assertTrue(RsUnloadedChunkHandler.shouldSkipGraphInvalidate(network.graph, level, controllerPos, bridge));

        // Loaded on server thread -> allow both.
        level.loadedPositions.add(controllerPos);
        assertTrue(RsUnloadedChunkHandler.shouldTickNetwork(level, controllerPos, bridge));
        assertFalse(RsUnloadedChunkHandler.isServerThreadUnloaded(level, controllerPos, bridge));
        assertFalse(RsUnloadedChunkHandler.shouldSkipGraphInvalidate(network.graph, level, controllerPos, bridge));

        // Loaded controller, unloaded origin -> skip invalidate.
        BlockPos unloadedOrigin = new BlockPos(999, 64, 999);
        assertTrue(RsUnloadedChunkHandler.shouldSkipGraphInvalidate(network.graph, level, unloadedOrigin, bridge));

        // Off-thread (e.g., Vault Hunters concurrent vault worlds) -> fall back to stock RS ticking
        // without resetting run state or skipping graph invalidation.
        level.serverThread = false;
        assertTrue(RsUnloadedChunkHandler.shouldTickNetwork(level, controllerPos, bridge));
        assertFalse(RsUnloadedChunkHandler.isServerThreadUnloaded(level, controllerPos, bridge));
        assertFalse(RsUnloadedChunkHandler.shouldSkipGraphInvalidate(network.graph, level, controllerPos, bridge));

        RsDelayedReconnectQueue queue = new RsDelayedReconnectQueue();
        FakeNode vaultWorldNode = new FakeNode(level, controllerPos);
        RsUnloadedChunkHandler.tickLoadedNode(vaultWorldNode, bridge, queue);
        assertEquals(1, vaultWorldNode.updateCalls, "off-thread node must still tick via stock path");
        assertEquals(0, queue.pendingCount(), "off-thread node must not schedule delayed reconnects");

        // Non-server (client) level -> do not interfere.
        level.serverLevel = false;
        assertTrue(RsUnloadedChunkHandler.shouldTickNetwork(level, controllerPos, bridge));
        assertFalse(RsUnloadedChunkHandler.isServerThreadUnloaded(level, controllerPos, bridge));
        assertFalse(RsUnloadedChunkHandler.shouldSkipGraphInvalidate(network.graph, level, controllerPos, bridge));
    }

    @Test
    void lateLoadReconnectSchedulesDebouncedRebuildAndNeverTouchesUnloadedChunks() {
        FakeBridge bridge = new FakeBridge();
        RsDelayedReconnectQueue queue = new RsDelayedReconnectQueue();
        FakeLevel level = new FakeLevel("overworld");
        level.gameTime = 100L;

        BlockPos controllerPos = new BlockPos(0, 64, 0);
        BlockPos cablePos = new BlockPos(1, 64, 0);
        BlockPos lateNodeA = new BlockPos(2, 64, 0);
        BlockPos lateNodeB = new BlockPos(1, 64, 1);

        FakeNetwork network = new FakeNetwork(level, controllerPos);
        FakeNode rootNode = new FakeNode(level, controllerPos);
        rootNode.network = network;
        FakeNode cableNode = new FakeNode(level, cablePos);
        cableNode.network = network;
        FakeNode nodeA = new FakeNode(level, lateNodeA);
        FakeNode nodeB = new FakeNode(level, lateNodeB);

        level.loadedPositions.add(controllerPos);
        level.loadedPositions.add(cablePos);
        level.blockEntities.put(controllerPos, new FakeBlockEntity(rootNode));
        level.blockEntities.put(cablePos, new FakeBlockEntity(cableNode));
        level.blockEntities.put(lateNodeA, new FakeBlockEntity(nodeA));
        level.blockEntities.put(lateNodeB, new FakeBlockEntity(nodeB));

        // While nodeA is unloaded: update skipped, no BE lookup, loadedLastTick stays false.
        RsUnloadedChunkHandler.tickLoadedNode(nodeA, bridge, queue);
        assertEquals(0, nodeA.updateCalls);
        assertFalse(nodeA.vhaccelerator$wasLoadedLastTick());
        assertEquals(0, queue.pendingCount());
        assertEquals(0, level.unloadedBlockEntityLookups);

        // nodeA chunk loads at tick 100 -> transitions false->true, schedules rebuild at tick 120.
        level.loadedPositions.add(lateNodeA);
        RsUnloadedChunkHandler.tickLoadedNode(nodeA, bridge, queue);
        assertEquals(1, nodeA.updateCalls);
        assertTrue(nodeA.vhaccelerator$wasLoadedLastTick());
        assertEquals(1, queue.pendingCount("overworld"));

        // Ticking nodeA again while still loaded does not reschedule or duplicate.
        level.gameTime = 105L;
        RsUnloadedChunkHandler.tickLoadedNode(nodeA, bridge, queue);
        assertEquals(2, nodeA.updateCalls);
        assertEquals(1, queue.pendingCount("overworld"));

        // nodeB loads at tick 105 next to same network -> debounces into single entry due at 125.
        level.loadedPositions.add(lateNodeB);
        RsUnloadedChunkHandler.tickLoadedNode(nodeB, bridge, queue);
        assertEquals(1, queue.pendingCount("overworld"));

        // At tick 120, debounced due tick (125) has not arrived yet.
        level.gameTime = 120L;
        assertEquals(0, RsUnloadedChunkHandler.drainDelayedReconnects(level, bridge, queue));
        assertEquals(0, network.graph.invalidatePerformCalls);

        // At tick 125, executes exactly ONE graph rebuild.
        level.gameTime = 125L;
        assertEquals(1, RsUnloadedChunkHandler.drainDelayedReconnects(level, bridge, queue));
        assertEquals(1, network.graph.invalidatePerformCalls);
        assertEquals(0, queue.pendingCount());
        assertEquals(0, level.unloadedBlockEntityLookups);
    }

    @Test
    void undiscoverableNodeLikeAltarConduitNeverSchedulesReconnectLoop() {
        FakeBridge bridge = new FakeBridge();
        RsDelayedReconnectQueue queue = new RsDelayedReconnectQueue();
        FakeLevel level = new FakeLevel("overworld");
        level.gameTime = 50L;

        BlockPos controllerPos = new BlockPos(0, 64, 0);
        BlockPos conduitPos = new BlockPos(1, 64, 0);

        FakeNetwork network = new FakeNetwork(level, controllerPos);
        FakeNode rootNode = new FakeNode(level, controllerPos);
        rootNode.network = network;
        FakeNode altarConduitNode = new FakeNode(level, conduitPos);

        level.loadedPositions.add(controllerPos);
        level.loadedPositions.add(conduitPos);
        level.blockEntities.put(controllerPos, new FakeBlockEntity(rootNode));
        // BlockEntity at conduitPos does NOT expose altarConduitNode via INetworkNodeProxy (returns null).
        level.blockEntities.put(conduitPos, new FakeBlockEntity(null));

        RsUnloadedChunkHandler.tickLoadedNode(altarConduitNode, bridge, queue);
        assertEquals(1, altarConduitNode.updateCalls);
        assertEquals(0, queue.pendingCount(), "undiscoverable node must not schedule reconnects");

        // Also test when BE returns a DIFFERENT node instance.
        altarConduitNode.vhaccelerator$setLoadedLastTick(false);
        level.blockEntities.put(conduitPos, new FakeBlockEntity(new FakeNode(level, conduitPos)));
        RsUnloadedChunkHandler.tickLoadedNode(altarConduitNode, bridge, queue);
        assertEquals(0, queue.pendingCount(), "mismatched proxy node must not schedule reconnects");

        // Also test non-conducting neighbor or non-receiving node.
        altarConduitNode.vhaccelerator$setLoadedLastTick(false);
        level.blockEntities.put(conduitPos, new FakeBlockEntity(altarConduitNode));
        rootNode.conducts = false;
        RsUnloadedChunkHandler.tickLoadedNode(altarConduitNode, bridge, queue);
        assertEquals(0, queue.pendingCount(), "non-conducting neighbor must not schedule reconnects");

        // Also test when adjacent network's controller chunk is unloaded.
        rootNode.conducts = true;
        altarConduitNode.vhaccelerator$setLoadedLastTick(false);
        level.loadedPositions.remove(controllerPos);
        BlockPos cablePos = new BlockPos(2, 64, 0);
        FakeNode cableNode = new FakeNode(level, cablePos);
        cableNode.network = network;
        level.loadedPositions.add(cablePos);
        level.blockEntities.put(cablePos, new FakeBlockEntity(cableNode));
        RsUnloadedChunkHandler.tickLoadedNode(altarConduitNode, bridge, queue);
        assertEquals(0, queue.pendingCount(), "network with unloaded controller must not be scheduled");
    }

    @Test
    void delayedReconnectQueueRespectsMaxDeferCapAndClearOnServerStop() {
        RsDelayedReconnectQueue queue = new RsDelayedReconnectQueue();
        Object net = new Object();
        BlockPos pos = new BlockPos(5, 64, 5);

        assertTrue(queue.schedule("overworld", pos, net, 100L));
        // Repeatedly debounce every 15 ticks; cap must hold at 100 + MAX_DEFER_TICKS (160).
        assertFalse(queue.schedule("overworld", pos, net, 115L));
        assertFalse(queue.schedule("overworld", pos, net, 130L));
        assertFalse(queue.schedule("overworld", pos, net, 145L));
        assertFalse(queue.schedule("overworld", pos, net, 155L));

        int[] fired = {0};
        assertEquals(0, queue.drainDue("overworld", 159L, (p, n) -> fired[0]++));
        assertEquals(1, queue.drainDue("overworld", 160L, (p, n) -> fired[0]++));
        assertEquals(1, fired[0]);

        // Queue clear (server stop) discards pending entries.
        assertTrue(queue.schedule("overworld", pos, net, 200L));
        assertEquals(1, queue.pendingCount());
        queue.clear();
        assertEquals(0, queue.pendingCount());
        assertEquals(0, queue.drainDue("overworld", 500L, (p, n) -> fired[0]++));

        // Static clearOnServerStop is safe to call repeatedly.
        RsUnloadedChunkHandler.clearOnServerStop();
    }

    @Test
    void delayedReconnectSkipsWhenControllerUnloadedOrRemovedBeforeDueTick() {
        FakeBridge bridge = new FakeBridge();
        RsDelayedReconnectQueue queue = new RsDelayedReconnectQueue();
        FakeLevel level = new FakeLevel("overworld");
        BlockPos controllerPos = new BlockPos(0, 64, 0);
        FakeNetwork network = new FakeNetwork(level, controllerPos);
        FakeNode rootNode = new FakeNode(level, controllerPos);
        rootNode.network = network;
        FakeBlockEntity controllerBe = new FakeBlockEntity(rootNode);

        level.loadedPositions.add(controllerPos);
        level.blockEntities.put(controllerPos, controllerBe);

        // Case 1: controller chunk unloads before due tick.
        queue.schedule("overworld", controllerPos, network, 10L);
        level.loadedPositions.remove(controllerPos);
        level.gameTime = 40L;
        assertEquals(1, RsUnloadedChunkHandler.drainDelayedReconnects(level, bridge, queue));
        assertEquals(0, network.graph.invalidatePerformCalls);

        // Case 2: controller block entity removed before due tick.
        level.loadedPositions.add(controllerPos);
        controllerBe.removed = true;
        queue.schedule("overworld", controllerPos, network, 50L);
        level.gameTime = 80L;
        assertEquals(1, RsUnloadedChunkHandler.drainDelayedReconnects(level, bridge, queue));
        assertEquals(0, network.graph.invalidatePerformCalls);
    }

    @Test
    void graphOperatorCancelsUnloadedPositionsAndForeignUnloadedOwnersWithoutMutating() {
        FakeBridge bridge = new FakeBridge();
        FakeLevel level = new FakeLevel("overworld");

        BlockPos oldControllerPos = new BlockPos(-500, 64, -500);
        BlockPos newControllerPos = new BlockPos(0, 64, 0);
        BlockPos boundaryNodePos = new BlockPos(1, 64, 0);

        FakeNetwork oldNetwork = new FakeNetwork(level, oldControllerPos);
        FakeNetwork newNetwork = new FakeNetwork(level, newControllerPos);
        FakeNode boundaryNode = new FakeNode(level, boundaryNodePos);
        boundaryNode.network = oldNetwork;
        oldNetwork.graph.entries.add(boundaryNode);

        level.loadedPositions.add(newControllerPos);
        level.loadedPositions.add(boundaryNodePos);
        level.blockEntities.put(boundaryNodePos, new FakeBlockEntity(boundaryNode));

        FakeOperator op = new FakeOperator(newNetwork);

        // Unloaded target position cancels apply immediately without getBlockEntity.
        BlockPos unloadedPos = new BlockPos(900, 64, 900);
        assertTrue(RsUnloadedChunkHandler.beforeGraphOperatorApply(op, level, unloadedPos, bridge));
        assertEquals(0, level.unloadedBlockEntityLookups);

        // When oldNetwork controller IS loaded, defer to stock RS two-network conflict handling.
        level.loadedPositions.add(oldControllerPos);
        assertFalse(RsUnloadedChunkHandler.beforeGraphOperatorApply(op, level, boundaryNodePos, bridge));
        assertSame(oldNetwork, boundaryNode.network);
        assertTrue(oldNetwork.graph.entries.contains(boundaryNode));

        // When oldNetwork controller is UNLOADED, cancel apply as a graph edge without detaching,
        // adopting, or dropping blocks across foreign networks, and record a one-time boundary warning.
        RsUnloadedChunkHandler.clearOnServerStop();
        level.loadedPositions.remove(oldControllerPos);
        assertTrue(RsUnloadedChunkHandler.beforeGraphOperatorApply(op, level, boundaryNodePos, bridge));
        assertTrue(RsUnloadedChunkHandler.beforeGraphOperatorApply(op, level, boundaryNodePos, bridge));
        assertSame(oldNetwork, boundaryNode.network);
        assertTrue(oldNetwork.graph.entries.contains(boundaryNode));
        assertEquals(1, RsUnloadedChunkHandler.warnedForeignBoundaryCount());

        // Dimension unload clears only that level's boundary warnings.
        RsUnloadedChunkHandler.clearForLevel("other_dim");
        assertEquals(1, RsUnloadedChunkHandler.warnedForeignBoundaryCount());
        RsUnloadedChunkHandler.clearForLevel("overworld");
        assertEquals(0, RsUnloadedChunkHandler.warnedForeignBoundaryCount());

        // Same-network node proceeds normally.
        FakeOperator sameNetOp = new FakeOperator(oldNetwork);
        assertFalse(RsUnloadedChunkHandler.beforeGraphOperatorApply(sameNetOp, level, boundaryNodePos, bridge));

        // Off-thread (e.g., Vault Hunters vault worker thread) falls back to stock RS behavior.
        level.serverThread = false;
        assertFalse(RsUnloadedChunkHandler.beforeGraphOperatorApply(op, level, boundaryNodePos, bridge));
    }

    @Test
    void liveRuntimeBridgeUsesDuckInterfaceDirectlyHandlesMissingUpdateAndRethrowsErrors() {
        RsUnloadedChunkHandler.LiveRuntimeBridge liveBridge = new RsUnloadedChunkHandler.LiveRuntimeBridge();

        BlockPos expectedPos = new BlockPos(12, 65, -8);
        int[] duckUpdateCalls = {0};
        RsLoadTrackedNode duckNode = new RsLoadTrackedNode() {
            private boolean loaded;

            @Override
            public boolean vhaccelerator$wasLoadedLastTick() {
                return loaded;
            }

            @Override
            public void vhaccelerator$setLoadedLastTick(boolean loaded) {
                this.loaded = loaded;
            }

            @Override
            public Level vhaccelerator$getNodeLevel() {
                return null;
            }

            @Override
            public BlockPos vhaccelerator$getNodePos() {
                return expectedPos;
            }

            @Override
            public void vhaccelerator$updateNode() {
                duckUpdateCalls[0]++;
            }
        };

        assertSame(expectedPos, liveBridge.getNodePos(duckNode));
        liveBridge.updateNode(duckNode);
        assertEquals(1, duckUpdateCalls[0], "RsLoadTrackedNode must dispatch directly without reflection");

        // Third-party node without an update() method does not throw (logs WARN once).
        Object missingUpdateNode = new Object();
        liveBridge.updateNode(missingUpdateNode);
        liveBridge.updateNode(missingUpdateNode);

        // Fatal Errors thrown during reflective invocation must propagate, never be swallowed.
        Object throwingErrorNode = new Object() {
            @SuppressWarnings("unused")
            public Level getLevel() {
                throw new AssertionError("simulated fatal error");
            }
        };
        assertThrows(AssertionError.class, () -> liveBridge.getNodeLevel(throwingErrorNode));
    }
}
