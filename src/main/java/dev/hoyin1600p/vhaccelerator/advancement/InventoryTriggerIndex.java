package dev.hoyin1600p.vhaccelerator.advancement;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.advancements.critereon.NbtPredicate;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * Narrows {@code InventoryChangeTrigger} listeners by the changed item. Only criteria with a
 * single plain item-list predicate are indexed; vanilla can match those against the changed
 * stack alone. Everything else is always evaluated. Candidates are still tested by vanilla.
 */
public final class InventoryTriggerIndex {
    private static final boolean ENABLED = Boolean.getBoolean("vhaccelerator.indexInventoryTrigger");

    /** Keyed by {@code PlayerAdvancements}; a state exists only once the add hook has run. */
    private static final Map<Object, State> STATES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Item> CHANGED_ITEM = new ThreadLocal<>();

    private InventoryTriggerIndex() {
    }

    public static boolean enabled() {
        return ENABLED;
    }

    public static void beginTrigger(Item changedItem) {
        CHANGED_ITEM.set(changedItem);
    }

    public static void endTrigger() {
        CHANGED_ITEM.remove();
    }

    public static void listenerAdded(Object owner) {
        STATES.computeIfAbsent(owner, key -> new State()).dirty = true;
    }

    public static void listenersCleared(Object owner) {
        STATES.remove(owner);
    }

    /** Iterator vanilla should walk: the indexed candidates, or every listener. */
    public static Iterator<?> iterator(Object owner, Set<?> listeners) {
        Item item = CHANGED_ITEM.get();
        if (item == null) {
            return listeners.iterator();
        }
        CHANGED_ITEM.remove();
        List<?> candidates = candidates(owner, listeners, item, InventoryTriggerIndex::listenerAnchors);
        return candidates == null ? listeners.iterator() : candidates.iterator();
    }

    /**
     * @param anchors keys a listener requires, or {@code null} if it must always be tested
     * @return {@code null} when the whole set has to be scanned
     */
    static <L> List<L> candidates(
            Object owner,
            Set<? extends L> listeners,
            Object key,
            Function<? super L, ? extends Collection<?>> anchors
    ) {
        State state = STATES.get(owner);
        if (state == null) {
            return null;
        }
        if (state.dirty) {
            state.rebuild(listeners, anchors);
        }
        ArrayList<L> result = new ArrayList<>();
        appendPresent(result, state.always, listeners);
        appendPresent(result, state.byKey.get(key), listeners);
        return result;
    }

    /** Removed listeners stay in the index until the next add, so filter them here. */
    @SuppressWarnings("unchecked")
    private static <L> void appendPresent(List<L> target, List<Object> source, Set<? extends L> listeners) {
        if (source == null) {
            return;
        }
        for (Object listener : source) {
            if (listeners.contains(listener)) {
                target.add((L) listener);
            }
        }
    }

    private static Collection<?> listenerAnchors(Object listener) {
        if (!(listener instanceof CriterionTrigger.Listener<?> typed)) {
            return null;
        }
        Object instance = typed.getTriggerInstance();
        if (instance == null || instance.getClass() != InventoryChangeTrigger.TriggerInstance.class) {
            return null;
        }
        Object predicates = read(Fields.PREDICATES, instance);
        return predicates == null ? null : anchorItems((ItemPredicate[]) predicates);
    }

    static Set<?> anchorItems(ItemPredicate[] predicates) {
        if (predicates.length != 1
                || predicates[0].getClass() != ItemPredicate.class
                || Fields.TAG == null
                || Fields.ITEMS == null
                || Fields.NBT == null) {
            return null;
        }
        ItemPredicate predicate = predicates[0];
        if (read(Fields.TAG, predicate) != null || read(Fields.NBT, predicate) != NbtPredicate.ANY) {
            return null;
        }
        Set<?> items = (Set<?>) read(Fields.ITEMS, predicate);
        return items == null || items.isEmpty() ? null : items;
    }

    private static Object read(Field field, Object target) {
        if (field == null) {
            return null;
        }
        try {
            return field.get(target);
        } catch (IllegalAccessException exception) {
            throw new IllegalStateException("Cannot read " + field, exception);
        }
    }

    /** Located by declared type so no obfuscated field names are needed. */
    private static final class Fields {
        static final Field PREDICATES = find(InventoryChangeTrigger.TriggerInstance.class, ItemPredicate[].class);
        static final Field TAG = find(ItemPredicate.class, TagKey.class);
        static final Field ITEMS = find(ItemPredicate.class, Set.class);
        static final Field NBT = find(ItemPredicate.class, NbtPredicate.class);

        private static Field find(Class<?> owner, Class<?> type) {
            for (Field field : owner.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && field.getType() == type) {
                    return field.trySetAccessible() ? field : null;
                }
            }
            return null;
        }
    }

    private static final class State {
        boolean dirty = true;
        final List<Object> always = new ArrayList<>();
        final Map<Object, List<Object>> byKey = new IdentityHashMap<>();

        <L> void rebuild(Set<? extends L> listeners, Function<? super L, ? extends Collection<?>> anchors) {
            always.clear();
            byKey.clear();
            for (L listener : listeners) {
                Collection<?> keys = anchors.apply(listener);
                if (keys == null) {
                    always.add(listener);
                    continue;
                }
                for (Object key : keys) {
                    byKey.computeIfAbsent(key, ignored -> new ArrayList<>(2)).add(listener);
                }
            }
            dirty = false;
        }
    }
}
