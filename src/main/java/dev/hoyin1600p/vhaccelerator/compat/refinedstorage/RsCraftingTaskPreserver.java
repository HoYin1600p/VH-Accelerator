package dev.hoyin1600p.vhaccelerator.compat.refinedstorage;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Preserves pending Refined Storage crafting tasks ({@code tasksToRead} and {@code tasksToAdd})
 * during {@code CraftingManager.writeToNbt(CompoundTag)} so world saves before the next controller
 * tick do not silently drop queued or unread autocrafting jobs.
 */
public final class RsCraftingTaskPreserver {
    public static final String NBT_TASKS = "Tasks";
    public static final String NBT_TASK_TYPE = "Type";
    public static final String NBT_TASK_DATA = "Task";
    public static final String NBT_TASK_ID = "Id";

    private static final Logger LOGGER = LogManager.getLogger();

    private static final ClassValue<ManagerAccess> MANAGER_ACCESS = new ClassValue<>() {
        @Override
        protected ManagerAccess computeValue(Class<?> type) {
            return new ManagerAccess(
                    findField(type, "tasksToRead"),
                    findField(type, "tasksToAdd")
            );
        }
    };

    private static final ClassValue<TaskAccess> TASK_ACCESS = new ClassValue<>() {
        @Override
        protected TaskAccess computeValue(Class<?> type) {
            return new TaskAccess(
                    findMethod(type, "getId"),
                    findMethod(type, "getPattern"),
                    findMethod(type, "writeToNbt", CompoundTag.class)
            );
        }
    };

    private static final ClassValue<PatternAccess> PATTERN_ACCESS = new ClassValue<>() {
        @Override
        protected PatternAccess computeValue(Class<?> type) {
            return new PatternAccess(findMethod(type, "getCraftingTaskFactoryId"));
        }
    };

    private RsCraftingTaskPreserver() {
    }

    /**
     * Appends any unconsumed {@code tasksToRead} entries and serialized {@code tasksToAdd} entries
     * from {@code craftingManager} into {@code savedTag}'s {@code "Tasks"} list without duplicating
     * already-present task UUIDs.
     */
    public static void appendPendingTasks(Object craftingManager, CompoundTag savedTag) {
        if (craftingManager == null || savedTag == null) {
            return;
        }
        ManagerAccess access = MANAGER_ACCESS.get(craftingManager.getClass());
        ListTag tasksToRead = access.readTasksToRead(craftingManager);
        Collection<?> tasksToAdd = access.readTasksToAdd(craftingManager);

        boolean hasUnread = tasksToRead != null && !tasksToRead.isEmpty();
        boolean hasQueued = tasksToAdd != null && !tasksToAdd.isEmpty();
        if (!hasUnread && !hasQueued) {
            return;
        }

        ListTag tasksList;
        boolean newlyCreated = false;
        if (savedTag.contains(NBT_TASKS, Tag.TAG_LIST)) {
            tasksList = savedTag.getList(NBT_TASKS, Tag.TAG_COMPOUND);
        } else {
            tasksList = new ListTag();
            newlyCreated = true;
        }

        Set<UUID> seenIds = collectTaskIds(tasksList);

        if (hasUnread) {
            appendUnreadTasks(tasksToRead, tasksList, seenIds);
        }
        if (hasQueued) {
            appendQueuedTasks(tasksToAdd, tasksList, seenIds);
        }

        if (newlyCreated && !tasksList.isEmpty()) {
            savedTag.put(NBT_TASKS, tasksList);
        }
    }

    private static Set<UUID> collectTaskIds(ListTag existing) {
        Set<UUID> ids = new HashSet<>(Math.max(4, existing.size() * 2));
        for (int i = 0; i < existing.size(); i++) {
            Tag raw = existing.get(i);
            if (raw instanceof CompoundTag entry) {
                UUID id = extractTaskId(entry);
                if (id != null) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }

    private static void appendUnreadTasks(ListTag tasksToRead, ListTag target, Set<UUID> seenIds) {
        for (int i = 0; i < tasksToRead.size(); i++) {
            Tag raw = tasksToRead.get(i);
            if (!(raw instanceof CompoundTag entry)) {
                continue;
            }
            UUID id = extractTaskId(entry);
            if (id != null && !seenIds.add(id)) {
                continue;
            }
            target.add(entry.copy());
        }
    }

    private static void appendQueuedTasks(Collection<?> tasksToAdd, ListTag target, Set<UUID> seenIds) {
        Object[] snapshot = tasksToAdd.toArray();
        for (Object task : snapshot) {
            if (task == null) {
                continue;
            }
            try {
                TaskAccess taskAccess = TASK_ACCESS.get(task.getClass());
                UUID id = taskAccess.getId(task);
                if (id != null && seenIds.contains(id)) {
                    continue;
                }
                Object pattern = taskAccess.getPattern(task);
                if (pattern == null) {
                    continue;
                }
                Object factoryId = PATTERN_ACCESS.get(pattern.getClass()).getFactoryId(pattern);
                if (factoryId == null) {
                    continue;
                }
                CompoundTag taskData = taskAccess.writeToNbt(task, new CompoundTag());
                if (taskData == null) {
                    continue;
                }
                if (id == null && taskData.hasUUID(NBT_TASK_ID)) {
                    id = taskData.getUUID(NBT_TASK_ID);
                }
                if (id != null && !seenIds.add(id)) {
                    continue;
                }
                CompoundTag entry = new CompoundTag();
                entry.putString(NBT_TASK_TYPE, factoryId.toString());
                entry.put(NBT_TASK_DATA, taskData);
                target.add(entry);
            } catch (Throwable failure) {
                LOGGER.debug("Skipping queued Refined Storage crafting task during save preservation", failure);
            }
        }
    }

    private static UUID extractTaskId(CompoundTag entry) {
        if (!entry.contains(NBT_TASK_DATA, Tag.TAG_COMPOUND)) {
            return null;
        }
        CompoundTag taskData = entry.getCompound(NBT_TASK_DATA);
        return taskData.hasUUID(NBT_TASK_ID) ? taskData.getUUID(NBT_TASK_ID) : null;
    }

    private static Field findField(Class<?> owner, String name) {
        for (Class<?> current = owner; current != null && current != Object.class; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                // Keep walking superclass chain.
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
            // Fall back to declared method walk for package-private/private implementations.
        }
        for (Class<?> current = owner; current != null && current != Object.class; current = current.getSuperclass()) {
            try {
                Method method = current.getDeclaredMethod(name, params);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException ignored) {
                // Keep walking superclass chain.
            } catch (RuntimeException inaccessible) {
                return null;
            }
        }
        return null;
    }

    private record ManagerAccess(Field tasksToRead, Field tasksToAdd) {
        ListTag readTasksToRead(Object manager) {
            if (tasksToRead == null) {
                return null;
            }
            try {
                Object value = tasksToRead.get(manager);
                return value instanceof ListTag list ? list : null;
            } catch (IllegalAccessException | RuntimeException failure) {
                return null;
            }
        }

        Collection<?> readTasksToAdd(Object manager) {
            if (tasksToAdd == null) {
                return null;
            }
            try {
                Object value = tasksToAdd.get(manager);
                return value instanceof Collection<?> collection ? collection : null;
            } catch (IllegalAccessException | RuntimeException failure) {
                return null;
            }
        }
    }

    private record TaskAccess(Method getId, Method getPattern, Method writeToNbt) {
        UUID getId(Object task) throws Exception {
            if (getId == null) {
                return null;
            }
            Object result = getId.invoke(task);
            return result instanceof UUID uuid ? uuid : null;
        }

        Object getPattern(Object task) throws Exception {
            return getPattern != null ? getPattern.invoke(task) : null;
        }

        CompoundTag writeToNbt(Object task, CompoundTag target) throws Exception {
            if (writeToNbt == null) {
                return null;
            }
            Object result = writeToNbt.invoke(task, target);
            return result instanceof CompoundTag compound ? compound : target;
        }
    }

    private record PatternAccess(Method getFactoryId) {
        Object getFactoryId(Object pattern) throws Exception {
            return getFactoryId != null ? getFactoryId.invoke(pattern) : null;
        }
    }
}
