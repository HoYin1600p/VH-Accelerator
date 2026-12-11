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
import org.junit.jupiter.api.Test;

/**
 * Verifies VHA's Forge-version event-dispatch and cascade gates agree with real Vault JARs
 * without runtime bytecode scanning.
 */
class VaultEventDispatchGateTest {
    @Test
    void versionGateMatchesEventAndModifierFixturesWhenPresent() throws Exception {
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

        Path libsDir = Path.of("libs");
        if (!Files.isDirectory(libsDir)) {
            return;
        }
        List<Path> jars;
        try (var files = Files.list(libsDir)) {
            jars = files.filter(path -> path.getFileName().toString().startsWith("the_vault-")
                    && path.toString().endsWith(".jar")).sorted().toList();
        }
        if (jars.isEmpty()) {
            return;
        }
        int cached = 0;
        for (Path jar : jars) {
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                String version = readJarVersion(zip);
                assertNotNull(version, "Missing Implementation-Version in " + jar);
                ZipEntry eventEntry = zip.getEntry("iskallia/vault/core/event/Event.class");
                String eventBytes;
                try (InputStream stream = zip.getInputStream(eventEntry)) {
                    eventBytes = new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);
                }
                boolean jarHasOwnCache = eventBytes.contains("orderedListeners");
                boolean versionSaysCopies = ModPresence.eventDispatchCopies(version);
                assertEquals(!jarHasOwnCache, versionSaysCopies, jar + " (" + version + ")");
                if (!versionSaysCopies) {
                    cached++;
                }
            }
        }
        assertTrue(cached >= 3, "expected at least the Vault 22.0.0 (7152, 7209) and 3.22.0 fixtures");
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
}
