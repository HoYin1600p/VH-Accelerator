package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.VaultVersion;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Optional;
import net.minecraftforge.fml.loading.LoadingModList;

/** Questions about the early loaded-mod list that need more than a mod-id lookup. */
final class ModPresence {
    private ModPresence() {
    }

    static boolean worldZonesCompatible(LoadingModList modList) {
        try {
            if (modList == null || modList.getModFileById("the_vault") == null) return false;
            String version = modList.getMods().stream().filter(mod -> "the_vault".equals(mod.getModId()))
                    .map(mod -> mod.getVersion().toString()).findFirst().orElse(null);
            return dev.hoyin1600p.vhaccelerator.compat.worldzones.WorldZonesLayouts.supports(version, name -> {
                try {
                    var path = modList.getModFileById("the_vault").getFile().findResource(name + ".class");
                    return path != null && java.nio.file.Files.isRegularFile(path) ? java.nio.file.Files.readAllBytes(path) : null;
                } catch (Exception | LinkageError failure) { return null; }
            });
        } catch (RuntimeException | LinkageError failure) { return false; }
    }

    /** Presence is ownership: never compete with VHAPI even before its transforms run. */
    static boolean vaultCdfCompatible(LoadingModList modList) {
        try {
            if (modList == null || modList.getModFileById("the_vault") == null
                    || modList.getModFileById("vhapi") != null) return false;
            String version = modList.getMods().stream().filter(mod -> "the_vault".equals(mod.getModId()))
                    .map(mod -> mod.getVersion().toString()).findFirst().orElse(null);
            return vaultCdfCompatible(version, false, name -> {
                try {
                    java.nio.file.Path path = modList.getModFileById("the_vault").getFile()
                            .findResource(name + ".class");
                    return path == null || !java.nio.file.Files.isRegularFile(path)
                            ? null : java.nio.file.Files.readAllBytes(path);
                } catch (Exception | LinkageError unavailable) { return null; }
            });
        } catch (RuntimeException | LinkageError unavailable) { return false; }
    }

    /**
     * The lazy, compact distribution composes with VHAPI, so presence of VHAPI does not veto it here;
     * the final merged-owner verification decides who may own compute and getProbability.
     */
    static boolean vaultCdfLazyCompatible(LoadingModList modList) {
        try {
            if (modList == null || modList.getModFileById("the_vault") == null) return false;
            String version = modList.getMods().stream().filter(mod -> "the_vault".equals(mod.getModId()))
                    .map(mod -> mod.getVersion().toString()).findFirst().orElse(null);
            return dev.hoyin1600p.vhaccelerator.compat.VaultLootCdfLayouts.supports(version, name -> {
                try {
                    java.nio.file.Path path = modList.getModFileById("the_vault").getFile()
                            .findResource(name + ".class");
                    return path == null || !java.nio.file.Files.isRegularFile(path)
                            ? null : java.nio.file.Files.readAllBytes(path);
                } catch (Exception | LinkageError unavailable) { return null; }
            });
        } catch (RuntimeException | LinkageError unavailable) { return false; }
    }

    static boolean vaultCdfCompatible(String version, java.util.function.Function<String, byte[]> bytes) {
        return vaultCdfCompatible(version, false, bytes);
    }

    /** Shared production predicate; discovered metadata is never shortened or rewritten. */
    static boolean vaultCdfCompatible(String version, boolean vhapiPresent,
            java.util.function.Function<String, byte[]> bytes) {
        return !vhapiPresent && dev.hoyin1600p.vhaccelerator.compat.VaultLootCdfLayouts.supports(version, bytes);
    }

    /**
     * Vault 22.0.0-remastered+ and 3.22.0+ cache listeners in firing order, so VHA's dispatch
     * snapshot is only needed on older Vault releases. Detected from Forge's mod metadata.
     */
    static boolean vaultEventDispatchCopies(LoadingModList modList) {
        return eventDispatchCopies(VaultVersion.fromLoadingModList(modList));
    }

    static boolean eventDispatchCopies(String version) {
        return eventDispatchCopies(VaultVersion.parse(version));
    }

    private static boolean eventDispatchCopies(Optional<VaultVersion> version) {
        return version.filter(VaultVersion::isKnownTrack)
                .map(v -> !v.hasCachedEventListeners())
                .orElse(false);
    }

    /**
     * Newer Vault builds (22.0.1-remastered.7237+, 3.22.1.7237+/3.22.2+, and bblib-backed 3.21.62+
     * forks such as Asgard) index modifier stacks themselves and need no VHA cascade-stack
     * index. Plain custom MVP 3.21.62 (no {@code bblib} dependency) still scans and keeps VHA's
     * index. Detected from Forge's mod metadata without reading class files.
     */
    static boolean vaultStillScansCascadeStacks(LoadingModList modList) {
        return cascadeStacksScanned(
                VaultVersion.fromLoadingModList(modList),
                VaultVersion.declaresBblibDependency(modList)
        );
    }

    static boolean cascadeStacksScanned(String version) {
        return cascadeStacksScanned(version, false);
    }

    static boolean cascadeStacksScanned(String version, boolean hasBblibDependency) {
        return cascadeStacksScanned(VaultVersion.parse(version), hasBblibDependency);
    }

    private static boolean cascadeStacksScanned(Optional<VaultVersion> version, boolean hasBblibDependency) {
        return version.filter(VaultVersion::isKnownTrack)
                .map(v -> !v.hasModifierStackIndex(hasBblibDependency))
                .orElse(false);
    }

    /**
     * Vault 22.0.1-remastered.7237+ and 3.22.1.7237+/3.22.2+ cancel
     * {@code ItemStack.setEntityRepresentation} on empty stacks directly in Vault's own mixin.
     * Detected from Forge's mod metadata.
     */
    static boolean vaultEmptyItemStackFixed(LoadingModList modList) {
        return emptyItemStackFixed(VaultVersion.fromLoadingModList(modList));
    }

    static boolean emptyItemStackFixed(String version) {
        return emptyItemStackFixed(VaultVersion.parse(version));
    }

    private static boolean emptyItemStackFixed(Optional<VaultVersion> version) {
        return version.map(VaultVersion::hasEmptyItemStackEntityFix).orElse(false);
    }

    /**
     * Vault 22.0.3-remastered.7297+ and 3.22.3.7297+ ship their own {@code @Redirect} on
     * {@code ServerGamePacketListenerImpl.disconnect} ({@code MixinServerPlayNetHandler}).
     * Detected from Forge's mod metadata without reading class files.
     */
    static boolean vaultOffThreadDisconnectFixed(LoadingModList modList) {
        return offThreadDisconnectFixed(VaultVersion.fromLoadingModList(modList));
    }

    static boolean offThreadDisconnectFixed(String version) {
        return offThreadDisconnectFixed(VaultVersion.parse(version));
    }

    private static boolean offThreadDisconnectFixed(Optional<VaultVersion> version) {
        return version.map(VaultVersion::hasOffThreadDisconnectFix).orElse(false);
    }

    /**
     * Vault 22.0.3-remastered.7297+ and 3.22.3.7297+ initialize {@code uuid}/{@code curses} in
     * {@code ChallengeControllerBlockEntity.<init>} and guard null {@code zone} via
     * {@code EliteControllerBlockEntity#hasChallengeManager}. Detected from Forge's mod metadata
     * without reading class files.
     */
    static boolean vaultChallengeControllerFixed(LoadingModList modList) {
        return challengeControllerFixed(VaultVersion.fromLoadingModList(modList));
    }

    static boolean challengeControllerFixed(String version) {
        return challengeControllerFixed(VaultVersion.parse(version));
    }

    private static boolean challengeControllerFixed(Optional<VaultVersion> version) {
        return version.map(VaultVersion::hasChallengeControllerInitFix).orElse(false);
    }

    /**
     * Official VH3 (3.21.5/3.21.6, 3.22.x+) and Remastered (20.0.x+, 22.0.x+) builds never ship a
     * {@code DeadVaults} class; custom 3.21.62+ forks (or unparseable builds) retain the resource
     * presence check.
     */
    static boolean vaultDeadVaultsPresent(LoadingModList modList) {
        Optional<VaultVersion> version = VaultVersion.fromLoadingModList(modList);
        if (version.isPresent() && version.get().isKnownTrack() && !version.get().mayShipDeadVaults()) {
            return false;
        }
        return hasResourceFailClosed(modList, VaultVersion.MOD_ID,
                "iskallia/vault/world/data/DeadVaults.class");
    }

    /** The data-owner optimization admits one reviewed physical archive and Guava layout. */
    static boolean buildingGadgetsTemplatesCompatible(LoadingModList modList) {
        if (!hasVersion(modList, "buildinggadgets",
                dev.hoyin1600p.vhaccelerator.compat.buildinggadgets.BuildingGadgetsTemplateLayouts.VERSION)) return false;
        try {
            return dev.hoyin1600p.vhaccelerator.compat.buildinggadgets.BuildingGadgetsTemplateLayouts.supportsArchive(
                    modList.getModFileById("buildinggadgets").getFile().getFilePath(),
                    dev.hoyin1600p.vhaccelerator.compat.buildinggadgets.BuildingGadgetsTemplateLayouts.VERSION);
        } catch (RuntimeException | LinkageError unavailable) { return false; }
    }

    /** Whether the mod file of {@code modId} contains the class resource {@code path}; failures mean false. */
    static boolean hasResource(LoadingModList modList, String modId, String path) {
        try {
            if (modList == null || modList.getModFileById(modId) == null) {
                return false;
            }
            java.nio.file.Path found = modList.getModFileById(modId).getFile().findResource(path);
            return found != null && java.nio.file.Files.exists(found);
        } catch (Exception failure) {
            return false;
        }
    }

    /**
     * Whether the mod file of {@code modId} contains the resource {@code path}, failing closed
     * ({@code true}) when {@code modList} is unavailable or probing the installed mod archive throws.
     * Used for yield checks so a probe error never causes VHA to apply alongside a conflicting fix.
     */
    static boolean hasResourceFailClosed(LoadingModList modList, String modId, String path) {
        if (modList == null) {
            return true;
        }
        try {
            var modFile = modList.getModFileById(modId);
            if (modFile == null) {
                return false;
            }
            java.nio.file.Path found = modFile.getFile().findResource(path);
            return found != null && java.nio.file.Files.exists(found);
        } catch (Exception | LinkageError failure) {
            return true;
        }
    }

    /**
     * Returns the canonical path to the verified Lightspeed archive when version,
     * {@code GlobalCache.class} resource presence, and SHA-256 all match; returns {@code null}
     * on any mismatch or probe failure without propagating to callers.
     */
    static Path lightspeedAuthorizedArchive(LoadingModList modList) {
        try {
            if (!hasVersion(
                    modList,
                    LightspeedCoordinator.LIGHTSPEED_MOD_ID,
                    LightspeedCoordinator.VERIFIED_LIGHTSPEED_VERSION)
                    || !hasResource(
                            modList,
                            LightspeedCoordinator.LIGHTSPEED_MOD_ID,
                            LightspeedCoordinator.GLOBAL_CACHE_RESOURCE)) {
                return null;
            }
            Path archive = modList.getModFileById(LightspeedCoordinator.LIGHTSPEED_MOD_ID)
                    .getFile()
                    .getFilePath();
            if (archive == null) {
                return null;
            }
            Path realArchive = archive.toRealPath();
            if (!Files.isRegularFile(realArchive)) {
                return null;
            }
            if (!matchesArchiveSha256(realArchive, LightspeedCoordinator.VERIFIED_LIGHTSPEED_SHA256)) {
                return null;
            }
            return realArchive;
        } catch (Exception | LinkageError failure) {
            return null;
        }
    }

    static boolean matchesArchiveSha256(Path archive, String expectedHex) {
        if (archive == null || expectedHex == null || !Files.isRegularFile(archive)) {
            return false;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            try (InputStream in = Files.newInputStream(archive)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            byte[] hash = digest.digest();
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >>> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            byte[] actualBytes = hex.toString().getBytes(StandardCharsets.US_ASCII);
            byte[] expectedBytes = expectedHex.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII);
            return MessageDigest.isEqual(actualBytes, expectedBytes);
        } catch (Exception | LinkageError failure) {
            return false;
        }
    }

    /** Whether {@code modId} is loaded at exactly {@code expectedVersion}. */
    static boolean hasVersion(
            LoadingModList modList,
            String modId,
            String expectedVersion
    ) {
        if (modList == null || modList.getModFileById(modId) == null) {
            return false;
        }
        return modList.getMods().stream()
                .filter(mod -> modId.equals(mod.getModId()))
                .anyMatch(mod -> expectedVersion.equals(
                        mod.getVersion().toString()
                ));
    }
}
