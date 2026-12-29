package dev.hoyin1600p.vhaccelerator.mixin.client;

import dev.hoyin1600p.vhaccelerator.client.model.SelectorPredicateCache;
import java.util.function.Predicate;
import net.minecraft.client.renderer.block.model.multipart.Condition;
import net.minecraft.client.renderer.block.model.multipart.Selector;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Caches compiled {@link BlockState} predicates per {@link StateDefinition}
 * identity on exact {@link Selector} instances with leaf conditions.
 *
 * <p>Canonical winner identity applies to calls that reach this mixin's
 * {@code RETURN} publication path; a pre-populated foreign {@code HEAD} hit
 * (such as Lightspeed) may cancel earlier.
 */
@Mixin(value = Selector.class, priority = 900)
public abstract class SelectorPredicateCacheMixin {
    @Shadow
    @Final
    private Condition condition;

    @Unique
    private volatile Object vhaccelerator$predicateCache;

    @Inject(method = "getPredicate", at = @At("HEAD"), cancellable = true)
    private void vhaccelerator$getCachedPredicate(
            StateDefinition<Block, BlockState> definition,
            CallbackInfoReturnable<Predicate<BlockState>> callback
    ) {
        if (!SelectorPredicateCache.enabled()) {
            return;
        }
        Object cache = this.vhaccelerator$predicateCache;
        Predicate<BlockState> cached = SelectorPredicateCache.lookup(cache, definition);
        if (cached != null) {
            callback.setReturnValue(cached);
        }
    }

    @Inject(method = "getPredicate", at = @At("RETURN"), cancellable = true)
    private void vhaccelerator$storeCachedPredicate(
            StateDefinition<Block, BlockState> definition,
            CallbackInfoReturnable<Predicate<BlockState>> callback
    ) {
        if (!SelectorPredicateCache.enabled()) {
            return;
        }
        Predicate<BlockState> predicate = callback.getReturnValue();
        if (definition == null || predicate == null) {
            return;
        }
        Object observed = this.vhaccelerator$predicateCache;
        if (observed == SelectorPredicateCache.UNCACHEABLE) {
            return;
        }
        boolean cacheable = (Class<?>) this.getClass() == Selector.class
                && SelectorPredicateCache.isCacheableCondition(this.condition);
        Predicate<BlockState> winner = predicate;
        synchronized (this) {
            Object latest = this.vhaccelerator$predicateCache;
            if (latest == SelectorPredicateCache.UNCACHEABLE) {
                return;
            }
            if (!cacheable) {
                this.vhaccelerator$predicateCache = SelectorPredicateCache.UNCACHEABLE;
                return;
            }
            SelectorPredicateCache.StoreResult result =
                    SelectorPredicateCache.store(latest, definition, predicate);
            if (result.cache() != latest) {
                this.vhaccelerator$predicateCache = result.cache();
            }
            winner = result.winner();
        }
        if (winner != null && winner != predicate) {
            callback.setReturnValue(winner);
        }
    }
}
