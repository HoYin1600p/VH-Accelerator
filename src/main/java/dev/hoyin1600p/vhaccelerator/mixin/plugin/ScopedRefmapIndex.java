package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Opt-in read-only index of VHA's own refmap, parsed once on first use. It only
 * answers lookups: it installs nothing, changes no system property or JVM
 * argument and leaves Mixin's own reference mapper alone. A refmap that is
 * missing, damaged or over a size limit gives an empty index. Off unless
 * {@code -Dvhaccelerator.scopedRefmapIndex=true}.
 */
public final class ScopedRefmapIndex {
    public static final String OPT_IN_PROPERTY = "vhaccelerator.scopedRefmapIndex";
    private static final String OWN_PACKAGE = "dev/hoyin1600p/vhaccelerator/";
    static final int MAX_BYTES = 4 * 1024 * 1024;
    static final int MAX_ENTRIES = 50_000;

    private final boolean enabled;
    private final Supplier<InputStream> source;
    private final int maxEntries;
    private Map<String, Map<String, String>> mappings;

    public ScopedRefmapIndex(Supplier<InputStream> source) {
        this(Boolean.getBoolean(OPT_IN_PROPERTY), source, MAX_ENTRIES);
    }

    ScopedRefmapIndex(boolean enabled, Supplier<InputStream> source, int maxEntries) {
        this.enabled = enabled;
        this.source = source;
        this.maxEntries = maxEntries;
    }

    /** The remapped form of {@code reference} in a VHA mixin, if the refmap lists one. */
    public Optional<String> lookup(String mixinClass, String reference) {
        if (!enabled) {
            return Optional.empty();
        }
        Map<String, String> entries = mappings().get(mixinClass.replace('.', '/'));
        return entries == null ? Optional.empty() : Optional.ofNullable(entries.get(reference));
    }

    private synchronized Map<String, Map<String, String>> mappings() {
        if (mappings == null) {
            mappings = read();
        }
        return mappings;
    }

    private Map<String, Map<String, String>> read() {
        try (InputStream input = source.get()) {
            if (input == null) {
                return Map.of();
            }
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                return Map.of();
            }
            JsonObject root = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            Map<String, Map<String, String>> result = new HashMap<>();
            int total = 0;
            for (Map.Entry<String, JsonElement> mixin : root.getAsJsonObject("mappings").entrySet()) {
                if (!mixin.getKey().startsWith(OWN_PACKAGE)) {
                    continue;
                }
                Map<String, String> entries = new HashMap<>();
                for (Map.Entry<String, JsonElement> entry
                        : mixin.getValue().getAsJsonObject().entrySet()) {
                    if (++total > maxEntries) {
                        return Map.of();
                    }
                    entries.put(entry.getKey(), entry.getValue().getAsString());
                }
                result.put(mixin.getKey(), Map.copyOf(entries));
            }
            return Map.copyOf(result);
        } catch (IOException | RuntimeException damaged) {
            return Map.of();
        }
    }
}
