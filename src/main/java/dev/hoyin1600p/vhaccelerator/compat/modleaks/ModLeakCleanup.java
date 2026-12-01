package dev.hoyin1600p.vhaccelerator.compat.modleaks;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityLeaveWorldEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.eventbus.api.IEventBus;

/**
 * Common-side cleanup helpers and Forge event hooks for Piece 4 mod-specific
 * memory-leak fixes (Spark server plugin references, PneumaticCraft Drone and
 * ProgrammableController EventBus registrations).
 */
public final class ModLeakCleanup {
    private static final String PNC_DRONE_CLASS =
            "me.desht.pneumaticcraft.common.entity.drone.DroneEntity";

    private static volatile boolean pncDroneResolved;
    private static volatile Class<?> pncDroneClass;

    private static final Set<BlockEntity> TRACKED_PNC_CONTROLLERS =
            Collections.newSetFromMap(new WeakHashMap<>());

    private ModLeakCleanup() {
    }

    /**
     * Releases Spark's {@code ForgeServerSparkPlugin} references to the stopped
     * {@code MinecraftServer}, {@code SparkPlatform}, and permission map.
     *
     * @return {@code true} if at least one field was cleared
     */
    public static boolean clearSparkServerPlugin(Object plugin) {
        if (plugin == null) {
            return false;
        }
        boolean cleared = false;
        cleared |= clearReferenceField(plugin, "server", null);
        cleared |= clearReferenceField(plugin, "platform", null);
        cleared |= clearNonEmptyMapField(plugin, "registeredPermissions");
        if (cleared) {
            ModLeakFixMetrics.recordSparkPluginClear();
        }
        return cleared;
    }

    private static boolean clearReferenceField(Object target, String fieldName, Object replacement) {
        Field field = findField(target.getClass(), fieldName);
        if (field == null) {
            return false;
        }
        try {
            Object current = field.get(target);
            if (current == replacement) {
                return false;
            }
            field.set(target, replacement);
            return true;
        } catch (IllegalAccessException | RuntimeException failure) {
            VHAccelerator.LOGGER.debug(
                    "[VHA][ModLeaks] Could not clear {}.{}",
                    target.getClass().getName(),
                    fieldName,
                    failure
            );
            return false;
        }
    }

    private static boolean clearNonEmptyMapField(Object target, String fieldName) {
        Field field = findField(target.getClass(), fieldName);
        if (field == null) {
            return false;
        }
        try {
            Object current = field.get(target);
            if (!(current instanceof Map<?, ?> map) || map.isEmpty()) {
                return false;
            }
            field.set(target, Collections.emptyMap());
            return true;
        } catch (IllegalAccessException | RuntimeException failure) {
            VHAccelerator.LOGGER.debug(
                    "[VHA][ModLeaks] Could not clear map {}.{}",
                    target.getClass().getName(),
                    fieldName,
                    failure
            );
            return false;
        }
    }

    private static Field findField(Class<?> type, String name) {
        for (Class<?> cursor = type; cursor != null && cursor != Object.class; cursor = cursor.getSuperclass()) {
            try {
                Field field = cursor.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                // Walk superclass chain (e.g. Spark's ForgeSparkPlugin.platform).
            }
        }
        return null;
    }

    public static void trackPncControllerServerRegistration(BlockEntity controller) {
        if (controller == null) {
            return;
        }
        synchronized (TRACKED_PNC_CONTROLLERS) {
            TRACKED_PNC_CONTROLLERS.add(controller);
        }
        ModLeakFixMetrics.recordPncControllerServerRegister();
    }

    public static void onEntityLeaveWorld(EntityLeaveWorldEvent event) {
        if (!VHAcceleratorConfig.fixModMemoryLeaksEnabled()) {
            return;
        }
        if (event.getWorld() == null || event.getWorld().isClientSide()) {
            return;
        }
        Entity entity = event.getEntity();
        if (entity != null && isPncDrone(entity)) {
            MinecraftForge.EVENT_BUS.unregister(entity);
            ModLeakFixMetrics.recordPncDroneUnregister();
        }
    }

    public static void onWorldUnload(WorldEvent.Unload event) {
        if (!VHAcceleratorConfig.fixModMemoryLeaksEnabled()) {
            return;
        }
        LevelAccessor unloaded = event.getWorld();
        if (unloaded == null || unloaded.isClientSide()) {
            return;
        }
        unregisterTrackedPncControllersForLevel(unloaded, MinecraftForge.EVENT_BUS);
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        if (!VHAcceleratorConfig.fixModMemoryLeaksEnabled()) {
            return;
        }
        unregisterAllTrackedPncControllers(MinecraftForge.EVENT_BUS);
        ModLeakFixMetrics.logSummary("server_stopped");
    }

    static int unregisterTrackedPncControllersForLevel(LevelAccessor level, IEventBus bus) {
        List<BlockEntity> toUnregister = new ArrayList<>();
        synchronized (TRACKED_PNC_CONTROLLERS) {
            Iterator<BlockEntity> it = TRACKED_PNC_CONTROLLERS.iterator();
            while (it.hasNext()) {
                BlockEntity be = it.next();
                if (be == null || be.isRemoved() || be.getLevel() == null || be.getLevel() == level) {
                    if (be != null) {
                        toUnregister.add(be);
                    }
                    it.remove();
                }
            }
        }
        for (BlockEntity be : toUnregister) {
            bus.unregister(be);
            ModLeakFixMetrics.recordPncControllerUnloadUnregister();
        }
        return toUnregister.size();
    }

    static int unregisterAllTrackedPncControllers(IEventBus bus) {
        List<BlockEntity> toUnregister;
        synchronized (TRACKED_PNC_CONTROLLERS) {
            if (TRACKED_PNC_CONTROLLERS.isEmpty()) {
                return 0;
            }
            toUnregister = new ArrayList<>(TRACKED_PNC_CONTROLLERS);
            TRACKED_PNC_CONTROLLERS.clear();
        }
        for (BlockEntity be : toUnregister) {
            bus.unregister(be);
            ModLeakFixMetrics.recordPncControllerUnloadUnregister();
        }
        return toUnregister.size();
    }

    private static boolean isPncDrone(Entity entity) {
        if (!pncDroneResolved) {
            pncDroneClass = resolveOptionalClass(PNC_DRONE_CLASS);
            pncDroneResolved = true;
        }
        Class<?> cls = pncDroneClass;
        return cls != null && cls.isInstance(entity);
    }

    private static Class<?> resolveOptionalClass(String className) {
        try {
            return Class.forName(className, false, ModLeakCleanup.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError ignored) {
            return null;
        }
    }

    static void clearTrackedForTest() {
        synchronized (TRACKED_PNC_CONTROLLERS) {
            TRACKED_PNC_CONTROLLERS.clear();
        }
    }
}
