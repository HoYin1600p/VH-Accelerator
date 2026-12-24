package dev.hoyin1600p.vhaccelerator.startup;

/** Whether {@code BlockStateMixin} has any work to do this launch. Safe to load during mixin selection. */
public final class BlockStateMixinPolicy {
    private BlockStateMixinPolicy() {
    }

    /** Its hooks only act while cache initialization is deferred for one of these two settings. */
    public static boolean shouldWeave(boolean lazyBlockStateCache, boolean parallelBlockStateInit) {
        return lazyBlockStateCache || parallelBlockStateInit;
    }
}
