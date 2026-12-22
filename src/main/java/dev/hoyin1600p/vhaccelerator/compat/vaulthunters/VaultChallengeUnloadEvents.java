package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.ModList;

/**
 * Safe Forge event bridge for {@link VaultChallengeUnloadGuard}.
 *
 * <p>Kept free of direct {@code iskallia.vault.*} bytecode references so it can be registered
 * unconditionally on {@code MinecraftForge.EVENT_BUS} without requiring Vault Hunters to be
 * installed.</p>
 */
public final class VaultChallengeUnloadEvents {
    private VaultChallengeUnloadEvents() {
    }

    public static void onWorldUnload(WorldEvent.Unload event) {
        LevelAccessor world = event.getWorld();
        if (!(world instanceof ServerLevel serverLevel)) {
            return;
        }
        ModList modList = ModList.get();
        if (modList == null || !modList.isLoaded("the_vault")) {
            return;
        }
        if (VHAcceleratorConfig.fixModMemoryLeaksEnabled()) {
            try {
                VaultDimensionLeakCleaner.onWorldUnload(serverLevel);
            } catch (RuntimeException | LinkageError failure) {
                VHAccelerator.LOGGER.warn(
                        "[VHA][VaultCompat] Skipped static dimension map cleanup for {}: {}",
                        serverLevel.dimension().location(),
                        failure.toString());
            }
        }
        if (!VHAcceleratorConfig.fixVaultChallengeUnloadHangEnabled()) {
            return;
        }
        try {
            VaultChallengeUnloadGuard.onServerWorldUnload(serverLevel);
        } catch (RuntimeException | LinkageError failure) {
            VHAccelerator.LOGGER.warn(
                    "[VHA][VaultCompat] Skipped challenge-manager unload cleanup for {}: {}",
                    serverLevel.dimension().location(),
                    failure.toString());
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        ModList modList = ModList.get();
        if (modList == null || !modList.isLoaded("the_vault")) {
            return;
        }
        if (VHAcceleratorConfig.fixModMemoryLeaksEnabled()) {
            try {
                VaultDimensionLeakCleaner.onServerStopped();
            } catch (RuntimeException | LinkageError failure) {
                VHAccelerator.LOGGER.warn(
                        "[VHA][VaultCompat] Skipped static dimension map server-stop cleanup: {}",
                        failure.toString());
            }
        }
        if (!VHAcceleratorConfig.fixVaultChallengeUnloadHangEnabled()) {
            return;
        }
        try {
            VaultChallengeUnloadGuard.onServerStopped(event);
        } catch (RuntimeException | LinkageError failure) {
            VHAccelerator.LOGGER.warn(
                    "[VHA][VaultCompat] Skipped challenge-manager server-stop detach: {}",
                    failure.toString());
        }
    }
}
