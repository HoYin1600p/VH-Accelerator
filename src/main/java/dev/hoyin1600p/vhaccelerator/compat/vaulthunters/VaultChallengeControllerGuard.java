package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import iskallia.vault.block.entity.challenge.ChallengeControllerBlockEntity;
import iskallia.vault.core.vault.challenge.base.ChallengeManager;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;

/**
 * Runtime self-healing and null-safety helpers for Vault Hunters challenge controllers and
 * {@code ChallengeData}.
 *
 * <p>In Vault Hunters, {@code ChallengeControllerBlockEntity.<init>} leaves {@code uuid} and
 * {@code curses} as {@code null} until {@code load(CompoundTag)} runs. When a controller is
 * promoted from a {@code DUMMY} {@code ProtoChunk} block-entity tag without NBT (or placed without
 * NBT), the first {@code VirtualWorld} tick calls {@code ChallengeData.contains(null)} which throws
 * {@link NullPointerException} on Vault 3.22.0+'s {@link ConcurrentHashMap}, {@code saveAdditional}
 * throws {@link NullPointerException} iterating {@code curses}, and
 * {@code EliteControllerBlockEntity.createManager()} throws {@link NullPointerException} rotating a
 * {@code null} zone. On Vault 3.21.x / 20.0.3-rem, {@code ChallengeData.managers} is also an
 * unsynchronized {@code HashMap} accessed from parallel {@code VirtualWorld} worker threads.</p>
 */
public final class VaultChallengeControllerGuard {
    private static final int MAX_LOGGED_KEYS = 256;
    private static final Set<String> LOGGED_EVENTS = ConcurrentHashMap.newKeySet();
    private static final AtomicLong REPAIRED_UUIDS = new AtomicLong();
    private static final AtomicLong REPAIRED_CURSES = new AtomicLong();
    private static final AtomicLong BLOCKED_NULL_LOOKUPS = new AtomicLong();
    private static final AtomicLong BLOCKED_NULL_ELITE_ZONES = new AtomicLong();
    private static volatile boolean cursesFieldResolved;
    private static volatile Field cursesField;

    private VaultChallengeControllerGuard() {
    }

    public static Map<UUID, ChallengeManager> upgradeManagersMapIfNeeded(Map<UUID, ChallengeManager> current) {
        return VaultChallengeControllerPolicy.upgradeManagersMapIfNeeded(
                current,
                VHAcceleratorConfig.fixVaultChallengeControllerNpeEnabled());
    }

    public static boolean shouldApplyNullGuard(boolean upgradedToConcurrentMap) {
        return VaultChallengeControllerPolicy.shouldApplyNullGuard(
                VHAcceleratorConfig.fixVaultChallengeControllerNpeEnabled(),
                upgradedToConcurrentMap);
    }

    public static UUID ensureUuid(UUID current, String source, BlockPos pos) {
        if (current != null) {
            return current;
        }
        UUID assigned = UUID.randomUUID();
        REPAIRED_UUIDS.incrementAndGet();
        String key = "uuid:" + source + ":" + formatPos(pos);
        logOnce(
                key,
                "[VHA][VaultCompat] Assigned missing UUID {} to ChallengeController at {} ({})",
                assigned,
                formatPos(pos),
                source);
        return assigned;
    }

    public static List<String> ensureCursesList(List<String> current, String source, BlockPos pos) {
        if (current != null) {
            return current;
        }
        REPAIRED_CURSES.incrementAndGet();
        String key = "curses:" + source + ":" + formatPos(pos);
        logOnce(
                key,
                "[VHA][VaultCompat] Initialized missing curses list on ChallengeController at {} ({})",
                formatPos(pos),
                source);
        return new ArrayList<>();
    }

    /**
     * Reflectively initializes {@code ChallengeControllerBlockEntity.curses} if present and
     * {@code null}. Using a cached reflective lookup avoids a hard {@code @Shadow} startup failure
     * on older or custom Vault builds that predate challenge curses.
     */
    public static void ensureControllerCursesInitialized(
            Object controller,
            String source,
            BlockPos pos,
            boolean logOnRepair) {
        if (controller == null) {
            return;
        }
        Field field = resolveCursesField();
        if (field == null) {
            return;
        }
        try {
            if (field.get(controller) == null) {
                List<String> list = logOnRepair
                        ? ensureCursesList(null, source, pos)
                        : new ArrayList<>();
                field.set(controller, list);
            }
        } catch (IllegalAccessException | RuntimeException ignored) {
            // Fail-soft on unexpected Vault field layouts.
        }
    }

    private static Field resolveCursesField() {
        if (!cursesFieldResolved) {
            Field resolved = null;
            try {
                resolved = ChallengeControllerBlockEntity.class.getDeclaredField("curses");
                resolved.setAccessible(true);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Older/custom Vault build without challenge curses; step aside cleanly.
            }
            cursesField = resolved;
            cursesFieldResolved = true;
        }
        return cursesField;
    }

    /**
     * Validates a {@link ChallengeManager} before {@code ChallengeData.add} inserts it into the
     * map. Returns {@code true} if the call should be cancelled (only when {@code manager == null});
     * if {@code manager.uuid} is {@code null}, repairs it in place so registration can proceed.
     */
    public static boolean shouldSkipNullManagerAdd(ChallengeManager manager) {
        if (manager == null) {
            BLOCKED_NULL_LOOKUPS.incrementAndGet();
            logOnce(
                    "add:null-manager",
                    "[VHA][VaultCompat] Skipped registering null ChallengeManager in ChallengeData.add");
            return true;
        }
        if (manager.getUuid() == null) {
            manager.uuid = ensureUuid(null, "ChallengeData.add", manager.pos);
        }
        return false;
    }

    public static void recordNullLookupBlocked(String methodName) {
        BLOCKED_NULL_LOOKUPS.incrementAndGet();
        logOnce(
                "lookup:" + methodName,
                "[VHA][VaultCompat] Guarded null UUID lookup in {} (prevented ConcurrentHashMap NPE)",
                methodName);
    }

    public static void recordNullEliteZoneSkipped(BlockPos pos) {
        BLOCKED_NULL_ELITE_ZONES.incrementAndGet();
        logOnce(
                "elite-zone:" + formatPos(pos),
                "[VHA][VaultCompat] Skipped rotating null zone on EliteControllerBlockEntity at {}",
                formatPos(pos));
    }

    public static long repairedUuids() {
        return REPAIRED_UUIDS.get();
    }

    public static long repairedCurses() {
        return REPAIRED_CURSES.get();
    }

    public static long blockedNullLookups() {
        return BLOCKED_NULL_LOOKUPS.get();
    }

    public static long blockedNullEliteZones() {
        return BLOCKED_NULL_ELITE_ZONES.get();
    }

    static void resetForTesting() {
        LOGGED_EVENTS.clear();
        REPAIRED_UUIDS.set(0L);
        REPAIRED_CURSES.set(0L);
        BLOCKED_NULL_LOOKUPS.set(0L);
        BLOCKED_NULL_ELITE_ZONES.set(0L);
    }

    private static String formatPos(BlockPos pos) {
        return pos != null ? pos.toShortString() : "unknown";
    }

    private static void logOnce(String key, String message, Object... args) {
        if (LOGGED_EVENTS.size() >= MAX_LOGGED_KEYS) {
            LOGGED_EVENTS.clear();
        }
        if (LOGGED_EVENTS.add(key)) {
            VHAccelerator.LOGGER.info(message, args);
        } else {
            VHAccelerator.LOGGER.debug(message, args);
        }
    }
}
