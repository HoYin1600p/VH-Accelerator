package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * Verifies VHA's Forge-version event-dispatch, cascade-index, and empty-ItemStack gates agree with
 * real Vault JAR fixtures without runtime bytecode scanning.
 */
class VaultEventDispatchGateTest {
    @Test
    void versionGateHandlesSyntheticEventDispatchVersions() {
        assertTrue(ModPresence.eventDispatchCopies("1.18.2-20.0.3-remastered.6883"));
        assertTrue(ModPresence.eventDispatchCopies("1.18.2-3.21.6.6884"));
        assertTrue(ModPresence.eventDispatchCopies("1.18.2-3.21.62"));
        assertTrue(ModPresence.eventDispatchCopies("1.18.2-3.21.77"));
        assertFalse(ModPresence.eventDispatchCopies("1.18.2-22.0.0-remastered.7152"));
        assertFalse(ModPresence.eventDispatchCopies("1.18.2-22.0.0-remastered.7209"));
        assertFalse(ModPresence.eventDispatchCopies("1.18.2-22.0.3-remastered.7285"));
        assertFalse(ModPresence.eventDispatchCopies("1.18.2-3.22.0.7210"));
        assertFalse(ModPresence.eventDispatchCopies("1.18.2-3.22.3.7286"));
        assertFalse(ModPresence.eventDispatchCopies(null));
        assertFalse(ModPresence.eventDispatchCopies("0.0NONE"));
        assertFalse(ModPresence.eventDispatchCopies("1.18.2-22.0.0-custom.7100"));
    }

    @Test
    void versionGatesMatchAllThreeMarkersAcrossLocalVaultFixtures() throws Exception {
        Path libsDir = Path.of("libs");
        List<Path> jars = List.of();
        if (Files.isDirectory(libsDir)) {
            try (var files = Files.list(libsDir)) {
                jars = files.filter(path -> path.getFileName().toString().startsWith("the_vault-")
                        && path.toString().endsWith(".jar")).sorted().toList();
            }
        }
        Assumptions.assumeTrue(!jars.isEmpty(), "No local libs/the_vault-*.jar fixtures present");

        int cachedEvents = 0;
        int indexedModifiers = 0;
        for (Path jar : jars) {
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                String version = readJarVersion(zip);
                assertNotNull(version, "Missing Implementation-Version in " + jar);
                boolean hasBblib = readModsTomlHasBblib(zip);

                boolean jarHasOwnEventCache = readClassString(zip, "iskallia/vault/core/event/Event.class")
                        .contains("orderedListeners");
                boolean versionSaysEventCopies = ModPresence.eventDispatchCopies(version);
                assertEquals(!jarHasOwnEventCache, versionSaysEventCopies,
                        "Event gate mismatch for " + jar.getFileName() + " (" + version + ")");
                if (!versionSaysEventCopies) {
                    cachedEvents++;
                }

                String modifiersBytes = readClassString(zip, "iskallia/vault/core/vault/Modifiers.class");
                boolean jarHasModIndex = modifiersBytes.contains("getModifierGroup")
                        || modifiersBytes.contains("stacksOf");
                boolean versionSaysScans = ModPresence.cascadeStacksScanned(version, hasBblib);
                assertEquals(!jarHasModIndex, versionSaysScans,
                        "Cascade gate mismatch for " + jar.getFileName() + " (" + version + ", bblib=" + hasBblib + ")");
                if (!versionSaysScans) {
                    indexedModifiers++;
                }

                String itemStackBytes = readClassString(zip, "iskallia/vault/mixin/MixinItemStack.class");
                boolean jarHasEmptyFix = itemStackBytes.contains("keepEmptyStacksFreeOfEntityLinks");
                boolean versionSaysEmptyFix = ModPresence.emptyItemStackFixed(version);
                assertEquals(jarHasEmptyFix, versionSaysEmptyFix,
                        "EmptyItemStack gate mismatch for " + jar.getFileName() + " (" + version + ")");
            }
        }
        assertTrue(cachedEvents >= 3, "the Vault 22.0.0 (7152, 7209) and 3.22.0 fixtures are required");
        assertTrue(indexedModifiers >= 1, "the Asgard 3.21.62 fixture is required to verify bblib distinction");
    }

    private static String readJarVersion(ZipFile zip) throws Exception {
        ZipEntry mfEntry = zip.getEntry("META-INF/MANIFEST.MF");
        if (mfEntry == null) {
            return null;
        }
        try (InputStream stream = zip.getInputStream(mfEntry)) {
            Manifest manifest = new Manifest(stream);
            return manifest.getMainAttributes().getValue("Implementation-Version");
        }
    }

    private static boolean readModsTomlHasBblib(ZipFile zip) throws Exception {
        ZipEntry tomlEntry = zip.getEntry("META-INF/mods.toml");
        if (tomlEntry == null) {
            return false;
        }
        try (InputStream stream = zip.getInputStream(tomlEntry)) {
            String toml = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return toml.contains("modId=\"bblib\"") || toml.contains("modId = \"bblib\"");
        }
    }

    private static String readClassString(ZipFile zip, String entryName) throws Exception {
        ZipEntry entry = zip.getEntry(entryName);
        if (entry == null) {
            return "";
        }
        try (InputStream stream = zip.getInputStream(entry)) {
            return new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }
}
