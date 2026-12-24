package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.compat.CompatMixinGroups;
import dev.hoyin1600p.vhaccelerator.compat.MixinTargetPreflight;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.server.ServerStoppedEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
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

        // allocateInstance skips field initializers, so a live server must be marked running.
        setField(MinecraftServer.class, server, "running", true);

        assertFalse(VaultChallengeUnloadPolicy.isWorldActive(null, false));
        assertTrue(VaultChallengeUnloadPolicy.isWorldActive(liveWorld, false));
        assertFalse(VaultChallengeUnloadPolicy.isWorldActive(liveWorld, true),
                "VirtualWorld marked for deletion must be treated as inactive");
        assertFalse(VaultChallengeUnloadPolicy.isWorldActive(unloadedWorld, false),
                "World removed from server.levels must be treated as inactive");

        // Console 'stop' clears running before the final tick and save; detaching live curses
        // there would corrupt the saved curse player lists.
        setField(MinecraftServer.class, server, "running", false);
        setField(MinecraftServer.class, server, "stopped", false);
        assertTrue(VaultChallengeUnloadPolicy.isWorldActive(liveWorld, false),
                "Halting server with an open registered world must stay active through the final tick");

        setField(MinecraftServer.class, server, "running", true);
        setField(MinecraftServer.class, server, "stopped", true);
        assertFalse(VaultChallengeUnloadPolicy.isWorldActive(liveWorld, false),
                "Stopped server worlds must be treated as inactive");
    }

    @Test
    void shouldMarkDeletedOnInactiveWorldProtectsShutdownAndNullWorlds() throws Exception {
        Unsafe unsafe = unsafe();
        MinecraftServer server = (MinecraftServer) unsafe.allocateInstance(DedicatedServer.class);
        ServerLevel world = (ServerLevel) unsafe.allocateInstance(ServerLevel.class);
        setField(ServerLevel.class, world, "server", server);

        assertFalse(VaultChallengeUnloadPolicy.isServerActive(null));
        assertFalse(VaultChallengeUnloadPolicy.shouldMarkDeletedOnInactiveWorld(null));

        // Columns: running, stopped, expected.
        boolean[][] cases = {
                {false, false, false},
                {true, true, false},
                {false, true, false},
                {true, false, true},
        };
        for (boolean[] row : cases) {
            setField(MinecraftServer.class, server, "running", row[0]);
            setField(MinecraftServer.class, server, "stopped", row[1]);
            String state = "running=" + row[0] + ", stopped=" + row[1];
            assertEquals(row[2], VaultChallengeUnloadPolicy.isServerActive(server), state);
            assertEquals(row[2], VaultChallengeUnloadPolicy.shouldMarkDeletedOnInactiveWorld(world), state);
        }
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

        ClassNode serverStartMixin = readClass("mixin/compat/vaulthunters/ChallengeDataServerStartGuardMixin");
        assertMixinTargets(serverStartMixin, "iskallia/vault/world/data/ChallengeData");
        assertTrue(hasRedirectTarget(serverStartMixin, "onServerStart",
                "Ljava/util/Map;forEach(Ljava/util/function/BiConsumer;)V"));

        ClassNode animationMixin = readClass("mixin/compat/vaulthunters/ChallengeAnimationUnloadGuardMixin");
        assertMixinTargets(animationMixin,
                "iskallia/vault/core/vault/challenge/base/animation/AbstractChallengeAnimation");
        assertTrue(hasInjectTargetMethod(animationMixin, "place"));
        assertTrue(hasRedirectTarget(animationMixin, "place",
                "Lnet/minecraft/server/MinecraftServer;tell(Ljava/lang/Runnable;)V"));

        ClassNode raidAnimationMixin = readClass("mixin/compat/vaulthunters/RaidAnimationUnloadGuardMixin");
        assertMixinTargets(raidAnimationMixin, "iskallia/vault/core/vault/challenge/raid/RaidAnimation");
        assertTrue(hasRedirectTarget(raidAnimationMixin, "onTick",
                "Liskallia/vault/util/ServerScheduler;schedule(ILjava/lang/Runnable;)V"));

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
            MethodNode onServerStart = findMethod(challengeData, "onServerStart",
                    "(Lnet/minecraftforge/event/server/ServerStartingEvent;)V");
            assertNotNull(onServerStart, "ChallengeData.onServerStart missing in Vault jar");
            assertTrue(containsInvoke(onServerStart,
                    "java/util/Map", "forEach", "(Ljava/util/function/BiConsumer;)V"),
                    "ChallengeData.onServerStart no longer invokes Map.forEach");

            ClassNode abstractAnimation = readJarClass(jar,
                    "iskallia/vault/core/vault/challenge/base/animation/AbstractChallengeAnimation.class");
            MethodNode place = findMethod(abstractAnimation, "place",
                    "(Lnet/minecraft/server/level/ServerLevel;Liskallia/vault/core/world/template/Template;"
                            + "Lnet/minecraft/core/BlockPos;Ljava/util/function/Consumer;)V");
            assertNotNull(place, "AbstractChallengeAnimation.place missing in Vault jar");
            assertTrue(containsInvoke(place,
                    "net/minecraft/server/MinecraftServer", "tell", "(Ljava/lang/Runnable;)V"),
                    "AbstractChallengeAnimation.place no longer invokes MinecraftServer.tell");

            ClassNode raidAnimation = readJarClass(jar,
                    "iskallia/vault/core/vault/challenge/raid/RaidAnimation.class");
            MethodNode raidOnTick = findMethod(raidAnimation, "onTick",
                    "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;)V");
            assertNotNull(raidOnTick, "RaidAnimation.onTick missing in Vault jar");
            assertEquals(10, countInvoke(raidOnTick,
                    "iskallia/vault/util/ServerScheduler", "schedule", "(ILjava/lang/Runnable;)V"),
                    "RaidAnimation.onTick ServerScheduler.schedule call count changed");

            ClassNode challengeManager = readJarClass(jar, "iskallia/vault/core/vault/challenge/base/ChallengeManager.class");
            assertTrue(hasMethod(challengeManager, "onAttach",
                    "(Lnet/minecraft/server/level/ServerLevel;)V"),
                    "ChallengeManager.onAttach missing in Vault jar");
            assertTrue(hasMethod(challengeManager, "unregisterZone",
                    "(Lnet/minecraft/server/MinecraftServer;)V"),
                    "ChallengeManager.unregisterZone missing in Vault jar");
            assertTrue(hasMethod(challengeManager, "onDetach", "()V"),
                    "ChallengeManager.onDetach()V missing in Vault jar");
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
    void wrapWorldTaskSkipsInactiveWorldsAndRespectsLiveToggle() {
        AtomicBoolean enabled = new AtomicBoolean(true);
        AtomicBoolean worldActive = new AtomicBoolean(true);
        AtomicInteger originalCalls = new AtomicInteger();
        AtomicInteger skippedCalls = new AtomicInteger();

        VaultChallengeUnloadPolicy.wrapWorldTask(
                enabled::get, worldActive::get, skippedCalls::incrementAndGet, null).run();
        assertEquals(0, skippedCalls.get());

        Runnable wrapped = VaultChallengeUnloadPolicy.wrapWorldTask(
                enabled::get,
                worldActive::get,
                skippedCalls::incrementAndGet,
                originalCalls::incrementAndGet);

        wrapped.run();
        assertEquals(1, originalCalls.get());
        assertEquals(0, skippedCalls.get());

        // World state is read when the scheduled task runs, not when it is wrapped.
        worldActive.set(false);
        wrapped.run();
        assertEquals(1, originalCalls.get());
        assertEquals(1, skippedCalls.get());

        VaultChallengeUnloadPolicy.wrapWorldTask(
                enabled::get, worldActive::get, null, originalCalls::incrementAndGet).run();
        assertEquals(1, originalCalls.get());

        enabled.set(false);
        wrapped.run();
        assertEquals(2, originalCalls.get());
        assertEquals(1, skippedCalls.get());
    }

    @Test
    void wrapTickTaskPreservesScheduledTickAndSkipsInactiveWorld() {
        AtomicBoolean enabled = new AtomicBoolean(true);
        AtomicBoolean worldActive = new AtomicBoolean(true);
        AtomicInteger originalCalls = new AtomicInteger();
        AtomicInteger skippedCalls = new AtomicInteger();

        assertNull(VaultChallengeUnloadPolicy.wrapTickTask(
                enabled::get, worldActive::get, skippedCalls::incrementAndGet, null));

        TickTask wrapped = VaultChallengeUnloadPolicy.wrapTickTask(
                enabled::get,
                worldActive::get,
                skippedCalls::incrementAndGet,
                new TickTask(42, originalCalls::incrementAndGet));
        assertNotNull(wrapped);
        assertEquals(42, wrapped.getTick());

        wrapped.run();
        assertEquals(1, originalCalls.get());
        assertEquals(0, skippedCalls.get());

        worldActive.set(false);
        wrapped.run();
        assertEquals(1, originalCalls.get());
        assertEquals(1, skippedCalls.get());

        enabled.set(false);
        wrapped.run();
        assertEquals(2, originalCalls.get());
        assertEquals(1, skippedCalls.get());
    }

    @Test
    void wrapServerStartAttachGuardsInactiveServerAndRejectedManagers() {
        AtomicBoolean enabled = new AtomicBoolean(true);
        AtomicBoolean serverActive = new AtomicBoolean(true);
        AtomicBoolean reject = new AtomicBoolean(false);
        AtomicInteger rejectChecks = new AtomicInteger();
        List<String> attached = new ArrayList<>();

        BiConsumer<String, String> withoutOriginal = VaultChallengeUnloadPolicy.wrapServerStartAttach(
                enabled::get, serverActive::get, ignored -> false, null);
        withoutOriginal.accept("key", "manager");

        BiConsumer<String, String> wrapped = VaultChallengeUnloadPolicy.wrapServerStartAttach(
                enabled::get,
                serverActive::get,
                ignored -> {
                    rejectChecks.incrementAndGet();
                    return reject.get();
                },
                (key, manager) -> attached.add(key + "=" + manager));

        wrapped.accept("nullManager", null);
        assertEquals(0, rejectChecks.get());
        assertTrue(attached.isEmpty());

        serverActive.set(false);
        wrapped.accept("inactive", "manager");
        assertEquals(0, rejectChecks.get());
        assertTrue(attached.isEmpty());

        serverActive.set(true);
        reject.set(true);
        wrapped.accept("rejected", "manager");
        assertEquals(1, rejectChecks.get());
        assertTrue(attached.isEmpty());

        reject.set(false);
        wrapped.accept("accepted", "manager");
        assertEquals(2, rejectChecks.get());
        assertEquals(List.of("accepted=manager"), attached);

        // Live toggle off passes everything through without consulting the guard.
        enabled.set(false);
        serverActive.set(false);
        reject.set(true);
        wrapped.accept("off", null);
        assertEquals(2, rejectChecks.get());
        assertEquals(List.of("accepted=manager", "off=null"), attached);
    }

    @Test
    void animationUnloadMixinsUseIndependentPreflightGroups() throws Exception {
        String prefix = "dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.";
        String data = prefix + "ChallengeDataUnloadGuardMixin";
        String manager = prefix + "ChallengeManagerUnloadGuardMixin";
        String animation = prefix + "ChallengeAnimationUnloadGuardMixin";
        String raidAnimation = prefix + "RaidAnimationUnloadGuardMixin";
        String serverStart = prefix + "ChallengeDataServerStartGuardMixin";
        List<String> configured = List.of(
                prefix + "ChallengeDataAccessor", data, manager, serverStart, animation, raidAnimation);
        String abstractAnimationTarget =
                "iskallia/vault/core/vault/challenge/base/animation/AbstractChallengeAnimation";
        String raidAnimationTarget = "iskallia/vault/core/vault/challenge/raid/RaidAnimation";
        String vaultJarPath = System.getProperty("vha.test.vaultApiJar");
        assertNotNull(vaultJarPath, "build.gradle must supply vha.test.vaultApiJar");

        try (JarFile jar = new JarFile(Path.of(vaultJarPath).toFile())) {
            CompatMixinGroups complete = new CompatMixinGroups(
                    configured, (target, mixin) -> true, vaultLookup(jar, Set.of()));
            for (String mixin : configured) {
                assertTrue(complete.allows(mixin), mixin);
            }

            // Hypothetical/partial Vault layouts missing animation classes keep the core guards.
            CompatMixinGroups noRaid = new CompatMixinGroups(
                    configured, (target, mixin) -> true, vaultLookup(jar, Set.of(raidAnimationTarget)));
            assertTrue(noRaid.allows(data));
            assertTrue(noRaid.allows(manager));
            assertTrue(noRaid.allows(serverStart));
            assertTrue(noRaid.allows(animation));
            assertFalse(noRaid.allows(raidAnimation));

            // Also hypothetical: real 3.19/3.20 builds relocated ChallengeManager rather than
            // only dropping the animations.
            CompatMixinGroups noAnimations = new CompatMixinGroups(
                    configured,
                    (target, mixin) -> true,
                    vaultLookup(jar, Set.of(abstractAnimationTarget, raidAnimationTarget)));
            assertTrue(noAnimations.allows(data));
            assertTrue(noAnimations.allows(manager));
            assertTrue(noAnimations.allows(serverStart));
            assertFalse(noAnimations.allows(animation));
            assertFalse(noAnimations.allows(raidAnimation));

            // The server-start redirect fails alone, leaving the core unload guards in place.
            CompatMixinGroups noServerStart = new CompatMixinGroups(
                    configured,
                    (target, mixin) -> true,
                    vaultLookup(jar, Set.of(serverStart.replace('.', '/'))));
            assertTrue(noServerStart.allows(data));
            assertTrue(noServerStart.allows(manager));
            assertFalse(noServerStart.allows(serverStart));
        }
    }

    private static MixinTargetPreflight.ClassLookup vaultLookup(JarFile jar, Set<String> missing) {
        return internalName -> {
            if (missing.contains(internalName)) {
                return null;
            }
            if (internalName.startsWith("dev/hoyin1600p/vhaccelerator/")) {
                return readClass(internalName.substring("dev/hoyin1600p/vhaccelerator/".length()));
            }
            String entryName = internalName + ".class";
            return jar.getJarEntry(entryName) == null ? null : readJarClass(jar, entryName);
        };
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
    void detachAllWithoutRemovingDetachesEveryNonNullManagerAndPreservesMapEntries() {
        List<String> detached = new ArrayList<>();
        assertEquals(0, VaultChallengeUnloadPolicy.<String>detachAllWithoutRemoving(null, detached::add));
        assertEquals(0, VaultChallengeUnloadPolicy.<String>detachAllWithoutRemoving(
                new LinkedHashMap<>(), detached::add));
        assertTrue(detached.isEmpty());

        Map<UUID, String> managers = new LinkedHashMap<>();
        managers.put(UUID.randomUUID(), "first");
        managers.put(UUID.randomUUID(), null);
        managers.put(UUID.randomUUID(), "second");
        Map<UUID, String> original = new LinkedHashMap<>(managers);

        assertEquals(2, VaultChallengeUnloadPolicy.detachAllWithoutRemoving(managers, detached::add));
        assertEquals(List.of("first", "second"), detached);
        assertEquals(original, managers);

        assertEquals(0, VaultChallengeUnloadPolicy.detachAllWithoutRemoving(managers, null));
        assertEquals(original, managers);
    }

    @Test
    void onServerStoppedBridgeIsRegisteredAndVaultFree() throws Exception {
        Method bridge = VaultChallengeUnloadEvents.class.getMethod("onServerStopped", ServerStoppedEvent.class);
        assertTrue(Modifier.isPublic(bridge.getModifiers()));
        assertTrue(Modifier.isStatic(bridge.getModifiers()));

        Handle expected = new Handle(
                Opcodes.H_INVOKESTATIC,
                "dev/hoyin1600p/vhaccelerator/compat/vaulthunters/VaultChallengeUnloadEvents",
                "onServerStopped",
                "(Lnet/minecraftforge/event/server/ServerStoppedEvent;)V",
                false);
        assertTrue(hasMethodReference(readClass("VHAccelerator"), expected),
                "VHAccelerator must register VaultChallengeUnloadEvents::onServerStopped");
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

    private static int countInvoke(MethodNode method, String owner, String name, String desc) {
        int count = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call
                    && owner.equals(call.owner)
                    && name.equals(call.name)
                    && desc.equals(call.desc)) {
                count++;
            }
        }
        return count;
    }

    private static boolean hasMethodReference(ClassNode node, Handle expected) {
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof InvokeDynamicInsnNode dynamic
                        && List.of(dynamic.bsmArgs).contains(expected)) {
                    return true;
                }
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
