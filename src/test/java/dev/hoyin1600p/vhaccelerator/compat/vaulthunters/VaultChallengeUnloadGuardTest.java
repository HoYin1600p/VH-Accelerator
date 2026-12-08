package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeConfigSpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import sun.misc.Unsafe;

class VaultChallengeUnloadGuardTest {
    @BeforeAll
    static void fakeBootstrap() throws ReflectiveOperationException {
        SharedConstants.tryDetectVersion();
        Field guard = Bootstrap.class.getDeclaredField("isBootstrapped");
        guard.setAccessible(true);
        guard.setBoolean(null, true);
        if (Registry.REGISTRY.keySet().isEmpty()) {
            throw new IllegalStateException("Expected built-in registries");
        }
    }

    @Test
    void settingDefaultsOnLiveWithoutRestart() {
        ForgeConfigSpec.ValueSpec spec = VHAcceleratorConfig.COMMON_SPEC.getSpec().get(
                List.of("compatibility", "fixVaultChallengeUnloadHang"));
        assertEquals(Boolean.TRUE, spec.getDefault());
        assertFalse(spec.needsWorldRestart());
        assertTrue(spec.getComment().contains("Read live"));
    }

    @Test
    void isWorldActiveRejectsNullStoppedDeregisteredAndDeletingWorlds() throws Exception {
        Unsafe unsafe = unsafe();
        ResourceKey<Level> liveDim = ResourceKey.create(
                Registry.DIMENSION_REGISTRY, new ResourceLocation("the_vault", "vault_live"));
        ResourceKey<Level> unloadedDim = ResourceKey.create(
                Registry.DIMENSION_REGISTRY, new ResourceLocation("the_vault", "vault_unloaded"));

        MinecraftServer server = (MinecraftServer) unsafe.allocateInstance(DedicatedServer.class);
        ServerLevel liveWorld = (ServerLevel) unsafe.allocateInstance(ServerLevel.class);
        ServerLevel unloadedWorld = (ServerLevel) unsafe.allocateInstance(ServerLevel.class);

        setField(Level.class, liveWorld, "dimension", liveDim);
        setField(ServerLevel.class, liveWorld, "server", server);
        setField(Level.class, unloadedWorld, "dimension", unloadedDim);
        setField(ServerLevel.class, unloadedWorld, "server", server);

        Map<ResourceKey<Level>, ServerLevel> levels = new LinkedHashMap<>();
        levels.put(liveDim, liveWorld);
        setField(MinecraftServer.class, server, "levels", levels);

        assertFalse(VaultChallengeUnloadPolicy.isWorldActive(null, false));
        assertTrue(VaultChallengeUnloadPolicy.isWorldActive(liveWorld, false));
        assertFalse(VaultChallengeUnloadPolicy.isWorldActive(liveWorld, true),
                "VirtualWorld marked for deletion must be treated as inactive");
        assertFalse(VaultChallengeUnloadPolicy.isWorldActive(unloadedWorld, false),
                "World removed from server.levels must be treated as inactive");

        setField(MinecraftServer.class, server, "stopped", true);
        assertFalse(VaultChallengeUnloadPolicy.isWorldActive(liveWorld, false),
                "Stopped server worlds must be treated as inactive");
    }

    @Test
    void shouldDetachOnWorldUnloadSkipsNormalServerStopAndStillLoadedLevels() throws Exception {
        Unsafe unsafe = unsafe();
        ResourceKey<Level> vaultDim = ResourceKey.create(
                Registry.DIMENSION_REGISTRY, new ResourceLocation("the_vault", "vault_shutdown_test"));

        MinecraftServer server = (MinecraftServer) unsafe.allocateInstance(DedicatedServer.class);
        ServerLevel vaultWorld = (ServerLevel) unsafe.allocateInstance(ServerLevel.class);
        setField(Level.class, vaultWorld, "dimension", vaultDim);
        setField(ServerLevel.class, vaultWorld, "server", server);

        Map<ResourceKey<Level>, ServerLevel> levels = new LinkedHashMap<>();
        levels.put(vaultDim, vaultWorld);
        setField(MinecraftServer.class, server, "levels", levels);

        // Normal server stop / singleplayer save-and-quit: running=false, level still in levels.
        setField(MinecraftServer.class, server, "running", false);
        setField(MinecraftServer.class, server, "stopped", false);
        assertFalse(VaultChallengeUnloadPolicy.shouldDetachOnWorldUnload(vaultWorld),
                "Normal server stop must never detach or destroy live challenge rooms");

        // Even if removed from levels during shutdown, running=false must still skip.
        levels.remove(vaultDim);
        assertFalse(VaultChallengeUnloadPolicy.shouldDetachOnWorldUnload(vaultWorld),
                "Shutdown unload must never run challenge cleanup");

        // Running server where level is STILL registered in server.levels must skip.
        levels.put(vaultDim, vaultWorld);
        setField(MinecraftServer.class, server, "running", true);
        assertFalse(VaultChallengeUnloadPolicy.shouldDetachOnWorldUnload(vaultWorld),
                "Unload event for a level still registered in server.levels must skip");

        // Live VirtualWorlds.unload removes the dimension from server.levels before posting Unload.
        levels.remove(vaultDim);
        assertTrue(VaultChallengeUnloadPolicy.shouldDetachOnWorldUnload(vaultWorld),
                "Live VirtualWorlds.unload must detach managers before world.close()");

        // Stopped server must always skip.
        setField(MinecraftServer.class, server, "stopped", true);
        assertFalse(VaultChallengeUnloadPolicy.shouldDetachOnWorldUnload(vaultWorld));
    }

    @Test
    void bootPurgeSkipsOnRemoveWhenWorldIsStillLoadedAndQueuedForDeletion() throws Exception {
        Unsafe unsafe = unsafe();
        ServerLevel queuedForDeletion = (ServerLevel) unsafe.allocateInstance(ServerLevel.class);
        assertFalse(VaultChallengeUnloadPolicy.shouldCallOnRemoveOnBootPurge(queuedForDeletion),
                "Loaded worlds queued for deletion must not run onRemove chunk loads at boot");
        assertTrue(VaultChallengeUnloadPolicy.shouldCallOnRemoveOnBootPurge(null),
                "Missing dimensions have getLevel()==null and can safely run onRemove zone cleanup");
    }

    @Test
    void compiledChallengeGuardMixinsMatchRealVaultJarBytecode() throws Exception {
        String expectedRedirectTarget =
                "Liskallia/vault/core/event/common/ServerTickEvent;register(Ljava/lang/Object;Ljava/util/function/Consumer;)Liskallia/vault/core/event/Event;";

        ClassNode accessor = readClass("mixin/compat/vaulthunters/ChallengeDataAccessor");
        assertMixinTargets(accessor, "iskallia/vault/world/data/ChallengeData");
        assertTrue(hasMethodAnnotation(accessor, "vhaccelerator$getManagers",
                "Lorg/spongepowered/asm/mixin/gen/Accessor;"));

        ClassNode dataMixin = readClass("mixin/compat/vaulthunters/ChallengeDataUnloadGuardMixin");
        assertMixinTargets(dataMixin, "iskallia/vault/world/data/ChallengeData");
        assertTrue(dataMixin.interfaces.contains(
                "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/ChallengeDataManagersAccess"),
                "ChallengeDataUnloadGuardMixin must implement non-mixin ChallengeDataManagersAccess duck interface");
        assertTrue(dataMixin.fields.stream().anyMatch(
                f -> "managers".equals(f.name) && "Ljava/util/Map;".equals(f.desc)),
                "ChallengeDataUnloadGuardMixin must shadow ChallengeData.managers");
        assertTrue(hasInjectTargetMethod(dataMixin, "onServerStart"));
        assertTrue(hasInjectTargetMethod(dataMixin, "add"));

        ClassNode managerMixin = readClass("mixin/compat/vaulthunters/ChallengeManagerUnloadGuardMixin");
        assertMixinTargets(managerMixin, "iskallia/vault/core/vault/challenge/base/ChallengeManager");
        assertTrue(hasInjectTargetMethod(managerMixin, "onAttach"));
        assertTrue(hasRedirectTarget(managerMixin, "registerEvents", expectedRedirectTarget));
        assertFalse(hasMethodAnnotation(managerMixin, "unregisterZone",
                "Lorg/spongepowered/asm/mixin/Shadow;"),
                "ChallengeManagerUnloadGuardMixin must call unregisterZone reflectively so unknown Vault builds step aside cleanly");

        // Verify every targeted Vault class, field, method, and invoke call site directly in the
        // Vault compile jar resolved by Gradle.
        String vaultJarPath = System.getProperty("vha.test.vaultApiJar");
        assertNotNull(vaultJarPath, "build.gradle must supply vha.test.vaultApiJar");
        Path jarFile = Path.of(vaultJarPath);
        assertTrue(Files.isRegularFile(jarFile), "Missing Vault jar at " + jarFile);

        try (JarFile jar = new JarFile(jarFile.toFile())) {
            ClassNode challengeData = readJarClass(jar, "iskallia/vault/world/data/ChallengeData.class");
            assertTrue(challengeData.fields.stream().anyMatch(
                    f -> "managers".equals(f.name) && "Ljava/util/Map;".equals(f.desc)),
                    "ChallengeData.managers field missing in Vault jar");
            assertTrue(hasMethod(challengeData, "onServerStart",
                    "(Lnet/minecraftforge/event/server/ServerStartingEvent;)V"),
                    "ChallengeData.onServerStart missing in Vault jar");
            assertTrue(hasMethod(challengeData, "add",
                    "(Lnet/minecraft/server/level/ServerLevel;Liskallia/vault/core/vault/challenge/base/ChallengeManager;)V"),
                    "ChallengeData.add missing in Vault jar");

            ClassNode challengeManager = readJarClass(jar, "iskallia/vault/core/vault/challenge/base/ChallengeManager.class");
            assertTrue(hasMethod(challengeManager, "onAttach",
                    "(Lnet/minecraft/server/level/ServerLevel;)V"),
                    "ChallengeManager.onAttach missing in Vault jar");
            assertTrue(hasMethod(challengeManager, "unregisterZone",
                    "(Lnet/minecraft/server/MinecraftServer;)V"),
                    "ChallengeManager.unregisterZone missing in Vault jar");
            MethodNode registerEvents = findMethod(challengeManager, "registerEvents",
                    "(Lnet/minecraft/server/level/ServerLevel;)V");
            assertNotNull(registerEvents, "ChallengeManager.registerEvents missing in Vault jar");
            assertTrue(containsInvoke(registerEvents,
                    "iskallia/vault/core/event/common/ServerTickEvent",
                    "register",
                    "(Ljava/lang/Object;Ljava/util/function/Consumer;)Liskallia/vault/core/event/Event;"),
                    "ChallengeManager.registerEvents no longer invokes ServerTickEvent.register");

            ClassNode virtualWorld = readJarClass(jar, "iskallia/vault/core/world/storage/VirtualWorld.class");
            assertTrue(hasMethod(virtualWorld, "isMarkedForDeletion", "()Z"),
                    "VirtualWorld.isMarkedForDeletion missing in Vault jar");
        }
    }

    @Test
    void wrapTickBlocksStaleWorldDetachesOnceAndRespectsLiveToggle() {
        AtomicBoolean enabled = new AtomicBoolean(true);
        AtomicBoolean deleted = new AtomicBoolean(false);
        AtomicBoolean worldActive = new AtomicBoolean(true);
        AtomicInteger originalCalls = new AtomicInteger();
        AtomicInteger detachCalls = new AtomicInteger();

        Consumer<String> wrapped = VaultChallengeUnloadPolicy.wrapTick(
                enabled::get,
                deleted::get,
                worldActive::get,
                () -> {
                    deleted.set(true);
                    detachCalls.incrementAndGet();
                },
                ignored -> originalCalls.incrementAndGet());

        // Active world ticks normally.
        wrapped.accept("tick1");
        assertEquals(1, originalCalls.get());
        assertEquals(0, detachCalls.get());

        // Once world closes/unloads, tick is blocked and manager detaches.
        worldActive.set(false);
        wrapped.accept("tick2");
        assertEquals(1, originalCalls.get());
        assertEquals(1, detachCalls.get());
        assertTrue(deleted.get());

        // Live toggle off restores original pass-through immediately without restart.
        enabled.set(false);
        wrapped.accept("tick3");
        assertEquals(2, originalCalls.get());
        assertEquals(1, detachCalls.get());
    }

    @Test
    void detachMatchingRemovesOnlyTargetDimensionEntriesAndPreservesOthers() {
        UUID staleA = UUID.randomUUID();
        UUID staleB = UUID.randomUUID();
        UUID active = UUID.randomUUID();
        Map<UUID, String> managers = new LinkedHashMap<>();
        managers.put(staleA, "vault_closing");
        managers.put(staleB, "vault_closing");
        managers.put(active, "vault_active");

        AtomicInteger detachedCallbacks = new AtomicInteger();
        int removed = VaultChallengeUnloadPolicy.detachMatching(
                managers,
                "vault_closing"::equals,
                ignored -> detachedCallbacks.incrementAndGet());

        assertEquals(2, removed);
        assertEquals(2, detachedCallbacks.get());
        assertEquals(Set.of(active), managers.keySet());
    }

    @Test
    void unloadGuardNeverReferencesMixinPackageBytecodeDirectly() throws Exception {
        // Non-mixin runtime code must never load a @Mixin interface (such as ChallengeDataAccessor)
        // because Mixin throws IllegalClassLoadError if the mixin group was skipped.
        try (InputStream stream = getClass().getResourceAsStream(
                "/dev/hoyin1600p/vhaccelerator/compat/vaulthunters/VaultChallengeUnloadGuard.class")) {
            assertNotNull(stream, "Missing VaultChallengeUnloadGuard.class");
            String raw = new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);
            assertFalse(raw.contains("dev/hoyin1600p/vhaccelerator/mixin/"),
                    "VaultChallengeUnloadGuard must not reference any @Mixin class directly");
            assertTrue(raw.contains("dev/hoyin1600p/vhaccelerator/compat/vaulthunters/ChallengeDataManagersAccess"),
                    "VaultChallengeUnloadGuard must read managers through ChallengeDataManagersAccess");
        }
    }

    @Test
    void bridgeAndPolicyHaveNoDirectVaultOrClientBytecodeReferences() throws Exception {
        for (String classPath : List.of(
                "compat/vaulthunters/VaultChallengeUnloadEvents",
                "compat/vaulthunters/VaultChallengeUnloadPolicy")) {
            try (InputStream stream = getClass().getResourceAsStream(
                    "/dev/hoyin1600p/vhaccelerator/" + classPath + ".class")) {
                assertNotNull(stream, "Missing class: " + classPath);
                String raw = new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);
                assertFalse(raw.contains("iskallia/vault/"),
                        classPath + " must stay free of direct iskallia/vault bytecode references");
                assertFalse(raw.contains("net/minecraft/client/"),
                        classPath + " must stay free of client bytecode references");
            }
        }
    }

    private static Unsafe unsafe() throws ReflectiveOperationException {
        Field field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return (Unsafe) field.get(null);
    }

    private static void setField(Class<?> owner, Object target, String name, Object value)
            throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static ClassNode readClass(String relativePath) throws Exception {
        try (InputStream stream = VaultChallengeUnloadGuardTest.class.getResourceAsStream(
                "/dev/hoyin1600p/vhaccelerator/" + relativePath + ".class")) {
            assertNotNull(stream, "Missing class: " + relativePath);
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, 0);
            return node;
        }
    }

    private static ClassNode readJarClass(JarFile jar, String entryName) throws Exception {
        JarEntry entry = jar.getJarEntry(entryName);
        assertNotNull(entry, "Missing entry in Vault jar: " + entryName);
        try (InputStream stream = jar.getInputStream(entry)) {
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, 0);
            return node;
        }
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

    private static boolean hasMethodAnnotation(ClassNode node, String methodName, String desc) {
        for (MethodNode method : node.methods) {
            if (methodName.equals(method.name)
                    && (findAnnotation(method.invisibleAnnotations, desc) != null
                    || findAnnotation(method.visibleAnnotations, desc) != null)) {
                return true;
            }
        }
        return false;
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
