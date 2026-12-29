package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;

/**
 * The live, process-wide answers the gating rules need beyond {@link GateFacts},
 * plus the hooks they call when a decision has a side effect. Kept behind an
 * interface so the rules can be exercised with scripted answers.
 */
public interface GateInputs {
    /** Defaults closed for callers that do not supply verified installed mod versions. */
    default boolean startupAdapterSupported(String mixin) { return false; }

    boolean debugEnabled();

    boolean vhaOwns(BackportFeature feature);

    /** Whether ModernFix's effective configuration enables {@code option}; false when unknown. */
    boolean modernFixOptionEnabled(String option);

    /** Whether ModernFix dynamic resources are on; true unless verified disabled. */
    boolean modernFixDynamicResourcesEnabled();

    /** Whether ModernFix's SelectorMixin and dynamic resources are verified disabled; false when unknown. */
    default boolean modernFixSelectorMixinVerifiedDisabled() { return false; }

    /** The BuildScape launch interop mixin is being applied. */
    void buildScapeInteropApplied();

    /** VHA's CTM bake-pass mixin is being applied. */
    void ctmMixinApplied();

    /** The ModernFix-compatible model baking decision was reached (reported once). */
    void modernFixBakeDecision(boolean dynamicResources);
}
