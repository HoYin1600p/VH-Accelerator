package dev.hoyin1600p.vhaccelerator.compat.optin;

/** Opt-in switches for changes to other mods' behaviour. All are off by default. */
public final class ThirdPartyPerfFlags {
    static final String DEFER_WATERMEDIA_START = "vhaccelerator.deferWaterMediaStart";
    static final String SUPPRESS_DH_EXPLICIT_GC = "vhaccelerator.suppressDhExplicitGc";

    private ThirdPartyPerfFlags() {
    }

    public static boolean deferWaterMediaStart() {
        return Boolean.getBoolean(DEFER_WATERMEDIA_START);
    }

    public static boolean suppressDhExplicitGc() {
        return Boolean.getBoolean(SUPPRESS_DH_EXPLICIT_GC);
    }
}
