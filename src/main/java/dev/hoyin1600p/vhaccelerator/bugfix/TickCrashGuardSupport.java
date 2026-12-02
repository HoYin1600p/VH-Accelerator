package dev.hoyin1600p.vhaccelerator.bugfix;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Non-destructive Neruina-style ticking crash quarantine helpers.
 *
 * <p>Opt-in only ({@code optimizations.guardTickingCrashExceptions = false} by default).
 * Fatal JVM errors ({@link VirtualMachineError}, {@link ThreadDeath}, {@link LinkageError})
 * and {@link Player} ticks are never swallowed.
 *
 * <p>Known opt-in edge cases:
 * <ul>
 *   <li>A passenger ticks inside its vehicle's {@code guardEntityTick} call, so an exception
 *       thrown by a passenger quarantines the riding vehicle rather than only the passenger.</li>
 *   <li>If an entity or block-entity ticker throws after pushing onto Minecraft's active
 *       {@code ProfilerFiller}, the profiler stack can keep an unmatched push until the
 *       profiler session ends (only observable while profiling is active).</li>
 * </ul>
 */
public final class TickCrashGuardSupport {
    private static final LongAdder ENTITIES_QUARANTINED = new LongAdder();
    private static final LongAdder BLOCK_ENTITIES_QUARANTINED = new LongAdder();
    private static final LongAdder TICKS_SKIPPED = new LongAdder();

    private static volatile boolean guardActive;

    private TickCrashGuardSupport() {
    }

    public static void markGuardActive() {
        if (!guardActive) {
            guardActive = true;
        }
    }

    public static boolean isRecoverable(Throwable failure) {
        if (failure instanceof VirtualMachineError
                || failure instanceof ThreadDeath
                || failure instanceof LinkageError) {
            return false;
        }
        return true;
    }

    public static <T extends Entity> void runGuardedEntityTick(
            java.util.function.Consumer<T> ticker,
            T entity
    ) {
        markGuardActive();
        if (entity instanceof Player) {
            ticker.accept(entity);
            return;
        }
        QuarantinedTickable flag = (entity instanceof QuarantinedTickable q) ? q : null;
        if (flag != null && flag.vha$isTickQuarantined()) {
            TICKS_SKIPPED.increment();
            return;
        }
        try {
            ticker.accept(entity);
        } catch (Throwable failure) {
            if (!isRecoverable(failure) || flag == null) {
                rethrowUnchecked(failure);
            }
            flag.vha$setTickQuarantined(true);
            ENTITIES_QUARANTINED.increment();
            String dim = entity.level != null ? entity.level.dimension().location().toString() : "unknown";
            BlockPos pos = entity.blockPosition();
            VHAccelerator.LOGGER.error(
                    "[VHA][TickGuard] Quarantined crashing entity {} (id={}) in {} at ({}, {}, {}). "
                            + "Entity remains in world without ticking so an admin can inspect or remove it.",
                    entity.getType().getRegistryName(),
                    entity.getId(),
                    dim,
                    pos.getX(),
                    pos.getY(),
                    pos.getZ(),
                    failure
            );
        }
    }

    public static <T extends BlockEntity> boolean runGuardedBlockEntityTick(
            BlockEntityTicker<T> ticker,
            Level level,
            BlockPos pos,
            BlockState state,
            T blockEntity
    ) {
        markGuardActive();
        try {
            ticker.tick(level, pos, state, blockEntity);
            return false;
        } catch (Throwable failure) {
            if (!isRecoverable(failure)) {
                rethrowUnchecked(failure);
            }
            BLOCK_ENTITIES_QUARANTINED.increment();
            String dim = level != null ? level.dimension().location().toString() : "unknown";
            VHAccelerator.LOGGER.error(
                    "[VHA][TickGuard] Quarantined crashing block entity {} (block={}) in {} at ({}, {}, {}). "
                            + "Block and inventory were preserved; ticking is suspended until replaced or reloaded.",
                    blockEntity.getType().getRegistryName(),
                    state,
                    dim,
                    pos.getX(),
                    pos.getY(),
                    pos.getZ(),
                    failure
            );
            return true;
        }
    }

    public static void recordSkippedTick() {
        TICKS_SKIPPED.increment();
    }

    public static void logSummary(String reason) {
        if (!guardActive && ENTITIES_QUARANTINED.sum() == 0 && BLOCK_ENTITIES_QUARANTINED.sum() == 0) {
            return;
        }
        VHAccelerator.LOGGER.info(
                "[VHA][TickGuard] summary ({}): active={}, entitiesQuarantined={}, "
                        + "blockEntitiesQuarantined={}, ticksSkipped={}",
                reason,
                guardActive,
                ENTITIES_QUARANTINED.sum(),
                BLOCK_ENTITIES_QUARANTINED.sum(),
                TICKS_SKIPPED.sum()
        );
    }

    public static void reset() {
        ENTITIES_QUARANTINED.reset();
        BLOCK_ENTITIES_QUARANTINED.reset();
        TICKS_SKIPPED.reset();
        guardActive = false;
    }

    @SuppressWarnings("unchecked")
    private static <E extends Throwable> void rethrowUnchecked(Throwable t) throws E {
        throw (E) t;
    }
}
