package dev.hoyin1600p.vhaccelerator.compat.modleaks;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Reflection-based lifecycle guard for {@code vaultintegrations} {@code AltarConduitNode}
 * (verified on 1.0.16-1.0.22) fixing AE2 {@code Grid} / {@code IManagedGridNode} leaks on RS
 * network invalidation, chunk unload, and orphan node updates, while preventing unnecessary AE2
 * {@code Grid} allocation on RS-linked or unbound conduits.
 *
 * <p>Note: {@code ModLeakFixMetrics} counts live AE2 {@code IManagedGridNode}s destroyed by VHA
 * (including chunk-unload cleanups on AE2-linked conduits), not normal {@code disconnect()} block
 * breaks where {@code AltarConduitNode} already destroyed its node.</p>
 */
public final class VaultIntegrationsAltarConduitFix {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    private static final String RS_API_CLASS = "com.refinedmods.refinedstorage.apiimpl.API";
    static final long SETUP_AE_FAILURE_BACKOFF_NANOS = 5_000_000_000L;
    private static final Set<String> LOGGED_FAILURES = ConcurrentHashMap.newKeySet();
    private static final Map<Object, Long> SETUP_AE_FAILURE_UNTIL =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile boolean anySetupAeFailure;

    private static final ClassValue<NodeReflection> NODE_REFLECTION = new ClassValue<>() {
        @Override
        protected NodeReflection computeValue(Class<?> type) {
            return new NodeReflection(type);
        }
    };

    private static final ClassValue<Optional<Method>> DESTROY_METHOD = new ClassValue<>() {
        @Override
        protected Optional<Method> computeValue(Class<?> type) {
            return Optional.ofNullable(findZeroArgMethod(type, "destroy"));
        }
    };

    private static final ClassValue<Optional<Method>> GET_NODE_METHOD = new ClassValue<>() {
        @Override
        protected Optional<Method> computeValue(Class<?> type) {
            return Optional.ofNullable(findZeroArgMethod(type, "getNode"));
        }
    };

    private static final ClassValue<Optional<Method>> GET_AE_CONTROLLER_METHOD = new ClassValue<>() {
        @Override
        protected Optional<Method> computeValue(Class<?> type) {
            return Optional.ofNullable(findZeroArgMethod(type, "getAEController"));
        }
    };

    private static volatile RsRemoveNodeHandle rsRemoveNodeHandle;
    private static volatile boolean rsRemoveNodeResolved;

    private VaultIntegrationsAltarConduitFix() {
    }

    /**
     * Destroys any live AE2 {@code IManagedGridNode} stored on {@code conduitNode},
     * always clears {@code aeNode} and {@code aeConnection}, and increments leak-fix metrics only
     * when a live node was actually destroyed. Strictly idempotent; returns {@code true} only when
     * a live {@code aeNode} was destroyed.
     */
    public static boolean destroyAeNode(Object conduitNode) {
        if (conduitNode == null) {
            return false;
        }
        try {
            NodeReflection ref = NODE_REFLECTION.get(conduitNode.getClass());
            if (ref.aeNodeField == null) {
                return false;
            }
            Object aeNode = ref.aeNodeField.get(conduitNode);
            if (aeNode == null) {
                if (ref.aeConnectionField != null && ref.aeConnectionField.get(conduitNode) != null) {
                    ref.aeConnectionField.set(conduitNode, null);
                }
                return false;
            }
            Boolean liveState = probeAeNodeLive(aeNode);
            boolean destroyed = false;
            try {
                if (liveState != Boolean.FALSE) {
                    destroyed = invokeDestroy(aeNode);
                }
            } finally {
                clearAeReferences(conduitNode, ref);
            }
            if (liveState == Boolean.TRUE && destroyed) {
                ModLeakFixMetrics.recordVaultIntegrationsAltarConduitGridDestroyed();
                return true;
            }
            return false;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logFailureOnce("destroyAeNode", failure);
            return false;
        }
    }

    /**
     * Guard invoked at {@code AltarConduitNode.setupAE(Level, BlockPos)} HEAD.
     * Destroys any existing {@code aeNode} first, then cancels {@code setupAE} unless a live,
     * loaded, non-removed {@code AltarConduitBlockEntity} currently resolves an AE2 controller.
     */
    public static boolean shouldCancelSetupAE(Object conduitNode, Level level, BlockPos pos) {
        return shouldCancelSetupAE(conduitNode, level, pos, LIVE_BRIDGE);
    }

    static boolean shouldCancelSetupAE(Object conduitNode, Object level, Object pos, LevelBridge bridge) {
        if (conduitNode == null) {
            return false;
        }
        destroyAeNode(conduitNode);
        if (level == null || bridge.isClientSide(level) || pos == null || !bridge.isLoaded(level, pos)) {
            return true;
        }
        try {
            NodeReflection ref = NODE_REFLECTION.get(conduitNode.getClass());
            Object be = bridge.getBlockEntity(level, pos);
            if (be == null) {
                be = readField(conduitNode, ref.altarConduitField);
            }
            if (be == null || bridge.isRemoved(be) || !ref.isAltarConduit(be)) {
                return true;
            }
            Boolean hasController = hasAeController(be);
            if (hasController == null) {
                // Fail-safe: reflection could not verify controller status, so do not break AE2 conduits.
                return false;
            }
            return !hasController;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logFailureOnce("shouldCancelSetupAE", failure);
            return false;
        }
    }

    /**
     * Guard invoked at {@code AltarConduitNode.updateAEConnections()} HEAD.
     * Lazily recreates {@code aeNode} when an AE2-linked conduit has no active AE2 node
     * (for example after chunk reload, delayed controller load, or RS-to-AE2 controller swap).
     */
    public static void ensureAeNodeForUpdate(Object conduitNode) {
        ensureAeNodeForUpdate(conduitNode, LIVE_BRIDGE, System.nanoTime());
    }

    static void ensureAeNodeForUpdate(Object conduitNode, LevelBridge bridge) {
        ensureAeNodeForUpdate(conduitNode, bridge, System.nanoTime());
    }

    static void ensureAeNodeForUpdate(Object conduitNode, LevelBridge bridge, long nowNanos) {
        if (conduitNode == null) {
            return;
        }
        try {
            NodeReflection ref = NODE_REFLECTION.get(conduitNode.getClass());
            if (ref.aeNodeField == null
                    || ref.setupAeMethod == null
                    || ref.levelField == null
                    || ref.posField == null) {
                return;
            }
            if (ref.aeNodeField.get(conduitNode) != null) {
                return;
            }
            if (isSetupAeBackingOff(conduitNode, nowNanos)) {
                return;
            }
            Object level = ref.levelField.get(conduitNode);
            Object pos = ref.posField.get(conduitNode);
            if (!bridge.isServerLevel(level) || pos == null || !bridge.isLoaded(level, pos)) {
                return;
            }
            Object be = bridge.getBlockEntity(level, pos);
            if (be == null || bridge.isRemoved(be) || !ref.isAltarConduit(be)) {
                return;
            }
            if (Boolean.TRUE.equals(hasAeController(be))) {
                try {
                    ref.setupAeMethod.invoke(conduitNode, level, pos);
                    if (anySetupAeFailure) {
                        SETUP_AE_FAILURE_UNTIL.remove(conduitNode);
                    }
                } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                    recordSetupAeFailure(conduitNode, nowNanos);
                    logFailureOnce("ensureAeNodeForUpdate", failure);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logFailureOnce("ensureAeNodeForUpdate", failure);
        }
    }

    /**
     * Guard invoked in {@code AltarConduitNode.onDisconnected(INetwork)} immediately after
     * {@code super.onDisconnected(network)}. Returns {@code true} when the conduit block entity
     * is still loaded and live, skipping the bogus {@code NetworkNodeManager.removeNode(pos)}
     * call that triggers the RS reconnect/invalidation loop.
     */
    public static boolean shouldSkipRemoveNodeOnDisconnect(Object conduitNode) {
        return shouldSkipRemoveNodeOnDisconnect(conduitNode, LIVE_BRIDGE);
    }

    static boolean shouldSkipRemoveNodeOnDisconnect(Object conduitNode, LevelBridge bridge) {
        if (conduitNode == null) {
            return false;
        }
        try {
            NodeReflection ref = NODE_REFLECTION.get(conduitNode.getClass());
            if (ref.levelField == null || ref.posField == null) {
                return false;
            }
            Object level = ref.levelField.get(conduitNode);
            Object pos = ref.posField.get(conduitNode);
            if (!bridge.isServerLevel(level) || pos == null || !bridge.isLoaded(level, pos)) {
                return false;
            }
            Object be = bridge.getBlockEntity(level, pos);
            return be != null && !bridge.isRemoved(be) && ref.isAltarConduit(be);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logFailureOnce("shouldSkipRemoveNodeOnDisconnect", failure);
            return false;
        }
    }

    /**
     * Guard invoked at {@code AltarConduitNode.update()} HEAD.
     * Destroys {@code aeNode} and releases {@code altarConduit} on chunk unload without touching
     * unloaded chunks, and removes orphaned RS nodes whose block entity is gone or removed.
     */
    public static boolean handleUnloadedOrOrphanUpdate(Object conduitNode) {
        return handleUnloadedOrOrphanUpdate(conduitNode, LIVE_BRIDGE);
    }

    static boolean handleUnloadedOrOrphanUpdate(Object conduitNode, LevelBridge bridge) {
        if (conduitNode == null) {
            return false;
        }
        try {
            NodeReflection ref = NODE_REFLECTION.get(conduitNode.getClass());
            if (ref.levelField == null || ref.posField == null) {
                return false;
            }
            Object level = ref.levelField.get(conduitNode);
            Object pos = ref.posField.get(conduitNode);
            if (!bridge.isServerLevel(level) || !bridge.isServerThread(level) || pos == null) {
                return false;
            }
            if (!bridge.isLoaded(level, pos)) {
                destroyAeNode(conduitNode);
                clearAltarConduit(conduitNode, ref);
                return true;
            }
            Object be = bridge.getBlockEntity(level, pos);
            if (be == null || bridge.isRemoved(be) || !ref.isAltarConduit(be)) {
                destroyAeNode(conduitNode);
                clearAltarConduit(conduitNode, ref);
                bridge.removeNetworkNode(conduitNode, level, pos);
                return true;
            }
            return false;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logFailureOnce("handleUnloadedOrOrphanUpdate", failure);
            return false;
        }
    }

    private static Boolean probeAeNodeLive(Object aeNode) {
        try {
            Optional<Method> getNode = GET_NODE_METHOD.get(aeNode.getClass());
            if (getNode.isEmpty()) {
                return Boolean.TRUE;
            }
            return getNode.get().invoke(aeNode) != null ? Boolean.TRUE : Boolean.FALSE;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logFailureOnce("IManagedGridNode.getNode", failure);
            return null;
        }
    }

    private static void clearAeReferences(Object conduitNode, NodeReflection ref) {
        try {
            if (ref.aeNodeField != null) {
                ref.aeNodeField.set(conduitNode, null);
            }
            if (ref.aeConnectionField != null) {
                ref.aeConnectionField.set(conduitNode, null);
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            logFailureOnce("clearAeReferences", failure);
        }
    }

    private static boolean invokeDestroy(Object aeNode) throws ReflectiveOperationException {
        Optional<Method> method = DESTROY_METHOD.get(aeNode.getClass());
        if (method.isEmpty()) {
            logFailureOnce("IManagedGridNode.destroy lookup",
                    new NoSuchMethodException(aeNode.getClass().getName() + "#destroy()"));
            return false;
        }
        method.get().invoke(aeNode);
        return true;
    }

    private static boolean isSetupAeBackingOff(Object conduitNode, long nowNanos) {
        if (!anySetupAeFailure) {
            return false;
        }
        synchronized (SETUP_AE_FAILURE_UNTIL) {
            Long retryAtNanos = SETUP_AE_FAILURE_UNTIL.get(conduitNode);
            if (retryAtNanos == null) {
                return false;
            }
            if (retryAtNanos - nowNanos > 0L) {
                return true;
            }
            SETUP_AE_FAILURE_UNTIL.remove(conduitNode);
            return false;
        }
    }

    private static void recordSetupAeFailure(Object conduitNode, long nowNanos) {
        anySetupAeFailure = true;
        SETUP_AE_FAILURE_UNTIL.put(conduitNode, nowNanos + SETUP_AE_FAILURE_BACKOFF_NANOS);
    }

    private static Boolean hasAeController(Object blockEntity) throws ReflectiveOperationException {
        Optional<Method> method = GET_AE_CONTROLLER_METHOD.get(blockEntity.getClass());
        if (method.isEmpty()) {
            logFailureOnce("AltarConduitBlockEntity.getAEController lookup",
                    new NoSuchMethodException(blockEntity.getClass().getName() + "#getAEController()"));
            return null;
        }
        Object result = method.get().invoke(blockEntity);
        if (result instanceof Optional<?> optional) {
            return optional.isPresent();
        }
        return null;
    }

    private static Object readField(Object target, Field field) throws IllegalAccessException {
        return field == null ? null : field.get(target);
    }

    private static void clearAltarConduit(Object conduitNode, NodeReflection ref) throws IllegalAccessException {
        if (ref.altarConduitField != null && ref.altarConduitField.get(conduitNode) != null) {
            ref.altarConduitField.set(conduitNode, null);
        }
    }

    private static void removeRsNetworkNode(Object conduitNode, ServerLevel serverLevel, BlockPos pos) {
        try {
            RsRemoveNodeHandle handle = resolveRsRemoveNodeHandle(conduitNode);
            if (handle == null) {
                return;
            }
            Object api = handle.instanceMethod.invoke(null);
            if (api == null) {
                return;
            }
            Object manager = handle.getManagerMethod.invoke(api, serverLevel);
            if (manager != null) {
                handle.removeNodeMethod.invoke(manager, pos);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logFailureOnce("removeRsNetworkNode", failure);
        }
    }

    private static RsRemoveNodeHandle resolveRsRemoveNodeHandle(Object conduitNode) {
        if (rsRemoveNodeResolved) {
            return rsRemoveNodeHandle;
        }
        ClassLoader loader = conduitNode != null && conduitNode.getClass().getClassLoader() != null
                ? conduitNode.getClass().getClassLoader()
                : VaultIntegrationsAltarConduitFix.class.getClassLoader();
        try {
            Class<?> apiClass = Class.forName(RS_API_CLASS, false, loader);
            Method instanceMethod = apiClass.getMethod("instance");
            Class<?> irsapiClass = instanceMethod.getReturnType();
            Method getManagerMethod = irsapiClass.getMethod("getNetworkNodeManager", ServerLevel.class);
            Class<?> managerClass = getManagerMethod.getReturnType();
            Method removeNodeMethod = managerClass.getMethod("removeNode", BlockPos.class);
            RsRemoveNodeHandle resolved = new RsRemoveNodeHandle(instanceMethod, getManagerMethod, removeNodeMethod);
            rsRemoveNodeHandle = resolved;
            rsRemoveNodeResolved = true;
            return resolved;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            rsRemoveNodeResolved = true;
            logFailureOnce("resolveRsRemoveNodeHandle", failure);
            return null;
        }
    }

    private static Field findField(Class<?> type, String name) {
        for (Class<?> cursor = type; cursor != null && cursor != Object.class; cursor = cursor.getSuperclass()) {
            try {
                Field field = cursor.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                // Walk superclass chain (e.g. NetworkNode.level / NetworkNode.pos).
            }
        }
        return null;
    }

    private static Method findZeroArgMethod(Class<?> type, String name) {
        Method ifaceMethod = findPublicInterfaceZeroArgMethod(type, name);
        if (ifaceMethod != null) {
            return ifaceMethod;
        }
        for (Class<?> cursor = type; cursor != null && cursor != Object.class; cursor = cursor.getSuperclass()) {
            try {
                Method method = cursor.getDeclaredMethod(name);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException ignored) {
                // Continue walking hierarchy.
            }
        }
        return null;
    }

    private static Method findPublicInterfaceZeroArgMethod(Class<?> type, String name) {
        for (Class<?> cursor = type; cursor != null && cursor != Object.class; cursor = cursor.getSuperclass()) {
            for (Class<?> iface : cursor.getInterfaces()) {
                Method found = findPublicInterfaceZeroArgMethodRecursive(iface, name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static Method findPublicInterfaceZeroArgMethodRecursive(Class<?> iface, String name) {
        if (Modifier.isPublic(iface.getModifiers())) {
            try {
                return iface.getMethod(name);
            } catch (NoSuchMethodException ignored) {
                // Check super-interfaces.
            }
        }
        for (Class<?> parent : iface.getInterfaces()) {
            Method found = findPublicInterfaceZeroArgMethodRecursive(parent, name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static Method findSetupAeMethod(Class<?> type) {
        for (Class<?> cursor = type; cursor != null && cursor != Object.class; cursor = cursor.getSuperclass()) {
            try {
                Method exact = cursor.getDeclaredMethod("setupAE", Level.class, BlockPos.class);
                exact.setAccessible(true);
                return exact;
            } catch (NoSuchMethodException ignored) {
                // Fall back to two-arg setupAE for pure-Java test doubles without MC types.
                for (Method candidate : cursor.getDeclaredMethods()) {
                    if ("setupAE".equals(candidate.getName()) && candidate.getParameterCount() == 2) {
                        candidate.setAccessible(true);
                        return candidate;
                    }
                }
            }
        }
        return null;
    }

    private static void logFailureOnce(String operation, Throwable failure) {
        if (LOGGED_FAILURES.add(operation)) {
            LOGGER.warn("[VHA][ModLeaks] VaultIntegrations AltarConduit reflection guard failed during {}; "
                    + "suppressing further warnings for this operation", operation, failure);
        }
    }

    static void resetForTest() {
        LOGGED_FAILURES.clear();
        SETUP_AE_FAILURE_UNTIL.clear();
        anySetupAeFailure = false;
        rsRemoveNodeHandle = null;
        rsRemoveNodeResolved = false;
    }

    private static final class NodeReflection {
        final Field aeNodeField;
        final Field aeConnectionField;
        final Field altarConduitField;
        final Field levelField;
        final Field posField;
        final Method setupAeMethod;
        final Class<?> altarConduitType;

        NodeReflection(Class<?> type) {
            this.aeNodeField = findField(type, "aeNode");
            this.aeConnectionField = findField(type, "aeConnection");
            this.altarConduitField = findField(type, "altarConduit");
            this.levelField = findField(type, "level");
            this.posField = findField(type, "pos");
            this.setupAeMethod = findSetupAeMethod(type);
            this.altarConduitType = this.altarConduitField != null ? this.altarConduitField.getType() : null;
        }

        boolean isAltarConduit(Object candidate) {
            if (candidate == null) {
                return false;
            }
            if (altarConduitType != null && altarConduitType != Object.class) {
                return altarConduitType.isInstance(candidate);
            }
            return GET_AE_CONTROLLER_METHOD.get(candidate.getClass()).isPresent();
        }
    }

    private record RsRemoveNodeHandle(Method instanceMethod, Method getManagerMethod, Method removeNodeMethod) {
    }

    interface LevelBridge {
        boolean isServerLevel(Object level);

        default boolean isServerThread(Object level) {
            return true;
        }

        boolean isClientSide(Object level);

        boolean isLoaded(Object level, Object pos);

        Object getBlockEntity(Object level, Object pos);

        boolean isRemoved(Object blockEntity);

        void removeNetworkNode(Object conduitNode, Object level, Object pos);
    }

    private static final LevelBridge LIVE_BRIDGE = new LevelBridge() {
        @Override
        public boolean isServerLevel(Object level) {
            return level instanceof ServerLevel;
        }

        @Override
        public boolean isServerThread(Object level) {
            return level instanceof ServerLevel serverLevel
                    && serverLevel.getServer() != null
                    && serverLevel.getServer().isSameThread();
        }

        @Override
        public boolean isClientSide(Object level) {
            return !(level instanceof Level mcLevel) || mcLevel.isClientSide;
        }

        @Override
        public boolean isLoaded(Object level, Object pos) {
            return level instanceof Level mcLevel && pos instanceof BlockPos blockPos && mcLevel.isLoaded(blockPos);
        }

        @Override
        public Object getBlockEntity(Object level, Object pos) {
            return level instanceof Level mcLevel && pos instanceof BlockPos blockPos
                    ? mcLevel.getBlockEntity(blockPos)
                    : null;
        }

        @Override
        public boolean isRemoved(Object blockEntity) {
            return !(blockEntity instanceof BlockEntity be) || be.isRemoved();
        }

        @Override
        public void removeNetworkNode(Object conduitNode, Object level, Object pos) {
            if (level instanceof ServerLevel serverLevel && pos instanceof BlockPos blockPos) {
                removeRsNetworkNode(conduitNode, serverLevel, blockPos);
            }
        }
    };
}
