package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

class VaultChallengeControllerGuardTest {
    @BeforeEach
    void resetState() {
        VaultChallengeControllerGuard.resetForTesting();
    }

    @Test
    void nullGuardStaysActiveIfUpgradedToConcurrentMapEvenWhenToggledOffLive() {
        assertTrue(VaultChallengeControllerPolicy.shouldApplyNullGuard(true, false));
        assertTrue(VaultChallengeControllerPolicy.shouldApplyNullGuard(true, true));
        assertTrue(VaultChallengeControllerPolicy.shouldApplyNullGuard(false, true),
                "Disabling live must not expose a VHA-installed ConcurrentHashMap to unguarded null keys");
        assertFalse(VaultChallengeControllerPolicy.shouldApplyNullGuard(false, false));
    }

    @Test
    void upgradeManagersMapConvertsHashMapToConcurrentHashMapAndSkipsNullEntries() {
        UUID existingKey = UUID.randomUUID();
        Map<UUID, String> legacyMap = new HashMap<>();
        legacyMap.put(existingKey, "valid-manager");
        legacyMap.put(null, "corrupt-null-key");
        legacyMap.put(UUID.randomUUID(), null);

        Map<UUID, String> upgraded = VaultChallengeControllerPolicy.upgradeManagersMapIfNeeded(legacyMap, true);
        assertNotSame(legacyMap, upgraded);
        assertInstanceOf(ConcurrentHashMap.class, upgraded);
        assertEquals(1, upgraded.size());
        assertEquals("valid-manager", upgraded.get(existingKey));
    }

    @Test
    void upgradeManagersMapLeavesConcurrentMapOrDisabledSettingUntouched() {
        ConcurrentHashMap<UUID, String> concurrent = new ConcurrentHashMap<>();
        UUID key = UUID.randomUUID();
        concurrent.put(key, "already-concurrent");
        assertSame(concurrent, VaultChallengeControllerPolicy.upgradeManagersMapIfNeeded(concurrent, true));

        HashMap<UUID, String> legacy = new HashMap<>();
        legacy.put(key, "legacy");
        assertSame(legacy, VaultChallengeControllerPolicy.upgradeManagersMapIfNeeded(legacy, false));
        assertNull(VaultChallengeControllerPolicy.upgradeManagersMapIfNeeded(null, true));
    }

    @Test
    void ensureUuidAndCursesListSelfHealNullValuesAndKeepExistingInstances() {
        UUID existing = UUID.randomUUID();
        BlockPos pos = new BlockPos(399, 14, -165);
        assertSame(existing, VaultChallengeControllerGuard.ensureUuid(existing, "onTick", pos));
        assertEquals(0L, VaultChallengeControllerGuard.repairedUuids());

        UUID repaired = VaultChallengeControllerGuard.ensureUuid(null, "onTick", pos);
        assertNotNull(repaired);
        assertEquals(1L, VaultChallengeControllerGuard.repairedUuids());

        List<String> existingCurses = List.of("blindness");
        assertSame(existingCurses, VaultChallengeControllerGuard.ensureCursesList(existingCurses, "saveAdditional", pos));
        assertEquals(0L, VaultChallengeControllerGuard.repairedCurses());

        List<String> repairedCurses = VaultChallengeControllerGuard.ensureCursesList(null, "saveAdditional", pos);
        assertNotNull(repairedCurses);
        assertTrue(repairedCurses.isEmpty());
        assertEquals(1L, VaultChallengeControllerGuard.repairedCurses());

        VaultChallengeControllerGuard.recordNullLookupBlocked("ChallengeData.contains");
        VaultChallengeControllerGuard.recordNullEliteZoneSkipped(pos);
        assertEquals(1L, VaultChallengeControllerGuard.blockedNullLookups());
        assertEquals(1L, VaultChallengeControllerGuard.blockedNullEliteZones());
    }

    @Test
    void mixinTargetsAndDescriptorsMatchCompiledMixinsAndRealVaultJar() throws Exception {
        ClassNode controllerMixin = readClassFromClasspath(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/ChallengeControllerNullGuardMixin.class");
        assertMixinTargets(controllerMixin, "iskallia/vault/block/entity/challenge/ChallengeControllerBlockEntity");
        assertNotEqualsFalseRemap(controllerMixin);
        assertFalse(hasFieldAnnotation(controllerMixin, "curses", "Lorg/spongepowered/asm/mixin/Shadow;"),
                "ChallengeControllerNullGuardMixin must initialize curses reflectively so pre-curses Vault builds step aside cleanly");
        assertTrue(hasInjectTargetMethod(controllerMixin, "<init>"));
        assertTrue(hasInjectTargetMethod(controllerMixin, "onTick"));
        assertTrue(hasInjectTargetMethod(controllerMixin, "saveAdditional"));

        ClassNode dataMixin = readClassFromClasspath(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/ChallengeDataNullKeyGuardMixin.class");
        assertMixinTargets(dataMixin, "iskallia/vault/world/data/ChallengeData");
        assertTrue(hasFieldAnnotation(dataMixin, "managers", "Lorg/spongepowered/asm/mixin/Mutable;"));
        assertTrue(hasInjectTargetMethod(dataMixin, "<init>"));
        assertTrue(hasInjectTargetMethod(dataMixin, "contains"));
        assertTrue(hasInjectTargetMethod(dataMixin, "get(Ljava/util/UUID;)Ljava/util/Optional;"));
        assertTrue(hasInjectTargetMethod(dataMixin, "remove"));
        assertTrue(hasInjectTargetMethod(dataMixin, "add"));

        ClassNode eliteMixin = readClassFromClasspath(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/vaulthunters/EliteControllerNullZoneMixin.class");
        assertMixinTargets(eliteMixin, "iskallia/vault/block/entity/challenge/EliteControllerBlockEntity");
        assertTrue(hasRedirectTarget(
                eliteMixin,
                "createManager()Liskallia/vault/core/vault/challenge/elite/EliteChallengeManager;",
                "Liskallia/vault/core/world/storage/BlockCuboid;rotate(Lnet/minecraft/world/level/block/Rotation;Lnet/minecraft/core/BlockPos;Z)Liskallia/vault/core/world/storage/BlockCuboid;"));
        assertTrue(hasRedirectTarget(
                eliteMixin,
                "createManager()Liskallia/vault/core/vault/challenge/elite/EliteChallengeManager;",
                "Liskallia/vault/core/world/storage/BlockCuboid;offset(Lnet/minecraft/core/Vec3i;)Liskallia/vault/core/world/storage/BlockCuboid;"));

        String vaultJarPath = System.getProperty("vha.test.vaultApiJar");
        assertNotNull(vaultJarPath, "vha.test.vaultApiJar system property must be configured in build.gradle");
        Path jarFile = Path.of(vaultJarPath);
        assertTrue(Files.isRegularFile(jarFile), "Vault API jar must exist: " + jarFile);

        try (JarFile jar = new JarFile(jarFile.toFile())) {
            ClassNode controller = readClassFromJar(
                    jar, "iskallia/vault/block/entity/challenge/ChallengeControllerBlockEntity.class");
            assertTrue(hasField(controller, "uuid", "Ljava/util/UUID;"),
                    "ChallengeControllerBlockEntity must declare uuid");
            assertTrue(hasField(controller, "curses", "Ljava/util/List;"),
                    "ChallengeControllerBlockEntity must declare curses");
            assertTrue(hasMethod(controller, "<init>",
                    "(Lnet/minecraft/world/level/block/entity/BlockEntityType;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V"));
            assertTrue(hasMethod(controller, "onTick",
                    "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V"));
            assertTrue(hasMethod(controller, "saveAdditional", "(Lnet/minecraft/nbt/CompoundTag;)V")
                    || hasMethod(controller, "m_183515_", "(Lnet/minecraft/nbt/CompoundTag;)V"),
                    "ChallengeControllerBlockEntity must declare saveAdditional / m_183515_");

            ClassNode challengeData = readClassFromJar(jar, "iskallia/vault/world/data/ChallengeData.class");
            assertTrue(hasField(challengeData, "managers", "Ljava/util/Map;"));
            assertTrue(hasMethod(challengeData, "<init>", "()V"));
            assertTrue(hasMethod(challengeData, "contains", "(Ljava/util/UUID;)Z"));
            assertTrue(hasMethod(challengeData, "get", "(Ljava/util/UUID;)Ljava/util/Optional;"));
            assertTrue(hasMethod(challengeData, "remove", "(Ljava/util/UUID;)V"));
            assertTrue(hasMethod(challengeData, "add",
                    "(Lnet/minecraft/server/level/ServerLevel;Liskallia/vault/core/vault/challenge/base/ChallengeManager;)V"));

            ClassNode eliteController = readClassFromJar(
                    jar, "iskallia/vault/block/entity/challenge/EliteControllerBlockEntity.class");
            MethodNode createManager = findMethod(
                    eliteController,
                    "createManager",
                    "()Liskallia/vault/core/vault/challenge/elite/EliteChallengeManager;");
            assertNotNull(createManager, "EliteControllerBlockEntity.createManager() must exist");
            assertTrue(containsInvoke(
                    createManager,
                    "iskallia/vault/core/world/storage/BlockCuboid",
                    "rotate",
                    "(Lnet/minecraft/world/level/block/Rotation;Lnet/minecraft/core/BlockPos;Z)Liskallia/vault/core/world/storage/BlockCuboid;"));
            assertTrue(containsInvoke(
                    createManager,
                    "iskallia/vault/core/world/storage/BlockCuboid",
                    "offset",
                    "(Lnet/minecraft/core/Vec3i;)Liskallia/vault/core/world/storage/BlockCuboid;"));
        }
    }

    private static ClassNode readClassFromClasspath(String resource) throws IOException {
        try (InputStream in = VaultChallengeControllerGuardTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing compiled class resource: " + resource);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }

    private static ClassNode readClassFromJar(JarFile jar, String entryName) throws IOException {
        JarEntry entry = jar.getJarEntry(entryName);
        assertNotNull(entry, "Missing entry in Vault jar: " + entryName);
        try (InputStream in = jar.getInputStream(entry)) {
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        }
    }

    private static boolean hasField(ClassNode node, String name, String desc) {
        for (FieldNode field : node.fields) {
            if (name.equals(field.name) && desc.equals(field.desc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasFieldAnnotation(ClassNode node, String fieldName, String annotationDesc) {
        for (FieldNode field : node.fields) {
            if (fieldName.equals(field.name)
                    && (findAnnotation(field.invisibleAnnotations, annotationDesc) != null
                    || findAnnotation(field.visibleAnnotations, annotationDesc) != null)) {
                return true;
            }
        }
        return false;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        for (MethodNode method : node.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }

    private static boolean hasMethod(ClassNode node, String name, String desc) {
        return findMethod(node, name, desc) != null;
    }

    private static boolean containsInvoke(MethodNode method, String owner, String name, String desc) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call
                    && owner.equals(call.owner)
                    && name.equals(call.name)
                    && desc.equals(call.desc)) {
                return true;
            }
        }
        return false;
    }

    private static void assertMixinTargets(ClassNode node, String expectedInternalName) {
        AnnotationNode mixin = findAnnotation(node.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;");
        assertNotNull(mixin, "Missing @Mixin on " + node.name);
        Object value = annotationValue(mixin, "value");
        assertNotNull(value, "Missing @Mixin value on " + node.name);
        @SuppressWarnings("unchecked")
        List<Type> targets = (List<Type>) value;
        assertTrue(targets.stream().anyMatch(t -> expectedInternalName.equals(t.getInternalName())),
                node.name + " must target " + expectedInternalName);
    }

    private static void assertNotEqualsFalseRemap(ClassNode node) {
        AnnotationNode mixin = findAnnotation(node.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;");
        assertNotNull(mixin);
        Object remap = annotationValue(mixin, "remap");
        assertFalse(Boolean.FALSE.equals(remap),
                node.name + " must keep class-level remap=true so saveAdditional remaps to vanilla SRG m_183515_");
    }

    private static boolean hasInjectTargetMethod(ClassNode node, String targetMethod) {
        for (MethodNode method : node.methods) {
            AnnotationNode inject = findAnnotation(method.invisibleAnnotations,
                    "Lorg/spongepowered/asm/mixin/injection/Inject;");
            if (inject == null) {
                inject = findAnnotation(method.visibleAnnotations,
                        "Lorg/spongepowered/asm/mixin/injection/Inject;");
            }
            if (inject != null) {
                Object methods = annotationValue(inject, "method");
                if (methods instanceof List<?> list && list.contains(targetMethod)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasRedirectTarget(ClassNode node, String targetMethod, String expectedInvokeTarget) {
        for (MethodNode method : node.methods) {
            AnnotationNode redirect = findAnnotation(method.invisibleAnnotations,
                    "Lorg/spongepowered/asm/mixin/injection/Redirect;");
            if (redirect == null) {
                redirect = findAnnotation(method.visibleAnnotations,
                        "Lorg/spongepowered/asm/mixin/injection/Redirect;");
            }
            if (redirect != null) {
                Object methods = annotationValue(redirect, "method");
                Object at = annotationValue(redirect, "at");
                if (methods instanceof List<?> list && list.contains(targetMethod)
                        && at instanceof AnnotationNode atNode
                        && expectedInvokeTarget.equals(annotationValue(atNode, "target"))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static AnnotationNode findAnnotation(List<AnnotationNode> annotations, String desc) {
        if (annotations == null) {
            return null;
        }
        for (AnnotationNode ann : annotations) {
            if (desc.equals(ann.desc)) {
                return ann;
            }
        }
        return null;
    }

    private static Object annotationValue(AnnotationNode ann, String key) {
        if (ann.values == null) {
            return null;
        }
        for (int i = 0; i + 1 < ann.values.size(); i += 2) {
            if (key.equals(ann.values.get(i))) {
                return ann.values.get(i + 1);
            }
        }
        return null;
    }
}
