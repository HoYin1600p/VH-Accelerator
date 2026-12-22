package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ForeignOverlapCoordinatorTest {
    @TempDir
    Path tempDir;

    @BeforeEach
    void reset() {
        ForeignOverlapCoordinator.resetForTest();
    }

    @Test
    void manifestInspectorChecksOnlyRegisteredMixinConfigs() throws Exception {
        Path jar = tempDir.resolve("memoryleakfix-sim.jar");
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(new Attributes.Name("MixinConfigs"), "memoryleakfix.mixins.json");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), manifest)) {
            writeEntry(out, "memoryleakfix.mixins.json", """
                    {
                      "package": "ca.fxco.memoryleakfix.mixin",
                      "mixins": ["tagKeyLeak.TagKey_internerMixin"]
                    }
                    """);
            // Unregistered legacy config must NOT block VHA's Drowned fix.
            writeEntry(out, "memoryleakfix-16.mixins.json", """
                    {
                      "package": "ca.fxco.memoryleakfix.mixin",
                      "mixins": ["drownedNavigationLeak.Drowned_navigationMixin"]
                    }
                    """);
        }

        assertTrue(ForeignManifestInspector.registersMixinInArchive(jar, "TagKey_internerMixin"));
        assertFalse(ForeignManifestInspector.registersMixinInArchive(jar, "Drowned_navigationMixin"));
        assertFalse(ForeignManifestInspector.registersMixinInArchive(jar, "NonExistentMixin"));
    }

    @Test
    void manifestInspectorFailsClosedOnMissingOrBrokenArchive() throws Exception {
        assertTrue(ForeignManifestInspector.registersMixinInArchive(tempDir.resolve("missing.jar"), "AnyMixin"));

        Path broken = tempDir.resolve("broken.jar");
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(new Attributes.Name("MixinConfigs"), "missing.mixins.json");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(broken), manifest)) {
            writeEntry(out, "other.txt", "hello");
        }
        assertTrue(ForeignManifestInspector.registersMixinInArchive(broken, "AnyMixin"));
    }

    @Test
    void canaryOverrideAcceptsExactOptionAndRejectsParentGroupFallback() {
        FakeOption exact = new FakeOption("mixin.entity.inactive_navigations");
        FakeConfig exactCfg = new FakeConfig(exact, "entity.inactive_navigations.Target");
        assertTrue(ForeignOverlapCoordinator.overrideExactOption(
                "inactive_navigations", "entity.inactive_navigations", exactCfg, "Canary"));
        assertTrue(exact.overridden);
        assertFalse(exact.overrideValue);
        assertEquals("vhaccelerator", exact.overrideMod);

        FakeOption parent = new FakeOption("mixin.entity");
        FakeConfig parentCfg = new FakeConfig(parent, "entity.inactive_navigations.Target");
        assertFalse(ForeignOverlapCoordinator.overrideExactOption(
                "inactive_navigations", "entity.inactive_navigations", parentCfg, "Canary"));
        assertFalse(parent.overridden);
    }

    @Test
    void canApplyWithoutForeignOverlapReturnsTrueWhenModNotLoaded() {
        assertTrue(ForeignOverlapCoordinator.canApplyWithoutForeignOverlap(
                "memoryleakfix", false, "TagKey_internerMixin"));
    }

    @Test
    void hasCaffeineClaimFailsClosedWithoutPriorOnLoadClaim() {
        assertTrue(ForeignOverlapCoordinator.hasCaffeineClaim(
                "inactive_navigations", "entity.inactive_navigations", false));
        assertFalse(ForeignOverlapCoordinator.hasCaffeineClaim(
                "inactive_navigations", "entity.inactive_navigations", true));
    }

    @Test
    void manifestInspectorFailsClosedWhenLoadingModListIsNull() {
        assertTrue(ForeignManifestInspector.registersMixin("memoryleakfix", "TagKey_internerMixin"));
    }

    private static void writeEntry(JarOutputStream out, String name, String content) throws Exception {
        out.putNextEntry(new JarEntry(name));
        out.write(content.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }

    public static final class FakeOption {
        private final String name;
        boolean overridden;
        boolean overrideValue = true;
        String overrideMod;

        FakeOption(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }

        public void addModOverride(boolean value, String modId) {
            this.overridden = true;
            this.overrideValue = value;
            this.overrideMod = modId;
        }
    }

    public static final class FakeConfig {
        private final FakeOption option;
        private final String expectedProbe;

        FakeConfig(FakeOption option, String expectedProbe) {
            this.option = option;
            this.expectedProbe = expectedProbe;
        }

        public FakeOption getEffectiveOptionForMixin(String mixinName) {
            return expectedProbe.equals(mixinName) ? option : null;
        }
    }
}
