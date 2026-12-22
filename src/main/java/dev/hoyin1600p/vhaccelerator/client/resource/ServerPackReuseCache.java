package dev.hoyin1600p.vhaccelerator.client.resource;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Opt-in memory of the server resource pack that is currently applied, so a
 * server offering the same SHA-1 again needs no reload. The SHA-1 alone decides
 * a match: proxy backends may serve identical bytes from different URLs. Off
 * unless {@code -Dvhaccelerator.reuseServerPack=true}.
 *
 * <p>The caller must {@link #clear()} on a manual resource reload (F3+T), on a
 * disconnect reset and whenever the server pack is removed.</p>
 */
public final class ServerPackReuseCache {
    public static final String OPT_IN_PROPERTY = "vhaccelerator.reuseServerPack";
    private static final Pattern SHA1 = Pattern.compile("[0-9a-fA-F]{40}");
    private static final ServerPackReuseCache SHARED =
            new ServerPackReuseCache(Boolean.getBoolean(OPT_IN_PROPERTY));

    public record AppliedPack(String url, String sha1) {
    }

    private final boolean enabled;
    private AppliedPack applied;
    private long generation;

    ServerPackReuseCache(boolean enabled) {
        this.enabled = enabled;
    }

    public static ServerPackReuseCache shared() {
        return SHARED;
    }

    /** True only for a well-formed SHA-1 equal to the applied pack's. */
    public synchronized boolean canReuse(String sha1) {
        return applied != null && isSha1(sha1) && applied.sha1().equalsIgnoreCase(sha1);
    }

    /**
     * Call before applying a different pack. Forgets the current one, so a
     * failed apply leaves nothing to reuse, and returns the ticket for
     * {@link #markApplied}.
     */
    public synchronized long beginApply() {
        applied = null;
        return ++generation;
    }

    /** Call after a successful apply; ignored if a clear or a newer apply came first. */
    public synchronized void markApplied(long ticket, String url, String sha1) {
        if (enabled && ticket == generation && url != null && isSha1(sha1)) {
            applied = new AppliedPack(url, sha1.toLowerCase(Locale.ROOT));
        }
    }

    public synchronized void clear() {
        applied = null;
        generation++;
    }

    public synchronized Optional<AppliedPack> applied() {
        return Optional.ofNullable(applied);
    }

    private static boolean isSha1(String value) {
        return value != null && SHA1.matcher(value).matches();
    }
}
