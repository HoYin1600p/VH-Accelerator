package dev.hoyin1600p.vhaccelerator.mixin.compat.patchouli;

import dev.hoyin1600p.vhaccelerator.client.ClientWorkSession;
import dev.hoyin1600p.vhaccelerator.client.VHAcceleratorClientConfig;
import dev.hoyin1600p.vhaccelerator.client.compat.patchouli.PatchouliReloadSlicer;
import dev.hoyin1600p.vhaccelerator.client.compat.patchouli.PatchouliStackDedup;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Slices Patchouli 71.1's {@code BookRegistry#reloadContents(boolean)} across
 * client ticks when a client session is active with multiple books, avoiding a
 * synchronous render-thread hitch on login while keeping book-open synchronous
 * via {@link PatchouliReloadSlicer#flushAll()}.
 */
@Pseudo
@Mixin(targets = "vazkii.patchouli.common.book.BookRegistry", remap = false)
public abstract class PatchouliSlicedReloadMixin {
    @Unique
    private static final Logger VHA_LOGGER = LogManager.getLogger("VH Accelerator");

    @Shadow(remap = false)
    public Map<?, ?> books;

    @Shadow(remap = false)
    private boolean loaded;

    @Inject(method = "reloadContents(Z)V", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void vhaccelerator$sliceReloadContents(boolean resourcePackOnly, CallbackInfo callback) {
        if (!VHAcceleratorClientConfig.optimizationsEnabled()
                || ClientWorkSession.current() < 0
                || this.books == null
                || this.books.size() <= 1) {
            return;
        }
        try {
            ClassLoader loader = ((Object) this).getClass().getClassLoader();
            Class<?> configClass = Class.forName("vazkii.patchouli.common.base.PatchouliConfig", false, loader);
            Method reloadBuiltinFlags = configClass.getMethod("reloadBuiltinFlags");

            Class<?> bookClass = Class.forName("vazkii.patchouli.common.book.Book", false, loader);
            Field useResourcePackField = bookClass.getField("useResourcePack");
            Method bookReloadContents = bookClass.getMethod("reloadContents", boolean.class);

            Class<?> clientRegistryClass = Class.forName(
                    "vazkii.patchouli.client.book.ClientBookRegistry", false, loader);
            Object clientRegistry = clientRegistryClass.getField("INSTANCE").get(null);
            Method reloadLocks = clientRegistryClass.getMethod("reloadLocks", boolean.class);

            List<Object> toReload = new ArrayList<>(this.books.size());
            for (Object book : this.books.values()) {
                if (book == null) {
                    continue;
                }
                if (resourcePackOnly && !useResourcePackField.getBoolean(book)) {
                    continue;
                }
                toReload.add(book);
            }
            if (toReload.size() <= 1) {
                return;
            }

            reloadBuiltinFlags.invoke(null);
            PatchouliReloadSlicer.beginReload(ClientWorkSession.current());
            for (Object book : toReload) {
                PatchouliReloadSlicer.enqueue(() -> {
                    try {
                        bookReloadContents.invoke(book, Boolean.FALSE);
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                        VHA_LOGGER.warn("Deferred Patchouli book reload failed", failure);
                    }
                });
            }
            PatchouliReloadSlicer.afterPending(() -> {
                try {
                    reloadLocks.invoke(clientRegistry, Boolean.FALSE);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                    VHA_LOGGER.warn("Deferred Patchouli reloadLocks failed", failure);
                }
                this.loaded = true;
                PatchouliStackDedup.scheduleAfterReload();
            });
            callback.cancel();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            VHA_LOGGER.debug("Patchouli sliced reload unavailable; falling back to synchronous reload", unavailable);
        }
    }
}
