package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;

/**
 * Drops the entries Vault Hunters keeps in static per-dimension maps once that dimension unloads,
 * so queued effects (and the entities and level they reference) do not outlive the world.
 *
 * <p>Purely reflective: no {@code iskallia.vault.*} bytecode references, and a missing or reshaped
 * field is skipped.</p>
 */
public final class VaultDimensionLeakCleaner {
    private static final String[][] TARGETS = {
            {"iskallia.vault.util.damage.DamageOverTimeHelper", "worldEntries"},
            {"iskallia.vault.util.damage.DamageOverTimeHelper", "worldPoisonClocks"},
            {"iskallia.vault.util.VortexHelper", "ACTIVE"},
            {"iskallia.vault.util.effect.ScheduledEffectHelper", "DELAYED_EFFECT_ENTRIES"},
    };

    private static volatile List<Field> resolvedFields;

    private VaultDimensionLeakCleaner() {
    }

    public static void onWorldUnload(ServerLevel level) {
        if (level == null) {
            return;
        }
        int removed = removeDimension(fields(), level.dimension());
        if (removed > 0) {
            VHAccelerator.LOGGER.debug(
                    "[VHA][VaultCompat] Released {} static dimension map entries for {}",
                    removed,
                    level.dimension().location());
        }
    }

    public static void onServerStopped() {
        int cleared = clearAll(fields());
        if (cleared > 0) {
            VHAccelerator.LOGGER.debug(
                    "[VHA][VaultCompat] Cleared {} static dimension maps on server stop", cleared);
        }
    }

    private static List<Field> fields() {
        List<Field> fields = resolvedFields;
        if (fields == null) {
            fields = resolve(TARGETS, VaultDimensionLeakCleaner.class.getClassLoader());
            resolvedFields = fields;
        }
        return fields;
    }

    static List<Field> resolve(String[][] targets, ClassLoader loader) {
        List<Field> fields = new ArrayList<>(targets.length);
        for (String[] target : targets) {
            try {
                Field field = Class.forName(target[0], false, loader).getDeclaredField(target[1]);
                if (Modifier.isStatic(field.getModifiers()) && Map.class.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    fields.add(field);
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                VHAccelerator.LOGGER.debug(
                        "[VHA][VaultCompat] No static map {}.{} in this Vault build: {}",
                        target[0],
                        target[1],
                        failure.toString());
            }
        }
        return List.copyOf(fields);
    }

    static int removeDimension(List<Field> fields, Object dimension) {
        int removed = 0;
        for (Field field : fields) {
            Map<?, ?> map = read(field);
            if (map != null && map.containsKey(dimension)) {
                map.remove(dimension);
                removed++;
            }
        }
        return removed;
    }

    static int clearAll(List<Field> fields) {
        int cleared = 0;
        for (Field field : fields) {
            Map<?, ?> map = read(field);
            if (map != null && !map.isEmpty()) {
                map.clear();
                cleared++;
            }
        }
        return cleared;
    }

    private static Map<?, ?> read(Field field) {
        try {
            return field.get(null) instanceof Map<?, ?> map ? map : null;
        } catch (IllegalAccessException | RuntimeException | LinkageError failure) {
            return null;
        }
    }
}
