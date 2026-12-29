package dev.hoyin1600p.vhaccelerator.mixin.plugin;

/** Published outcome of Lightspeed dedicated-server coordination at mixin load time. */
public record LightspeedStatus(String state, boolean detected, boolean suppressed, String reason) {
    public static final String STATE_UNKNOWN = "UNKNOWN";
    public static final String STATE_ABSENT = "ABSENT";
    public static final String STATE_CLIENT_UNTOUCHED = "CLIENT_UNTOUCHED";
    public static final String STATE_SERVER_SUPPRESSED = "SERVER_SUPPRESSED";
    public static final String STATE_SERVER_SKIPPED = "SERVER_SKIPPED";
    public static final String STATE_SERVER_FAILED = "SERVER_FAILED";

    public static final LightspeedStatus UNKNOWN = new LightspeedStatus(
            STATE_UNKNOWN, false, false, "lightspeed discovery has not completed");
    public static final LightspeedStatus ABSENT = new LightspeedStatus(
            STATE_ABSENT, false, false, "lightspeed not loaded");
}
