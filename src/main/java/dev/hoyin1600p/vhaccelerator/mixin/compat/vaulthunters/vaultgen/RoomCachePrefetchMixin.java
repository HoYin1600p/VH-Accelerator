package dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.vaultgen;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.RoomCachePrefetcher;
import iskallia.vault.core.vault.RoomCache;
import iskallia.vault.core.vault.Vault;
import iskallia.vault.core.world.storage.VirtualWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Triggers non-blocking asynchronous {@code StructureTemplate} prefetching before
 * {@link RoomCache#initServer(VirtualWorld, Vault)} runs its sequential grid loop so all
 * {@code Vault-LazyLoading} threads decode room {@code .nbt} files in parallel.
 */
@Mixin(value = RoomCache.class, remap = false)
public abstract class RoomCachePrefetchMixin {
    @Inject(method = "initServer", at = @At("HEAD"), remap = false)
    private void vhaccelerator$prefetchVaultRooms(VirtualWorld world, Vault vault, CallbackInfo ci) {
        RoomCachePrefetcher.prefetchVaultRooms(vault);
    }
}
