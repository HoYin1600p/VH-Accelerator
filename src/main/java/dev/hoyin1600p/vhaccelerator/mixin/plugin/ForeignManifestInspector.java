package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import net.minecraftforge.fml.loading.LoadingModList;
import net.minecraftforge.forgespi.locating.IModFile;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Inspects a loaded mod's actual {@code META-INF/MANIFEST.MF} {@code MixinConfigs}
 * header and parses ONLY the JSON mixin configs registered by that manifest to
 * determine whether the mod actively registers a given mixin.
 *
 * <p>Unlike reflective mutation of Sponge Mixin internals (which fails under
 * Mixin 0.8.5's named JPMS module and runs too late after {@code selectConfigs}),
 * manifest inspection is read-only, deterministic, side-effect-free, and safe
 * before any mixin is applied. It always fails closed ({@code true}) when a
 * loaded mod cannot be inspected.</p>
 */
public final class ForeignManifestInspector {
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    private static final Attributes.Name MIXIN_CONFIGS = new Attributes.Name("MixinConfigs");
    private static final Map<String, Set<String>> MOD_MIXIN_CACHE = new ConcurrentHashMap<>();

    private ForeignManifestInspector() {
    }

    /**
     * Returns {@code true} if {@code modId} actively registers a mixin whose
     * fully-qualified or relative name ends with {@code mixinSuffix}, or if
     * {@code modId} is present and its manifest/configs cannot be safely read
     * (fail-closed). Returns {@code false} if {@code modId} is absent or none
     * of its manifest-registered configs list that mixin.
     */
    public static boolean registersMixin(String modId, String mixinSuffix) {
        LoadingModList modList;
        try {
            modList = LoadingModList.get();
        } catch (RuntimeException | LinkageError unavailable) {
            return true;
        }
        if (modList == null) {
            return false;
        }
        var modFileInfo = modList.getModFileById(modId);
        if (modFileInfo == null) {
            return false;
        }
        Set<String> registered = MOD_MIXIN_CACHE.computeIfAbsent(modId, id -> readModFileMixins(modFileInfo.getFile()));
        if (registered == null) {
            return true;
        }
        for (String name : registered) {
            if (name.equals(mixinSuffix) || name.endsWith("." + mixinSuffix) || name.endsWith(mixinSuffix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Testable archive helper: returns {@code true} if {@code jarPath}'s
     * {@code META-INF/MANIFEST.MF} {@code MixinConfigs} header actively registers
     * a mixin matching {@code mixinSuffix}, or if the archive/manifest/config is
     * unreadable or malformed (fail-closed).
     */
    static boolean registersMixinInArchive(Path jarPath, String mixinSuffix) {
        Set<String> registered = readJarMixins(jarPath);
        if (registered == null) {
            return true;
        }
        for (String name : registered) {
            if (name.equals(mixinSuffix) || name.endsWith("." + mixinSuffix) || name.endsWith(mixinSuffix)) {
                return true;
            }
        }
        return false;
    }

    static void resetForTest() {
        MOD_MIXIN_CACHE.clear();
    }

    private static Set<String> readModFileMixins(IModFile modFile) {
        if (modFile == null) {
            return null;
        }
        try {
            Path manifestPath = modFile.findResource("META-INF", "MANIFEST.MF");
            if (manifestPath == null || !Files.isRegularFile(manifestPath)) {
                return null;
            }
            Manifest manifest;
            try (InputStream in = Files.newInputStream(manifestPath)) {
                manifest = new Manifest(in);
            }
            String header = manifest.getMainAttributes().getValue(MIXIN_CONFIGS);
            if (header == null || header.isBlank()) {
                return Set.of();
            }
            Set<String> out = ConcurrentHashMap.newKeySet();
            for (String raw : header.split(",")) {
                String configName = raw.trim();
                if (configName.isEmpty()) {
                    continue;
                }
                Path cfgPath = modFile.findResource(configName.split("/"));
                if (cfgPath == null || !Files.isRegularFile(cfgPath)) {
                    LOGGER.debug("Foreign mixin config {} listed in {} was not found; failing closed",
                            configName, modFile.getFileName());
                    return null;
                }
                String json = Files.readString(cfgPath, StandardCharsets.UTF_8);
                parseMixinConfig(json, out);
            }
            return Set.copyOf(out);
        } catch (IOException | RuntimeException | LinkageError failure) {
            LOGGER.debug("Could not inspect MixinConfigs for {}; failing closed", modFile.getFileName(), failure);
            return null;
        }
    }

    private static Set<String> readJarMixins(Path jarPath) {
        if (jarPath == null || !Files.isRegularFile(jarPath)) {
            return null;
        }
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            Manifest manifest = jar.getManifest();
            if (manifest == null) {
                return null;
            }
            String header = manifest.getMainAttributes().getValue(MIXIN_CONFIGS);
            if (header == null || header.isBlank()) {
                return Set.of();
            }
            Set<String> out = ConcurrentHashMap.newKeySet();
            for (String raw : header.split(",")) {
                String configName = raw.trim();
                if (configName.isEmpty()) {
                    continue;
                }
                ZipEntry entry = jar.getEntry(configName);
                if (entry == null) {
                    return null;
                }
                try (InputStream in = jar.getInputStream(entry)) {
                    parseMixinConfig(new String(in.readAllBytes(), StandardCharsets.UTF_8), out);
                }
            }
            return Set.copyOf(out);
        } catch (IOException | RuntimeException failure) {
            return null;
        }
    }

    private static void parseMixinConfig(String json, Set<String> target) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        String pkg = root.has("package") && root.get("package").isJsonPrimitive()
                ? root.get("package").getAsString()
                : "";
        String prefix = pkg.isEmpty() ? "" : (pkg.endsWith(".") ? pkg : pkg + ".");
        for (String key : new String[]{"mixins", "client", "server"}) {
            JsonElement element = root.get(key);
            if (element == null || !element.isJsonArray()) {
                continue;
            }
            JsonArray arr = element.getAsJsonArray();
            for (JsonElement entry : arr) {
                if (!entry.isJsonPrimitive()) {
                    continue;
                }
                String name = entry.getAsString();
                if (name.startsWith(prefix) || prefix.isEmpty()) {
                    target.add(name);
                } else {
                    target.add(prefix + name);
                }
            }
        }
    }
}
