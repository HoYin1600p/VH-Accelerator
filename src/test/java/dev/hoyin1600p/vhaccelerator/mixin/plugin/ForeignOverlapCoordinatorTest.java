package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ForeignOverlapCoordinatorTest {
    @BeforeEach
    void reset() {
        ForeignOverlapCoordinator.resetForTest();
    }

    @Test
    void removesOnlyTargetMixinAndLeavesSiblingsIntact() {
        FakePlugin plugin = new FakePlugin();
        FakeMixinConfig cfg = new FakeMixinConfig(
                "com.example.mixin",
                new ArrayList<>(List.of("a.TargetMixin", "b.SiblingMixin")),
                new ArrayList<>(List.of("c.ClientMixin")),
                new ArrayList<>(),
                new FakePluginHandle(plugin),
                false
        );

        boolean ok = ForeignMixinSuppressor.suppressInConfigObject(
                "test_feature",
                "ExampleMod",
                "example.mixins.json",
                new FakeConfigWrapper(cfg),
                "com.example.mixin.a.TargetMixin"
        );

        assertTrue(ok);
        assertEquals(List.of("b.SiblingMixin"), cfg.mixinClasses);
        assertEquals(List.of("c.ClientMixin"), cfg.mixinClassesClient);
        assertFalse(cfg.plugin.plugin.shouldApplyMixin("net.minecraft.Target", "com.example.mixin.a.TargetMixin"));
        assertTrue(cfg.plugin.plugin.shouldApplyMixin("net.minecraft.Other", "com.example.mixin.b.SiblingMixin"));
        assertTrue(ForeignMixinSuppressor.isSuppressed("com.example.mixin.a.TargetMixin"));
    }

    @Test
    void accumulatesMultipleSuppressedMixinsOnSamePluginProxy() {
        FakePlugin plugin = new FakePlugin();
        FakeMixinConfig cfg = new FakeMixinConfig(
                "com.example.mixin",
                new ArrayList<>(List.of("FirstMixin", "SecondMixin", "KeepMixin")),
                new ArrayList<>(),
                new ArrayList<>(),
                new FakePluginHandle(plugin),
                false
        );
        FakeConfigWrapper wrapper = new FakeConfigWrapper(cfg);

        assertTrue(ForeignMixinSuppressor.suppressInConfigObject(
                "f1", "ExampleMod", "example.mixins.json", wrapper, "com.example.mixin.FirstMixin"));
        assertTrue(ForeignMixinSuppressor.suppressInConfigObject(
                "f2", "ExampleMod", "example.mixins.json", wrapper, "com.example.mixin.SecondMixin"));

        assertEquals(List.of("KeepMixin"), cfg.mixinClasses);
        assertFalse(cfg.plugin.plugin.shouldApplyMixin("T", "com.example.mixin.FirstMixin"));
        assertFalse(cfg.plugin.plugin.shouldApplyMixin("T", "com.example.mixin.SecondMixin"));
        assertTrue(cfg.plugin.plugin.shouldApplyMixin("T", "com.example.mixin.KeepMixin"));
    }

    @Test
    void failsClosedWhenConfigAlreadyPrepared() {
        FakePlugin plugin = new FakePlugin();
        FakeMixinConfig cfg = new FakeMixinConfig(
                "com.example.mixin",
                new ArrayList<>(List.of("TargetMixin", "SiblingMixin")),
                new ArrayList<>(),
                new ArrayList<>(),
                new FakePluginHandle(plugin),
                true
        );

        boolean ok = ForeignMixinSuppressor.suppressInConfigObject(
                "test_feature",
                "ExampleMod",
                "example.mixins.json",
                new FakeConfigWrapper(cfg),
                "com.example.mixin.TargetMixin"
        );

        assertFalse(ok);
        assertEquals(List.of("TargetMixin", "SiblingMixin"), cfg.mixinClasses);
        assertTrue(cfg.plugin.plugin.shouldApplyMixin("T", "com.example.mixin.TargetMixin"));
    }

    @Test
    void handlesImmutableMixinListsSafely() {
        FakeMixinConfig cfg = new FakeMixinConfig(
                "com.example.mixin",
                List.of("OnlyTargetMixin", "SiblingMixin"),
                List.of(),
                List.of(),
                null,
                false
        );

        boolean ok = ForeignMixinSuppressor.suppressInConfigObject(
                "test_feature",
                "ExampleMod",
                "example.mixins.json",
                new FakeConfigWrapper(cfg),
                "com.example.mixin.OnlyTargetMixin"
        );

        assertTrue(ok);
        assertEquals(List.of("SiblingMixin"), cfg.mixinClasses);
    }

    @Test
    void returnsFalseWhenTargetMixinAbsent() {
        FakeMixinConfig cfg = new FakeMixinConfig(
                "com.example.mixin",
                new ArrayList<>(List.of("OtherMixin")),
                new ArrayList<>(),
                new ArrayList<>(),
                null,
                false
        );

        boolean ok = ForeignMixinSuppressor.suppressInConfigObject(
                "test_feature",
                "ExampleMod",
                "example.mixins.json",
                new FakeConfigWrapper(cfg),
                "com.example.mixin.MissingMixin"
        );

        assertFalse(ok);
        assertEquals(List.of("OtherMixin"), cfg.mixinClasses);
    }

    @Test
    void claimSingleMixinYieldsWhenModLoadedAndConfigAbsent() {
        assertTrue(ForeignOverlapCoordinator.claimSingleMixin(
                "test_feature", "ExampleMod", false, "nonexistent.mixins.json", "com.example.Missing"));
        assertFalse(ForeignOverlapCoordinator.claimSingleMixin(
                "test_feature", "ExampleMod", true, "nonexistent.mixins.json", "com.example.Missing"));
        assertFalse(ForeignOverlapCoordinator.claimSingleMixin(
                "test_feature", "ExampleMod", true, "nonexistent.mixins.json", "com.example.Missing"));
    }

    private static final class FakeConfigWrapper {
        @SuppressWarnings("unused")
        private final FakeMixinConfig config;

        FakeConfigWrapper(FakeMixinConfig config) {
            this.config = config;
        }
    }

    private static final class FakePluginHandle {
        private IMixinConfigPlugin plugin;

        FakePluginHandle(IMixinConfigPlugin plugin) {
            this.plugin = plugin;
        }
    }

    private static final class FakeMixinConfig {
        @SuppressWarnings("unused")
        private final String mixinPackage;
        private List<String> mixinClasses;
        private List<String> mixinClassesClient;
        @SuppressWarnings("unused")
        private List<String> mixinClassesServer;
        private final FakePluginHandle plugin;
        @SuppressWarnings("unused")
        private final boolean prepared;

        FakeMixinConfig(
                String mixinPackage,
                List<String> mixinClasses,
                List<String> mixinClassesClient,
                List<String> mixinClassesServer,
                FakePluginHandle plugin,
                boolean prepared
        ) {
            this.mixinPackage = mixinPackage;
            this.mixinClasses = mixinClasses;
            this.mixinClassesClient = mixinClassesClient;
            this.mixinClassesServer = mixinClassesServer;
            this.plugin = plugin;
            this.prepared = prepared;
        }
    }

    private static final class FakePlugin implements IMixinConfigPlugin {
        @Override public void onLoad(String mixinPackage) {}
        @Override public String getRefMapperConfig() { return null; }
        @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) { return true; }
        @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
        @Override public List<String> getMixins() { return List.of(); }
        @Override public void preApply(String t, ClassNode c, String m, IMixinInfo i) {}
        @Override public void postApply(String t, ClassNode c, String m, IMixinInfo i) {}
    }
}
