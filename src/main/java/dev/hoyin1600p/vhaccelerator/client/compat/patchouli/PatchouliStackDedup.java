package dev.hoyin1600p.vhaccelerator.client.compat.patchouli;

import dev.hoyin1600p.vhaccelerator.client.VHAcceleratorClientConfig;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Removes empty NBT compounds from the item stacks that loaded books hold. The
 * books are walked reflectively so no Patchouli member layout is assumed; a
 * different layout just finds fewer stacks.
 */
public final class PatchouliStackDedup {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    private static final String PATCHOULI_PACKAGE = "vazkii.patchouli.";

    private PatchouliStackDedup() {
    }

    public static void scheduleAfterReload() {
        PatchouliReloadSlicer.afterPending(PatchouliStackDedup::dedupLoadedBooks);
    }

    private static void dedupLoadedBooks() {
        if (!VHAcceleratorClientConfig.optimizationsEnabled()) {
            return;
        }
        try {
            Class<?> registry = Class.forName("vazkii.patchouli.common.book.BookRegistry");
            Object instance = registry.getField("INSTANCE").get(null);
            if (registry.getField("books").get(instance) instanceof Map<?, ?> books) {
                int cleared = stripEmptyTags(books.values());
                LOGGER.debug("Removed {} empty item tags from Patchouli books", cleared);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            LOGGER.debug("Patchouli book layout unavailable; left item tags unchanged", unavailable);
        }
    }

    private static int stripEmptyTags(Collection<?> roots) throws IllegalAccessException {
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<Object> pending = new ArrayDeque<>();
        roots.forEach(root -> push(pending, root));
        int cleared = 0;
        while (!pending.isEmpty()) {
            Object value = pending.pop();
            if (!seen.add(value)) {
                continue;
            }
            if (value instanceof ItemStack stack) {
                CompoundTag tag = stack.getTag();
                if (tag != null && tag.isEmpty()) {
                    stack.setTag(null);
                    cleared++;
                }
            } else if (value instanceof Object[] array) {
                for (Object element : array) {
                    push(pending, element);
                }
            } else if (value instanceof Map<?, ?> map) {
                // Keys are left alone: changing one could move it to another hash bucket.
                map.values().forEach(element -> push(pending, element));
            } else if (value instanceof Collection<?> collection) {
                collection.forEach(element -> push(pending, element));
            } else if (value.getClass().getName().startsWith(PATCHOULI_PACKAGE)) {
                pushFields(pending, value);
            }
        }
        return cleared;
    }

    private static void pushFields(ArrayDeque<Object> pending, Object owner) throws IllegalAccessException {
        for (Class<?> type = owner.getClass();
                type != null && type.getName().startsWith(PATCHOULI_PACKAGE);
                type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers())
                        && !field.getType().isPrimitive()
                        && field.trySetAccessible()) {
                    push(pending, field.get(owner));
                }
            }
        }
    }

    private static void push(ArrayDeque<Object> pending, Object value) {
        if (value != null) {
            pending.push(value);
        }
    }
}
