package dev.hoyin1600p.vhaccelerator.mixin.plugin;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.backport.BackportFeature;
import dev.hoyin1600p.vhaccelerator.mixin.VHAcceleratorMixinPlugin;
import dev.hoyin1600p.vhaccelerator.mixin.bugfix.OffThreadDisconnectDeadlockMixin;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Verifies Forge-version gates for Vault 22.0.3-remastered.7297+ / 3.22.3.7297+ native
 * off-thread disconnect and Challenge/Elite controller initialization fixes.
 */
final class Vault7297GatesTest {
    private static final String BASE = "dev.hoyin1600p.vhaccelerator.mixin.";
    private static final String DISCONNECT = BASE + "bugfix.OffThreadDisconnectDeadlockMixin";
    private static final String CHALLENGE_CONTROLLER =
            BASE + "compat.vaulthunters.ChallengeControllerNullGuardMixin";
    private static final String ELITE_CONTROLLER =
            BASE + "compat.vaulthunters.EliteControllerNullZoneMixin";
    private static final List<String> STILL_NEEDED_CHALLENGE_MIXINS = List.of(
            BASE + "compat.vaulthunters.CrystalBuddingChunkLoadMixin",
            BASE + "compat.vaulthunters.ChallengeDataAccessor",
            BASE + "compat.vaulthunters.ChallengeDataNullKeyGuardMixin",
            BASE + "compat.vaulthunters.ChallengeDataUnloadGuardMixin",
            BASE + "compat.vaulthunters.ChallengeDataServerStartGuardMixin",
            BASE + "compat.vaulthunters.ChallengeManagerUnloadGuardMixin",
            BASE + "compat.vaulthunters.ChallengeAnimationUnloadGuardMixin",
            BASE + "compat.vaulthunters.RaidAnimationUnloadGuardMixin"
    );

    @Test
    void offThreadDisconnectAndControllerGatesDetectVault7297AndLaterByVersion() {
        for (String older : List.of(
                "1.18.2-20.0.3-remastered.6883",
                "1.18.2-22.0.0-remastered.7209",
                "1.18.2-22.0.1-remastered.7271",
                "1.18.2-22.0.2-remastered.7275",
                "1.18.2-22.0.3-remastered.7285",
                "1.18.2-22.0.3-remastered.7296",
                "1.18.2-22.0.3-remastered",
                "1.18.2-3.21.6.6884",
                "1.18.2-3.21.62",
                "1.18.2-3.22.2.7276",
                "1.18.2-3.22.3.7286",
                "1.18.2-3.22.3.7296",
                "1.18.2-3.22.3")) {
            assertFalse(ModPresence.offThreadDisconnectFixed(older), older);
            assertFalse(ModPresence.challengeControllerFixed(older), older);
        }

        for (String fixed : List.of(
                "1.18.2-22.0.3-remastered.7297",
                "1.18.2-22.0.3-remastered.7298",
                "1.18.2-22.0.4-remastered",
                "1.18.2-22.1.0-remastered",
                "1.18.2-3.22.3.7297",
                "1.18.2-3.22.3.7298",
                "1.18.2-3.22.4",
                "1.18.2-3.23.0")) {
            assertTrue(ModPresence.offThreadDisconnectFixed(fixed), fixed);
            assertTrue(ModPresence.challengeControllerFixed(fixed), fixed);
        }

        assertFalse(ModPresence.offThreadDisconnectFixed(null));
        assertFalse(ModPresence.offThreadDisconnectFixed("0.0NONE"));
        assertFalse(ModPresence.offThreadDisconnectFixed("1.18.2-22.0.3-custom.7297"));
        assertFalse(ModPresence.challengeControllerFixed(null));
        assertFalse(ModPresence.challengeControllerFixed("0.0NONE"));
        assertFalse(ModPresence.challengeControllerFixed("1.18.2-22.0.3-custom.7297"));
    }

    @Test
    void offThreadDisconnectMixinStepsAsideOnBothSidesWhenVaultShipsIt() {
        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder olderVault = new GateFactsBuilder();
            olderVault.physicalClient = client;
            olderVault.modListKnown = true;
            olderVault.fixVanillaGameplayBugs = true;
            olderVault.vaultHuntersLoaded = true;
            olderVault.vaultOffThreadDisconnectFixed = false;

            GateFactsBuilder fixedVault = new GateFactsBuilder();
            fixedVault.physicalClient = client;
            fixedVault.modListKnown = true;
            fixedVault.fixVanillaGameplayBugs = true;
            fixedVault.vaultHuntersLoaded = true;
            fixedVault.vaultOffThreadDisconnectFixed = true;

            GateFactsBuilder nonVault = new GateFactsBuilder();
            nonVault.physicalClient = client;
            nonVault.modListKnown = true;
            nonVault.fixVanillaGameplayBugs = true;
            nonVault.vaultHuntersLoaded = false;
            nonVault.vaultOffThreadDisconnectFixed = false;

            assertTrue(new MixinGateRules(olderVault.build(), NO_OP_INPUTS).shouldApply(DISCONNECT),
                    "Older Vault must keep VHA off-thread disconnect fix on client=" + client);
            assertFalse(new MixinGateRules(fixedVault.build(), NO_OP_INPUTS).shouldApply(DISCONNECT),
                    "Vault 7297+ must yield VHA off-thread disconnect fix on client=" + client);
            assertTrue(new MixinGateRules(nonVault.build(), NO_OP_INPUTS).shouldApply(DISCONNECT),
                    "Non-Vault packs must keep VHA off-thread disconnect fix on client=" + client);
        }
    }

    @Test
    void controllerInitMixinsStepAsideOnVault7297WhileChallengeDataGuardsStayActive() {
        for (boolean client : new boolean[] {true, false}) {
            GateFactsBuilder olderVault = new GateFactsBuilder();
            olderVault.physicalClient = client;
            olderVault.vaultHuntersLoaded = true;
            olderVault.vaultChallengeControllerFixed = false;

            GateFactsBuilder fixedVault = new GateFactsBuilder();
            fixedVault.physicalClient = client;
            fixedVault.vaultHuntersLoaded = true;
            fixedVault.vaultChallengeControllerFixed = true;

            MixinGateRules olderRules = new MixinGateRules(olderVault.build(), NO_OP_INPUTS);
            MixinGateRules fixedRules = new MixinGateRules(fixedVault.build(), NO_OP_INPUTS);

            assertTrue(olderRules.shouldApply(CHALLENGE_CONTROLLER));
            assertTrue(olderRules.shouldApply(ELITE_CONTROLLER));
            assertFalse(fixedRules.shouldApply(CHALLENGE_CONTROLLER),
                    "ChallengeControllerNullGuardMixin must yield on Vault 7297+ on client=" + client);
            assertFalse(fixedRules.shouldApply(ELITE_CONTROLLER),
                    "EliteControllerNullZoneMixin must yield on Vault 7297+ on client=" + client);

            for (String retained : STILL_NEEDED_CHALLENGE_MIXINS) {
                assertTrue(olderRules.shouldApply(retained), retained + " on older Vault");
                assertTrue(fixedRules.shouldApply(retained), retained + " must stay active on Vault 7297+");
            }
        }
    }

    @Test
    void offThreadDisconnectMixinYieldsToDefaultPriorityRedirectsWithOptionalRequireAndPostApplyProbe()
            throws IOException {
        String resource = OffThreadDisconnectDeadlockMixin.class.getName().replace('.', '/') + ".class";
        ClassNode node = new ClassNode();
        try (InputStream stream = Vault7297GatesTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertTrue(stream != null, "Missing bytecode for " + resource);
            new ClassReader(stream).accept(node, 0);
        }

        Integer priority = null;
        if (node.invisibleAnnotations != null) {
            for (AnnotationNode ann : node.invisibleAnnotations) {
                if ("Lorg/spongepowered/asm/mixin/Mixin;".equals(ann.desc) && ann.values != null) {
                    for (int i = 0; i + 1 < ann.values.size(); i += 2) {
                        if ("priority".equals(ann.values.get(i))) {
                            priority = (Integer) ann.values.get(i + 1);
                        }
                    }
                }
            }
        }
        assertTrue(priority != null && priority < 1000,
                "Expected @Mixin(priority < 1000) so default-priority (1000) Vault redirects win in Sponge Mixin PREINJECT, got "
                        + priority);

        Integer require = null;
        boolean hasFinalAnnotation = false;
        for (MethodNode method : node.methods) {
            if (!"vha$deferOffThreadDisconnect".equals(method.name)) {
                continue;
            }
            if (method.visibleAnnotations != null) {
                for (AnnotationNode ann : method.visibleAnnotations) {
                    if ("Lorg/spongepowered/asm/mixin/Final;".equals(ann.desc)) {
                        hasFinalAnnotation = true;
                    }
                    if ("Lorg/spongepowered/asm/mixin/injection/Redirect;".equals(ann.desc) && ann.values != null) {
                        for (int i = 0; i + 1 < ann.values.size(); i += 2) {
                            if ("require".equals(ann.values.get(i))) {
                                require = (Integer) ann.values.get(i + 1);
                            }
                        }
                    }
                }
            }
        }
        assertFalse(hasFinalAnnotation,
                "OffThreadDisconnectDeadlockMixin redirect must not be @Final so priority-1000 redirects can supersede it");
        assertTrue(Integer.valueOf(0).equals(require),
                "Expected @Redirect(require = 0) fallback safety net, got " + require);

        // Verify postApply diagnostic detects both applied and skipped states.
        ClassNode withoutCall = new ClassNode();
        MethodNode disconnectWithout = new MethodNode(Opcodes.ACC_PUBLIC, "disconnect",
                "(Lnet/minecraft/network/chat/Component;)V", null, null);
        disconnectWithout.instructions.add(new MethodInsnNode(
                Opcodes.INVOKEVIRTUAL, "net/minecraft/server/MinecraftServer",
                "executeBlocking", "(Ljava/lang/Runnable;)V", false));
        withoutCall.methods.add(disconnectWithout);
        assertFalse(VHAcceleratorMixinPlugin.hasOffThreadDisconnectRedirect(withoutCall));

        ClassNode withCall = new ClassNode();
        MethodNode disconnectWith = new MethodNode(Opcodes.ACC_PUBLIC, "disconnect",
                "(Lnet/minecraft/network/chat/Component;)V", null, null);
        disconnectWith.instructions.add(new MethodInsnNode(
                Opcodes.INVOKESPECIAL, "net/minecraft/server/network/ServerGamePacketListenerImpl",
                "redirect$zzb000$vha$deferOffThreadDisconnect",
                "(Lnet/minecraft/server/MinecraftServer;Ljava/lang/Runnable;)V", false));
        withCall.methods.add(disconnectWith);
        assertTrue(VHAcceleratorMixinPlugin.hasOffThreadDisconnectRedirect(withCall));
    }

    private static final GateInputs NO_OP_INPUTS = new GateInputs() {
        @Override
        public boolean debugEnabled() {
            return false;
        }

        @Override
        public boolean vhaOwns(BackportFeature feature) {
            return false;
        }

        @Override
        public boolean modernFixOptionEnabled(String option) {
            return false;
        }

        @Override
        public boolean modernFixDynamicResourcesEnabled() {
            return false;
        }

        @Override
        public void buildScapeInteropApplied() {
        }

        @Override
        public void ctmMixinApplied() {
        }

        @Override
        public void modernFixBakeDecision(boolean dynamicResources) {
        }
    };
}
