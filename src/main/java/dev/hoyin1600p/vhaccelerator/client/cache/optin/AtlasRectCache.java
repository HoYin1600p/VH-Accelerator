package dev.hoyin1600p.vhaccelerator.client.cache.optin;

import dev.hoyin1600p.vhaccelerator.util.AtomicFiles;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.resources.ResourceLocation;

/**
 * Opt-in disk cache of atlas packing results: the atlas size and one
 * {@code [x, y, width, height]} rectangle per sprite. Nothing else is stored.
 * Every mismatch or damaged file is a miss, so the caller stitches normally.
 * Off unless {@code -Dvhaccelerator.cacheAtlasRects=true}.
 */
public final class AtlasRectCache {
    public static final String OPT_IN_PROPERTY = "vhaccelerator.cacheAtlasRects";
    private static final int MAGIC = 0x56484152;
    private static final int FORMAT_VERSION = 1;
    static final int MAX_SPRITES = 100_000;
    static final int MAX_DIMENSION = 32_768;
    static final int MAX_FILE_BYTES = 8 * 1024 * 1024;

    /** One stitched atlas; each rectangle is {@code [x, y, width, height]}. */
    public record Layout(int width, int height, Map<ResourceLocation, int[]> rects) {
        public Layout {
            Map<ResourceLocation, int[]> copy = new LinkedHashMap<>();
            rects.forEach((sprite, rect) -> copy.put(sprite, rect.clone()));
            rects = Collections.unmodifiableMap(copy);
        }
    }

    private final Path directory;
    private final boolean enabled;
    private final int maxFileBytes;

    public AtlasRectCache(Path directory) {
        this(directory, enabled(), MAX_FILE_BYTES);
    }

    AtlasRectCache(Path directory, boolean enabled, int maxFileBytes) {
        this.directory = directory;
        this.enabled = enabled;
        this.maxFileBytes = maxFileBytes;
    }

    public static boolean enabled() {
        return Boolean.getBoolean(OPT_IN_PROPERTY);
    }

    /**
     * Digest of everything that decides the packing: each sprite's name and
     * {@code [width, height]}, the mip level and the atlas size limits.
     */
    public static String contentHash(
            Map<ResourceLocation, int[]> spriteSizes, int mipLevel, int maxWidth, int maxHeight
    ) {
        Map<String, int[]> sorted = new TreeMap<>();
        spriteSizes.forEach((sprite, size) -> sorted.put(sprite.toString(), size));
        StringBuilder input = new StringBuilder()
                .append(mipLevel).append(',').append(maxWidth).append(',').append(maxHeight);
        sorted.forEach((sprite, size) -> input.append('\n')
                .append(sprite).append(',').append(size[0]).append(',').append(size[1]));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(input.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public Optional<Layout> load(ResourceLocation atlas, String contentHash) {
        if (!enabled) {
            return Optional.empty();
        }
        Path file = file(atlas);
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > maxFileBytes) {
                return Optional.empty();
            }
            try (InputStream raw = Files.newInputStream(file);
                    DataInputStream input = new DataInputStream(
                            new BufferedInputStream(new GZIPInputStream(raw)))) {
                if (input.readInt() != MAGIC
                        || input.readInt() != FORMAT_VERSION
                        || !input.readUTF().equals(atlas.toString())
                        || !input.readUTF().equals(contentHash)) {
                    return Optional.empty();
                }
                int width = input.readInt();
                int height = input.readInt();
                int count = input.readInt();
                if (count <= 0 || count > MAX_SPRITES) {
                    return Optional.empty();
                }
                Map<ResourceLocation, int[]> rects = new LinkedHashMap<>();
                for (int index = 0; index < count; index++) {
                    ResourceLocation sprite = new ResourceLocation(input.readUTF());
                    int[] rect = {input.readInt(), input.readInt(), input.readInt(), input.readInt()};
                    if (rects.put(sprite, rect) != null) {
                        return Optional.empty();
                    }
                }
                // Reaching the end also makes GZIP verify its checksum.
                if (input.read() != -1) {
                    return Optional.empty();
                }
                Layout layout = new Layout(width, height, rects);
                return isValid(layout) ? Optional.of(layout) : Optional.empty();
            }
        } catch (IOException | RuntimeException damaged) {
            return Optional.empty();
        }
    }

    /** Returns false when nothing was written: disabled, invalid, too large or an I/O failure. */
    public synchronized boolean store(ResourceLocation atlas, String contentHash, Layout layout) {
        if (!enabled || !isValid(layout)) {
            return false;
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(new GZIPOutputStream(bytes))) {
                output.writeInt(MAGIC);
                output.writeInt(FORMAT_VERSION);
                output.writeUTF(atlas.toString());
                output.writeUTF(contentHash);
                output.writeInt(layout.width());
                output.writeInt(layout.height());
                output.writeInt(layout.rects().size());
                for (Map.Entry<ResourceLocation, int[]> entry : layout.rects().entrySet()) {
                    output.writeUTF(entry.getKey().toString());
                    for (int value : entry.getValue()) {
                        output.writeInt(value);
                    }
                }
            }
            if (bytes.size() > maxFileBytes) {
                return false;
            }
            Files.createDirectories(directory);
            AtomicFiles.write(file(atlas), bytes::writeTo);
            return true;
        } catch (IOException | RuntimeException failure) {
            return false;
        }
    }

    /** One file per atlas, so a changed hash replaces the old entry instead of adding one. */
    Path file(ResourceLocation atlas) {
        return directory.resolve(
                atlas.getNamespace() + "_" + atlas.getPath().replace('/', '_') + ".rects.gz");
    }

    private static boolean isValid(Layout layout) {
        int width = layout.width();
        int height = layout.height();
        if (width <= 0 || width > MAX_DIMENSION || height <= 0 || height > MAX_DIMENSION
                || layout.rects().isEmpty() || layout.rects().size() > MAX_SPRITES) {
            return false;
        }
        for (int[] rect : layout.rects().values()) {
            if (rect.length != 4 || rect[0] < 0 || rect[1] < 0 || rect[2] <= 0 || rect[3] <= 0
                    || (long) rect[0] + rect[2] > width || (long) rect[1] + rect[3] > height) {
                return false;
            }
        }
        return true;
    }
}
