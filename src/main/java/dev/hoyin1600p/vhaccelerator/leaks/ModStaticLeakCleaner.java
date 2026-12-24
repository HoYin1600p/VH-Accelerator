package dev.hoyin1600p.vhaccelerator.leaks;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/**
 * Releases static fields in optional mods that keep a world or server reachable after it is gone.
 *
 * <p>Purely reflective: a mod that is absent, or a field that changed shape, is skipped. Collections
 * owned by the server thread are only touched from server-side events.</p>
 */
@Mod.EventBusSubscriber(modid = VHAccelerator.MOD_ID)
public final class ModStaticLeakCleaner {
    private static final String IE = "immersiveengineering";
    private static final String IE_WIRES = "blusunrize.immersiveengineering.api.wires.GlobalWireNetwork";
    private static final String IE_EVENTS = "blusunrize.immersiveengineering.common.EventHandler";
    private static final String BACKUPS = "ftbbackups2";
    private static final String BACKUPS_MAIN = "net.creeperhost.ftbbackups.FTBBackups";
    private static final String PAINTINGS = "immersive_paintings";
    private static final String PAINTINGS_MANAGER = "immersive_paintings.resources.ServerPaintingManager";
    private static final String DRACONIC = "draconicevolution";
    private static final String DRACONIC_SOUL = "com.brandon3055.draconicevolution.items.MobSoul";
    private static final String POWAH = "powah";
    private static final String POWAH_CABLES = "owmii.powah.block.cable.CableNet";
    private static final String BOTANIA = "botania";
    private static final String BOTANIA_INTERCEPTOR =
            "vazkii.botania.common.block.tile.string.TileRedStringInterceptor";
    private static final String CREATE = "create";
    private static final String CREATE_GRIP = "com.simibubi.create.content.equipment.extendoGrip.ExtendoGripItem";
    private static final String ARCHITECTURY = "architectury";
    private static final String ARCHITECTURY_NETWORK = "dev.architectury.networking.forge.NetworkManagerImpl";
    private static final String SUPPLEMENTARIES = "supplementaries";
    private static final String SUPPLEMENTARIES_CACHE =
            "net.mehvahdjukaar.supplementaries.client.renderers.CapturedMobCache";

    private static final ModStaticLeakCleaner INSTANCE =
            new ModStaticLeakCleaner(ModStaticLeakCleaner::isModLoaded, ModStaticLeakCleaner::findClass);

    private final Predicate<String> modLoaded;
    private final Function<String, Class<?>> classLookup;
    private final Map<String, Optional<Field>> fields = new ConcurrentHashMap<>();
    private final Map<String, Optional<Method>> methods = new ConcurrentHashMap<>();
    private final Map<Class<?>, Optional<Field>> levelFields = new ConcurrentHashMap<>();
    private final Set<String> logged = ConcurrentHashMap.newKeySet();

    ModStaticLeakCleaner(Predicate<String> modLoaded, Function<String, Class<?>> classLookup) {
        this.modLoaded = modLoaded;
        this.classLookup = classLookup;
    }

    @SubscribeEvent
    public static void onWorldUnload(WorldEvent.Unload event) {
        if (!VHAcceleratorConfig.fixModMemoryLeaksEnabled() || event.getWorld() == null) {
            return;
        }
        if (event.getWorld() instanceof ServerLevel level) {
            INSTANCE.serverLevelUnload(level, level.dimension(), level.dimension().location());
        } else if (event.getWorld().isClientSide()) {
            INSTANCE.clientLevelUnload(event.getWorld());
        }
    }

    /** Lowest priority, so a mod's own stop handling still sees its server reference. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onServerStopped(ServerStoppedEvent event) {
        if (VHAcceleratorConfig.fixModMemoryLeaksEnabled()) {
            INSTANCE.serverStopped();
        }
    }

    @Mod.EventBusSubscriber(modid = VHAccelerator.MOD_ID, value = Dist.CLIENT)
    public static final class ClientHooks {
        private ClientHooks() {
        }

        @SubscribeEvent
        public static void onLoggedOut(ClientPlayerNetworkEvent.LoggedOutEvent event) {
            if (VHAcceleratorConfig.fixModMemoryLeaksEnabled()) {
                INSTANCE.clientDisconnect();
            }
        }
    }

    void clientLevelUnload(Object level) {
        if (read(IE, IE_WIRES, "lastClientWorld") == level) {
            clearIeClientNetwork();
        }
        clearContainer(DRACONIC, DRACONIC_SOUL, "renderEntityMap");
        removeInLevel(BOTANIA, BOTANIA_INTERCEPTOR, "interceptors", level);
        invoke(SUPPLEMENTARIES, SUPPLEMENTARIES_CACHE, "unloadLevel");
    }

    void clientDisconnect() {
        clearIeClientNetwork();
        clearContainer(DRACONIC, DRACONIC_SOUL, "renderEntityMap");
        invoke(SUPPLEMENTARIES, SUPPLEMENTARIES_CACHE, "unloadLevel");
    }

    void serverLevelUnload(Object level, Object dimension, Object dimensionId) {
        removeInLevel(IE, IE_EVENTS, "crusherMap", level);
        removeInLevel(BOTANIA, BOTANIA_INTERCEPTOR, "interceptors", level);
        if (read(POWAH, POWAH_CABLES, "loadedCables") instanceof Map<?, ?> cables) {
            try {
                if (cables.keySet().removeIf(key -> key == level
                        || Objects.equals(key, dimension)
                        || Objects.equals(key, dimensionId))) {
                    logCleared(POWAH_CABLES, "loadedCables");
                }
            } catch (RuntimeException failure) {
                logFailure(POWAH_CABLES, "loadedCables", failure);
            }
        }
    }

    void serverStopped() {
        clearContainer(IE, IE_EVENTS, "crusherMap");
        nullField(BACKUPS, BACKUPS_MAIN, "minecraftServer");
        nullField(PAINTINGS, PAINTINGS_MANAGER, "server");
        clearContainer(POWAH, POWAH_CABLES, "loadedCables");
        clearContainer(BOTANIA, BOTANIA_INTERCEPTOR, "interceptors");
        nullField(CREATE, CREATE_GRIP, "lastActiveDamageSource");
        clearContainer(ARCHITECTURY, ARCHITECTURY_NETWORK, "clientReceivables");
    }

    private void clearIeClientNetwork() {
        nullField(IE, IE_WIRES, "lastClientWorld");
        nullField(IE, IE_WIRES, "lastClientNet");
    }

    private Object read(String modId, String className, String fieldName) {
        Field field = field(modId, className, fieldName);
        if (field == null) {
            return null;
        }
        try {
            return field.get(null);
        } catch (IllegalAccessException | RuntimeException | LinkageError failure) {
            logFailure(className, fieldName, failure);
            return null;
        }
    }

    private void nullField(String modId, String className, String fieldName) {
        Field field = field(modId, className, fieldName);
        if (field == null) {
            return;
        }
        try {
            if (field.get(null) != null) {
                field.set(null, null);
                logCleared(className, fieldName);
            }
        } catch (IllegalAccessException | RuntimeException | LinkageError failure) {
            logFailure(className, fieldName, failure);
        }
    }

    /** Clears a map, collection or Guava {@code Multimap} held in a static field. */
    private void clearContainer(String modId, String className, String fieldName) {
        Object container = read(modId, className, fieldName);
        try {
            if (container instanceof Map<?, ?> map) {
                if (!map.isEmpty()) {
                    map.clear();
                    logCleared(className, fieldName);
                }
            } else if (container instanceof Collection<?> collection) {
                if (!collection.isEmpty()) {
                    collection.clear();
                    logCleared(className, fieldName);
                }
            } else if (container instanceof com.google.common.collect.Multimap<?, ?> multimap) {
                if (!multimap.isEmpty()) {
                    multimap.clear();
                    logCleared(className, fieldName);
                }
            }
        } catch (RuntimeException failure) {
            logFailure(className, fieldName, failure);
        }
    }

    /** Removes the entries of a map or collection that belong to the given level. */
    private void removeInLevel(String modId, String className, String fieldName, Object level) {
        Object container = read(modId, className, fieldName);
        try {
            boolean removed = false;
            if (container instanceof Map<?, ?> map) {
                removed = map.entrySet().removeIf(
                        entry -> belongsTo(entry.getKey(), level) || belongsTo(entry.getValue(), level));
            } else if (container instanceof Collection<?> collection) {
                removed = collection.removeIf(element -> belongsTo(element, level));
            }
            if (removed) {
                logCleared(className, fieldName);
            }
        } catch (RuntimeException failure) {
            logFailure(className, fieldName, failure);
        }
    }

    private boolean belongsTo(Object candidate, Object level) {
        if (candidate == null) {
            return false;
        }
        if (candidate == level) {
            return true;
        }
        if (candidate instanceof BlockEntity blockEntity) {
            return blockEntity.getLevel() == level;
        }
        Field field = levelFields
                .computeIfAbsent(candidate.getClass(), type -> Optional.ofNullable(findLevelField(type)))
                .orElse(null);
        if (field == null) {
            return false;
        }
        try {
            return field.get(candidate) == level;
        } catch (IllegalAccessException | RuntimeException failure) {
            return false;
        }
    }

    private static Field findLevelField(Class<?> type) {
        for (Class<?> cursor = type; cursor != null && cursor != Object.class; cursor = cursor.getSuperclass()) {
            try {
                Field field = cursor.getDeclaredField("level");
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                // Continue up the superclass chain.
            } catch (RuntimeException | LinkageError failure) {
                return null;
            }
        }
        return null;
    }

    private Field field(String modId, String className, String fieldName) {
        if (!modLoaded.test(modId)) {
            return null;
        }
        return fields.computeIfAbsent(className + '#' + fieldName, key -> {
            try {
                Class<?> type = classLookup.apply(className);
                if (type == null) {
                    return Optional.empty();
                }
                Field field = type.getDeclaredField(fieldName);
                if (!Modifier.isStatic(field.getModifiers())) {
                    return Optional.empty();
                }
                field.setAccessible(true);
                return Optional.of(field);
            } catch (NoSuchFieldException | RuntimeException | LinkageError failure) {
                logFailure(className, fieldName, failure);
                return Optional.empty();
            }
        }).orElse(null);
    }

    private void invoke(String modId, String className, String methodName) {
        if (!modLoaded.test(modId)) {
            return;
        }
        Method method = methods.computeIfAbsent(className + '#' + methodName, key -> {
            try {
                Class<?> type = classLookup.apply(className);
                if (type == null) {
                    return Optional.empty();
                }
                Method found = type.getDeclaredMethod(methodName);
                if (!Modifier.isStatic(found.getModifiers())) {
                    return Optional.empty();
                }
                found.setAccessible(true);
                return Optional.of(found);
            } catch (NoSuchMethodException | RuntimeException | LinkageError failure) {
                logFailure(className, methodName, failure);
                return Optional.empty();
            }
        }).orElse(null);
        if (method == null) {
            return;
        }
        try {
            method.invoke(null);
            logCleared(className, methodName);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logFailure(className, methodName, failure);
        }
    }

    /** One line per target for the whole session. */
    private void logCleared(String className, String member) {
        if (logged.add(className + '#' + member)) {
            VHAccelerator.LOGGER.debug("[VHA][ModLeaks] Released static reference {}.{}", className, member);
        }
    }

    private void logFailure(String className, String member, Throwable failure) {
        if (logged.add("failed:" + className + '#' + member)) {
            VHAccelerator.LOGGER.debug(
                    "[VHA][ModLeaks] Skipped {}.{}: {}", className, member, failure.toString());
        }
    }

    private static boolean isModLoaded(String modId) {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded(modId);
    }

    private static Class<?> findClass(String className) {
        try {
            return Class.forName(className, false, ModStaticLeakCleaner.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError absent) {
            return null;
        }
    }
}
