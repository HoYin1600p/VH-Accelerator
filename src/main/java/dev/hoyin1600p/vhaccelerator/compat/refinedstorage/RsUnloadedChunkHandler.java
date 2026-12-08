package dev.hoyin1600p.vhaccelerator.compat.refinedstorage;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.event.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Runtime coordinator for VHA's Refined Storage unloaded-chunk compatibility fixes:
 * <ol>
 *   <li>Skips unloaded RS {@code Network.update()} and {@code NetworkNodeGraph.invalidate(...)}
 *       so unloaded controllers never force-load chunks.</li>
 *   <li>Skips unloaded {@code INetworkNode.update()} and schedules debounced late-load reconnects
 *       for discoverable disconnected nodes whose chunks transition unloaded -&gt; loaded.</li>
 *   <li>Treats loaded nodes still owned by a different network whose controller chunk is unloaded
 *       as graph edges in {@code NetworkNodeGraph$Operator.apply(...)} (cancelling that visit
 *       instead of dropping blocks or merging foreign networks).</li>
 * </ol>
 */
public final class RsUnloadedChunkHandler {
    private static final Logger LOGGER = LogManager.getLogger();
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final int MAX_WARNED_BOUNDARIES_PER_LEVEL = 256;
    private static final RsDelayedReconnectQueue RECONNECT_QUEUE = new RsDelayedReconnectQueue();
    private static final Map<Object, Set<Object>> WARNED_FOREIGN_BOUNDARIES = new ConcurrentHashMap<>();
    private static final RuntimeBridge LIVE_BRIDGE = new LiveRuntimeBridge();

    interface RuntimeBridge {
        boolean isServerLevel(Object level);

        boolean isServerThread(Object level);

        boolean isLoaded(Object level, Object pos);

        long getGameTime(Object level);

        Object getLevelKey(Object level);

        Object immutablePos(Object pos);

        Object relativePos(Object pos, Direction direction);

        Object getBlockEntity(Object level, Object pos);

        boolean isBlockEntityRemoved(Object blockEntity);

        Object getNodeFromBlockEntity(Object blockEntity);

        Object getNodeLevel(Object node);

        Object getNodePos(Object node);

        Object getNodeNetwork(Object node);

        void updateNode(Object node);

        boolean canConduct(Object node, Direction direction);

        boolean canReceive(Object node, Direction direction);

        Object getNetworkLevel(Object network);

        Object getNetworkPos(Object network);

        Object getNetworkGraph(Object network);

        Object getGraphNetwork(Object graph);

        void invalidateGraphPerform(Object graph, Object level, Object pos);

        Object getOperatorTargetNetwork(Object operator);
    }

    private RsUnloadedChunkHandler() {
    }

    /** Clears all queued late-load reconnects and boundary warning history on server stop. */
    public static void clearOnServerStop() {
        RECONNECT_QUEUE.clear();
        WARNED_FOREIGN_BOUNDARIES.clear();
    }

    /** Clears queued late-load reconnects and boundary warnings for a specific level key (e.g. dimension unload). */
    public static void clearForLevel(Object levelKey) {
        RECONNECT_QUEUE.clearLevel(levelKey);
        if (levelKey != null) {
            WARNED_FOREIGN_BOUNDARIES.remove(levelKey);
        }
    }

    static int warnedForeignBoundaryCount() {
        int total = 0;
        for (Set<Object> positions : WARNED_FOREIGN_BOUNDARIES.values()) {
            total += positions.size();
        }
        return total;
    }

    /**
     * Returns {@code true} when {@code Network.update()} may proceed; returns {@code false} when
     * the controller is in an unloaded chunk on the main server thread. Calls running off the main
     * server thread (for example, inside Vault Hunters concurrent vault worlds) fall back to stock
     * RS ticking instead of freezing.
     */
    public static boolean shouldTickNetwork(Level level, BlockPos pos) {
        return shouldTickNetwork(level, pos, LIVE_BRIDGE);
    }

    static boolean shouldTickNetwork(Object level, Object pos, RuntimeBridge bridge) {
        if (level == null || !bridge.isServerLevel(level)) {
            return true;
        }
        if (!bridge.isServerThread(level)) {
            return true;
        }
        return pos != null && bridge.isLoaded(level, pos);
    }

    /**
     * Returns {@code true} only when called on the server thread for a controller whose chunk is
     * genuinely unloaded, meaning RS's run/throttle flags should be reset for clean reload recovery.
     */
    public static boolean isServerThreadUnloaded(Level level, BlockPos pos) {
        return isServerThreadUnloaded(level, pos, LIVE_BRIDGE);
    }

    static boolean isServerThreadUnloaded(Object level, Object pos, RuntimeBridge bridge) {
        if (level == null || !bridge.isServerLevel(level)) {
            return false;
        }
        if (!bridge.isServerThread(level)) {
            return false;
        }
        return pos == null || !bridge.isLoaded(level, pos);
    }

    /**
     * Returns {@code true} when {@code NetworkNodeGraph.invalidate(Action, Level, BlockPos)} should
     * be cancelled because either the origin position or the owning network's controller chunk is
     * unloaded (or called off the server thread).
     */
    public static boolean shouldSkipGraphInvalidate(Object nodeGraph, Level originLevel, BlockPos originPos) {
        return shouldSkipGraphInvalidate(nodeGraph, originLevel, originPos, LIVE_BRIDGE);
    }

    static boolean shouldSkipGraphInvalidate(
            Object nodeGraph,
            Object originLevel,
            Object originPos,
            RuntimeBridge bridge
    ) {
        if (!shouldTickNetwork(originLevel, originPos, bridge)) {
            return true;
        }
        if (nodeGraph == null) {
            return false;
        }
        Object network = bridge.getGraphNetwork(nodeGraph);
        if (network == null) {
            return false;
        }
        Object controllerLevel = bridge.getNetworkLevel(network);
        Object controllerPos = bridge.getNetworkPos(network);
        return !shouldTickNetwork(controllerLevel, controllerPos, bridge);
    }

    /**
     * Redirect target for {@code INetworkNode.update()} inside {@code NetworkListener.onLevelTick}.
     * Skips ticking nodes in unloaded chunks and schedules a debounced reconnect when a discoverable
     * disconnected node transitions from unloaded to loaded next to a loaded RS network.
     */
    public static void tickLoadedNode(Object node) {
        tickLoadedNode(node, LIVE_BRIDGE, RECONNECT_QUEUE);
    }

    static void tickLoadedNode(Object node, RuntimeBridge bridge, RsDelayedReconnectQueue queue) {
        if (node == null) {
            return;
        }
        Object level = bridge.getNodeLevel(node);
        Object pos = bridge.getNodePos(node);
        if (level != null && bridge.isServerLevel(level) && bridge.isServerThread(level)) {
            boolean loaded = pos != null && bridge.isLoaded(level, pos);
            if (!loaded) {
                if (node instanceof RsLoadTrackedNode tracked) {
                    tracked.vhaccelerator$setLoadedLastTick(false);
                }
                return;
            }
            if (node instanceof RsLoadTrackedNode tracked) {
                boolean wasLoaded = tracked.vhaccelerator$wasLoadedLastTick();
                tracked.vhaccelerator$setLoadedLastTick(true);
                if (!wasLoaded && bridge.getNodeNetwork(node) == null) {
                    tryScheduleLateLoadReconnect(level, pos, node, bridge, queue);
                }
            }
        }
        bridge.updateNode(node);
    }

    private static void tryScheduleLateLoadReconnect(
            Object level,
            Object pos,
            Object node,
            RuntimeBridge bridge,
            RsDelayedReconnectQueue queue
    ) {
        // CRITICAL GUARD: verify the node is actually discoverable by RS graph traversal
        // (prevents 21-tick rebuild loops on non-RS / stale / AltarConduit-like nodes).
        Object selfBe = bridge.getBlockEntity(level, pos);
        if (selfBe == null || bridge.isBlockEntityRemoved(selfBe)) {
            return;
        }
        if (bridge.getNodeFromBlockEntity(selfBe) != node) {
            return;
        }

        for (Direction dir : DIRECTIONS) {
            Object neighborPos = bridge.relativePos(pos, dir);
            if (neighborPos == null || !bridge.isLoaded(level, neighborPos)) {
                continue;
            }
            Object neighborBe = bridge.getBlockEntity(level, neighborPos);
            if (neighborBe == null || bridge.isBlockEntityRemoved(neighborBe)) {
                continue;
            }
            Object neighborNode = bridge.getNodeFromBlockEntity(neighborBe);
            if (neighborNode == null) {
                continue;
            }
            Object neighborNetwork = bridge.getNodeNetwork(neighborNode);
            if (neighborNetwork == null) {
                continue;
            }
            if (!bridge.canConduct(neighborNode, dir.getOpposite()) || !bridge.canReceive(node, dir)) {
                continue;
            }
            Object controllerLevel = bridge.getNetworkLevel(neighborNetwork);
            Object controllerPos = bridge.getNetworkPos(neighborNetwork);
            if (controllerLevel == null
                    || controllerPos == null
                    || !bridge.isServerLevel(controllerLevel)
                    || !bridge.isServerThread(controllerLevel)
                    || !bridge.isLoaded(controllerLevel, controllerPos)) {
                continue;
            }
            Object levelKey = bridge.getLevelKey(controllerLevel);
            Object immutableControllerPos = bridge.immutablePos(controllerPos);
            queue.schedule(levelKey, immutableControllerPos, neighborNetwork, bridge.getGameTime(controllerLevel));
        }
    }

    /**
     * Drains due delayed reconnect rebuilds at {@code NetworkListener.onLevelTick} TAIL.
     */
    public static void onLevelTickEnd(TickEvent.WorldTickEvent event) {
        if (event == null || event.phase != TickEvent.Phase.END || !(event.world instanceof ServerLevel serverLevel)) {
            return;
        }
        if (serverLevel.isClientSide) {
            return;
        }
        drainDelayedReconnects(serverLevel, LIVE_BRIDGE, RECONNECT_QUEUE);
    }

    static int drainDelayedReconnects(
            Object level,
            RuntimeBridge bridge,
            RsDelayedReconnectQueue queue
    ) {
        if (level == null || !bridge.isServerLevel(level) || !bridge.isServerThread(level)) {
            return 0;
        }
        Object levelKey = bridge.getLevelKey(level);
        long gameTime = bridge.getGameTime(level);
        return queue.drainDue(levelKey, gameTime, (controllerPos, network) ->
                executeDelayedReconnect(level, controllerPos, network, bridge));
    }

    private static void executeDelayedReconnect(
            Object level,
            Object controllerPos,
            Object network,
            RuntimeBridge bridge
    ) {
        if (!bridge.isLoaded(level, controllerPos)) {
            return;
        }
        Object controllerBe = bridge.getBlockEntity(level, controllerPos);
        if (controllerBe == null || bridge.isBlockEntityRemoved(controllerBe)) {
            return;
        }
        Object rootNode = bridge.getNodeFromBlockEntity(controllerBe);
        if (rootNode == null || bridge.getNodeNetwork(rootNode) != network) {
            return;
        }
        Object graph = bridge.getNetworkGraph(network);
        if (graph != null) {
            bridge.invalidateGraphPerform(graph, level, controllerPos);
        }
    }

    /**
     * Runs at HEAD of {@code NetworkNodeGraph$Operator.apply(Level, BlockPos, Direction)}.
     *
     * <p>Returns {@code true} if {@code apply} should be cancelled:
     * <ul>
     *   <li>the target position's chunk is unloaded on the main server thread (prevents forced
     *       chunk loads), or</li>
     *   <li>the target node belongs to a different network whose controller chunk is currently
     *       unloaded (treats that boundary as a graph edge without merging foreign networks or
     *       breaking blocks into items).</li>
     * </ul>
     */
    public static boolean beforeGraphOperatorApply(Object operator, Level level, BlockPos pos) {
        return beforeGraphOperatorApply(operator, level, pos, LIVE_BRIDGE);
    }

    static boolean beforeGraphOperatorApply(
            Object operator,
            Object level,
            Object pos,
            RuntimeBridge bridge
    ) {
        if (level == null || !bridge.isServerLevel(level) || !bridge.isServerThread(level)) {
            return false;
        }
        if (pos == null || !bridge.isLoaded(level, pos)) {
            return true;
        }
        if (operator == null) {
            return false;
        }
        Object blockEntity = bridge.getBlockEntity(level, pos);
        if (blockEntity == null || bridge.isBlockEntityRemoved(blockEntity)) {
            return false;
        }
        Object node = bridge.getNodeFromBlockEntity(blockEntity);
        if (node == null) {
            return false;
        }
        Object currentNetwork = bridge.getNodeNetwork(node);
        Object targetNetwork = bridge.getOperatorTargetNetwork(operator);
        if (currentNetwork == null || targetNetwork == null || currentNetwork.equals(targetNetwork)) {
            return false;
        }
        Object oldLevel = bridge.getNetworkLevel(currentNetwork);
        Object oldPos = bridge.getNetworkPos(currentNetwork);
        if (isServerThreadUnloaded(oldLevel, oldPos, bridge)) {
            warnForeignBoundaryOnce(level, pos, targetNetwork, oldPos, bridge);
            return true;
        }
        return false;
    }

    private static void warnForeignBoundaryOnce(
            Object level,
            Object boundaryPos,
            Object targetNetwork,
            Object unloadedOwnerPos,
            RuntimeBridge bridge
    ) {
        Object levelKey = bridge.getLevelKey(level);
        if (levelKey == null) {
            return;
        }
        Object immutablePos = bridge.immutablePos(boundaryPos);
        Set<Object> warned = WARNED_FOREIGN_BOUNDARIES.computeIfAbsent(levelKey, ignored -> ConcurrentHashMap.newKeySet());
        if (warned.size() >= MAX_WARNED_BOUNDARIES_PER_LEVEL || !warned.add(immutablePos)) {
            return;
        }
        Object targetPos = bridge.getNetworkPos(targetNetwork);
        LOGGER.warn(
                "[VHA][RSCompat] Stopped RS network graph traversal (controller {}) at {} in {} because that node belongs to another network whose controller ({}) is unloaded; separate the touching RS networks so they do not merge on a future restart",
                targetPos,
                immutablePos,
                levelKey,
                unloadedOwnerPos
        );
    }

    static final class LiveRuntimeBridge implements RuntimeBridge {
        private static final String NETWORK_UTILS_CLASS = "com.refinedmods.refinedstorage.util.NetworkUtils";
        private static final String ACTION_CLASS = "com.refinedmods.refinedstorage.api.util.Action";
        private static final Set<String> WARNED_MISSING_UPDATE = ConcurrentHashMap.newKeySet();

        private static final ClassValue<NodeAccess> NODE_ACCESS = new ClassValue<>() {
            @Override
            protected NodeAccess computeValue(Class<?> type) {
                return new NodeAccess(
                        findMethod(type, "getLevel"),
                        findMethod(type, "getPos"),
                        findMethod(type, "getNetwork"),
                        findMethod(type, "update"),
                        findMethod(type, "canConduct", Direction.class),
                        findMethod(type, "canReceive", Direction.class)
                );
            }
        };

        private static final ClassValue<NetworkAccess> NETWORK_ACCESS = new ClassValue<>() {
            @Override
            protected NetworkAccess computeValue(Class<?> type) {
                return new NetworkAccess(
                        findMethod(type, "getLevel"),
                        findMethod(type, "getPosition"),
                        findMethod(type, "getNodeGraph")
                );
            }
        };

        private static final ClassValue<GraphAccess> GRAPH_ACCESS = new ClassValue<>() {
            @Override
            protected GraphAccess computeValue(Class<?> type) {
                return new GraphAccess(
                        findField(type, "network"),
                        findInvalidateMethod(type)
                );
            }
        };

        private static final ClassValue<OperatorAccess> OPERATOR_ACCESS = new ClassValue<>() {
            @Override
            protected OperatorAccess computeValue(Class<?> type) {
                return new OperatorAccess(findField(type, "this$0"));
            }
        };

        private volatile StaticRsAccess staticRs;

        @Override
        public boolean isServerLevel(Object level) {
            return level instanceof ServerLevel;
        }

        @Override
        public boolean isServerThread(Object level) {
            if (level instanceof ServerLevel serverLevel) {
                return serverLevel.getServer().isSameThread();
            }
            return true;
        }

        @Override
        public boolean isLoaded(Object level, Object pos) {
            return level instanceof Level lvl && pos instanceof BlockPos bp && lvl.isLoaded(bp);
        }

        @Override
        public long getGameTime(Object level) {
            return level instanceof Level lvl ? lvl.getGameTime() : 0L;
        }

        @Override
        public Object getLevelKey(Object level) {
            return level instanceof Level lvl ? lvl.dimension() : null;
        }

        @Override
        public Object immutablePos(Object pos) {
            return pos instanceof BlockPos bp ? bp.immutable() : pos;
        }

        @Override
        public Object relativePos(Object pos, Direction direction) {
            return pos instanceof BlockPos bp && direction != null ? bp.relative(direction) : null;
        }

        @Override
        public Object getBlockEntity(Object level, Object pos) {
            return level instanceof Level lvl && pos instanceof BlockPos bp ? lvl.getBlockEntity(bp) : null;
        }

        @Override
        public boolean isBlockEntityRemoved(Object blockEntity) {
            return blockEntity instanceof BlockEntity be && be.isRemoved();
        }

        @Override
        public Object getNodeFromBlockEntity(Object blockEntity) {
            if (!(blockEntity instanceof BlockEntity be)) {
                return null;
            }
            Method method = resolveStatic(be.getClass().getClassLoader()).getNodeFromBlockEntity;
            if (method == null) {
                return null;
            }
            try {
                return method.invoke(null, be);
            } catch (InvocationTargetException wrapped) {
                if (wrapped.getCause() instanceof Error error) {
                    throw error;
                }
                return null;
            } catch (ReflectiveOperationException | RuntimeException failure) {
                return null;
            }
        }

        @Override
        public Object getNodeLevel(Object node) {
            if (node instanceof RsLoadTrackedNode tracked) {
                return tracked.vhaccelerator$getNodeLevel();
            }
            return invokeNoArg(NODE_ACCESS.get(node.getClass()).getLevel, node);
        }

        @Override
        public Object getNodePos(Object node) {
            if (node instanceof RsLoadTrackedNode tracked) {
                return tracked.vhaccelerator$getNodePos();
            }
            return invokeNoArg(NODE_ACCESS.get(node.getClass()).getPos, node);
        }

        @Override
        public Object getNodeNetwork(Object node) {
            return invokeNoArg(NODE_ACCESS.get(node.getClass()).getNetwork, node);
        }

        @Override
        public void updateNode(Object node) {
            if (node instanceof RsLoadTrackedNode tracked) {
                tracked.vhaccelerator$updateNode();
                return;
            }
            Method update = NODE_ACCESS.get(node.getClass()).update;
            if (update == null) {
                String className = node.getClass().getName();
                if (WARNED_MISSING_UPDATE.add(className)) {
                    LOGGER.warn(
                            "[VHA][RSCompat] Could not resolve update() on third-party INetworkNode {}; skipping node tick",
                            className
                    );
                }
                return;
            }
            try {
                update.invoke(node);
            } catch (InvocationTargetException wrapped) {
                rethrowUnchecked(wrapped.getCause());
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException("Unable to invoke INetworkNode.update()", failure);
            }
        }

        @Override
        public boolean canConduct(Object node, Direction direction) {
            return invokeDirectionCheck(NODE_ACCESS.get(node.getClass()).canConduct, node, direction);
        }

        @Override
        public boolean canReceive(Object node, Direction direction) {
            return invokeDirectionCheck(NODE_ACCESS.get(node.getClass()).canReceive, node, direction);
        }

        @Override
        public Object getNetworkLevel(Object network) {
            return invokeNoArg(NETWORK_ACCESS.get(network.getClass()).getLevel, network);
        }

        @Override
        public Object getNetworkPos(Object network) {
            return invokeNoArg(NETWORK_ACCESS.get(network.getClass()).getPosition, network);
        }

        @Override
        public Object getNetworkGraph(Object network) {
            return invokeNoArg(NETWORK_ACCESS.get(network.getClass()).getNodeGraph, network);
        }

        @Override
        public Object getGraphNetwork(Object graph) {
            return readField(GRAPH_ACCESS.get(graph.getClass()).network, graph);
        }

        @Override
        public void invalidateGraphPerform(Object graph, Object level, Object pos) {
            Method invalidate = GRAPH_ACCESS.get(graph.getClass()).invalidate;
            Object actionPerform = resolveStatic(graph.getClass().getClassLoader()).actionPerform;
            if (invalidate == null || actionPerform == null) {
                return;
            }
            try {
                invalidate.invoke(graph, actionPerform, level, pos);
            } catch (InvocationTargetException wrapped) {
                if (wrapped.getCause() instanceof Error error) {
                    throw error;
                }
                LOGGER.debug("Failed to invalidate Refined Storage node graph during delayed reconnect", wrapped.getCause());
            } catch (ReflectiveOperationException | RuntimeException failure) {
                LOGGER.debug("Failed to invalidate Refined Storage node graph during delayed reconnect", failure);
            }
        }

        @Override
        public Object getOperatorTargetNetwork(Object operator) {
            Object graph = readField(OPERATOR_ACCESS.get(operator.getClass()).graph, operator);
            return graph != null ? getGraphNetwork(graph) : null;
        }

        private StaticRsAccess resolveStatic(ClassLoader preferredLoader) {
            StaticRsAccess current = this.staticRs;
            if (current != null) {
                return current;
            }
            ClassLoader ownLoader = LiveRuntimeBridge.class.getClassLoader();
            ClassLoader primary = preferredLoader != null ? preferredLoader : ownLoader;
            Method getNode = null;
            Object perform = null;
            try {
                Class<?> utilsClass = loadClass(NETWORK_UTILS_CLASS, primary, ownLoader);
                if (utilsClass != null) {
                    getNode = utilsClass.getMethod("getNodeFromBlockEntity", BlockEntity.class);
                    getNode.setAccessible(true);
                }
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
                // Leave null when RS classes are unavailable.
            }
            try {
                Class<?> actionClass = loadClass(ACTION_CLASS, primary, ownLoader);
                if (actionClass != null) {
                    Field performField = actionClass.getField("PERFORM");
                    perform = performField.get(null);
                }
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
                // Leave null when RS classes are unavailable.
            }
            StaticRsAccess resolved = new StaticRsAccess(getNode, perform);
            if (getNode != null || perform != null) {
                this.staticRs = resolved;
            }
            return resolved;
        }

        private static Class<?> loadClass(String name, ClassLoader primary, ClassLoader fallback) {
            if (primary != null) {
                try {
                    return Class.forName(name, false, primary);
                } catch (ClassNotFoundException ignored) {
                    // Try fallback loader.
                }
            }
            if (fallback != null && fallback != primary) {
                try {
                    return Class.forName(name, false, fallback);
                } catch (ClassNotFoundException ignored) {
                    return null;
                }
            }
            return null;
        }

        private static Object invokeNoArg(Method method, Object target) {
            if (method == null || target == null) {
                return null;
            }
            try {
                return method.invoke(target);
            } catch (InvocationTargetException wrapped) {
                if (wrapped.getCause() instanceof Error error) {
                    throw error;
                }
                return null;
            } catch (ReflectiveOperationException | RuntimeException failure) {
                return null;
            }
        }

        private static boolean invokeDirectionCheck(Method method, Object target, Direction direction) {
            if (method == null || target == null) {
                return true;
            }
            try {
                Object result = method.invoke(target, direction);
                return !(result instanceof Boolean flag) || flag;
            } catch (InvocationTargetException wrapped) {
                if (wrapped.getCause() instanceof Error error) {
                    throw error;
                }
                return true;
            } catch (ReflectiveOperationException | RuntimeException failure) {
                return true;
            }
        }

        private static Object readField(Field field, Object target) {
            if (field == null || target == null) {
                return null;
            }
            try {
                return field.get(target);
            } catch (ReflectiveOperationException | RuntimeException failure) {
                return null;
            }
        }

        private static Field findField(Class<?> owner, String name) {
            for (Class<?> current = owner; current != null && current != Object.class; current = current.getSuperclass()) {
                try {
                    Field field = current.getDeclaredField(name);
                    field.setAccessible(true);
                    return field;
                } catch (NoSuchFieldException ignored) {
                    // Continue superclass walk.
                } catch (RuntimeException inaccessible) {
                    return null;
                }
            }
            return null;
        }

        private static Method findMethod(Class<?> owner, String name, Class<?>... params) {
            try {
                Method method = owner.getMethod(name, params);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException | RuntimeException ignored) {
                // Fall back to declared method search.
            }
            for (Class<?> current = owner; current != null && current != Object.class; current = current.getSuperclass()) {
                try {
                    Method method = current.getDeclaredMethod(name, params);
                    method.setAccessible(true);
                    return method;
                } catch (NoSuchMethodException ignored) {
                    // Continue superclass walk.
                } catch (RuntimeException inaccessible) {
                    return null;
                }
            }
            return null;
        }

        private static Method findInvalidateMethod(Class<?> owner) {
            for (Method method : owner.getMethods()) {
                if ("invalidate".equals(method.getName()) && method.getParameterCount() == 3) {
                    Class<?>[] params = method.getParameterTypes();
                    if (params[1] == Level.class && params[2] == BlockPos.class) {
                        method.setAccessible(true);
                        return method;
                    }
                }
            }
            return null;
        }

        private static void rethrowUnchecked(Throwable cause) {
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new RuntimeException(cause);
        }

        private record StaticRsAccess(
                Method getNodeFromBlockEntity,
                Object actionPerform
        ) {
        }

        private record NodeAccess(
                Method getLevel,
                Method getPos,
                Method getNetwork,
                Method update,
                Method canConduct,
                Method canReceive
        ) {
        }

        private record NetworkAccess(Method getLevel, Method getPosition, Method getNodeGraph) {
        }

        private record GraphAccess(Field network, Method invalidate) {
        }

        private record OperatorAccess(Field graph) {
        }
    }
}
