package dev.hoyin1600p.vhaccelerator.compat.refinedstorage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.hoyin1600p.vhaccelerator.compat.CommonCompatibilityAudit;
import dev.hoyin1600p.vhaccelerator.compat.MixinTargetPreflight;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

final class RefinedStorageCompatLayoutsTest {
    private static final List<String> ALL_RS_MIXINS = List.of(
            "dev.hoyin1600p.vhaccelerator.mixin.compat.refinedstorage.RsCraftingTaskSaveMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.compat.refinedstorage.RsNetworkUnloadedSkipMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.compat.refinedstorage.RsNetworkNodeGraphUnloadedMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.compat.refinedstorage.RsNetworkNodeGraphOperatorAdoptMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.compat.refinedstorage.RsNetworkListenerUnloadedMixin",
            "dev.hoyin1600p.vhaccelerator.mixin.compat.refinedstorage.RsNetworkNodeLoadTrackMixin"
    );

    @Test
    void craftingSavePreflightAcceptsValidRsLayoutAndRejectsMissingMembers() {
        Map<String, ClassNode> valid = validRsClasses();
        assertEquals(List.of(), RefinedStorageCompatLayouts.problemsCraftingSave(valid::get));

        // Missing tasksToRead field.
        Map<String, ClassNode> missingField = validRsClasses();
        missingField.get(RefinedStorageCompatLayouts.CRAFTING_MANAGER).fields
                .removeIf(field -> "tasksToRead".equals(field.name));
        List<String> fieldProblems = RefinedStorageCompatLayouts.problemsCraftingSave(missingField::get);
        assertFalse(fieldProblems.isEmpty());
        assertTrue(fieldProblems.stream().anyMatch(p -> p.contains("tasksToRead")));

        // Missing ICraftingPattern class.
        Map<String, ClassNode> missingPattern = validRsClasses();
        missingPattern.remove(RefinedStorageCompatLayouts.ICRAFTING_PATTERN);
        List<String> patternProblems = RefinedStorageCompatLayouts.problemsCraftingSave(missingPattern::get);
        assertFalse(patternProblems.isEmpty());
        assertTrue(patternProblems.stream().anyMatch(p -> p.contains("ICraftingPattern")));
    }

    @Test
    void unloadedChunksPreflightAcceptsValidRsLayoutAndRejectsMissingMembers() {
        Map<String, ClassNode> valid = validRsClasses();
        assertEquals(List.of(), RefinedStorageCompatLayouts.problemsUnloadedChunks(valid::get));

        // Missing NetworkListener -> INetworkNode.update() call site.
        Map<String, ClassNode> missingCallSite = validRsClasses();
        missingCallSite.get(RefinedStorageCompatLayouts.NETWORK_LISTENER).methods.get(0).instructions.clear();
        List<String> callSiteProblems = RefinedStorageCompatLayouts.problemsUnloadedChunks(missingCallSite::get);
        assertFalse(callSiteProblems.isEmpty());
        assertTrue(callSiteProblems.stream().anyMatch(p -> p.contains("INetworkNode.update()V")));

        // Missing NetworkNodeGraph$Operator.
        Map<String, ClassNode> missingOperator = validRsClasses();
        missingOperator.remove(RefinedStorageCompatLayouts.NETWORK_NODE_GRAPH_OPERATOR);
        List<String> opProblems = RefinedStorageCompatLayouts.problemsUnloadedChunks(missingOperator::get);
        assertFalse(opProblems.isEmpty());
        assertTrue(opProblems.stream().anyMatch(p -> p.contains("NetworkNodeGraph$Operator")));

        // Missing Network.throttlingDisabled field.
        Map<String, ClassNode> missingThrottle = validRsClasses();
        missingThrottle.get(RefinedStorageCompatLayouts.NETWORK).fields
                .removeIf(field -> "throttlingDisabled".equals(field.name));
        List<String> throttleProblems = RefinedStorageCompatLayouts.problemsUnloadedChunks(missingThrottle::get);
        assertFalse(throttleProblems.isEmpty());
        assertTrue(throttleProblems.stream().anyMatch(p -> p.contains("throttlingDisabled")));

        // Missing NetworkNode.update() method (shadowed by RsNetworkNodeLoadTrackMixin).
        Map<String, ClassNode> missingNodeUpdate = validRsClasses();
        missingNodeUpdate.get(RefinedStorageCompatLayouts.NETWORK_NODE).methods
                .removeIf(method -> "update".equals(method.name));
        List<String> nodeUpdateProblems = RefinedStorageCompatLayouts.problemsUnloadedChunks(missingNodeUpdate::get);
        assertFalse(nodeUpdateProblems.isEmpty());
        assertTrue(nodeUpdateProblems.stream().anyMatch(p -> p.contains("NetworkNode.update()V")));
    }

    @Test
    void allRsMixinsPassPreflightCommonAuditAndZeroClinitInvariants() {
        Map<String, ClassNode> rsClasses = validRsClasses();
        MixinTargetPreflight.ClassLookup rsLookup = rsClasses::get;

        for (String mixinName : ALL_RS_MIXINS) {
            ClassNode mixin = readClass(mixinName.replace('.', '/'));
            assertNotNull(mixin, "compiled mixin bytecode must exist: " + mixinName);

            // ZERO <clinit> invariant.
            assertTrue(mixin.methods.stream().noneMatch(m -> "<clinit>".equals(m.name)),
                    "mixin must not have <clinit>: " + mixinName);

            // ZERO nested classes invariant.
            assertTrue(mixin.innerClasses == null || mixin.innerClasses.stream()
                            .noneMatch(ic -> ic.name != null && ic.name.startsWith(mixin.name + "$")),
                    "mixin must not declare nested classes: " + mixinName);

            // Every target passes MixinTargetPreflight against the RS 1.10.6 shape.
            List<String> targets = MixinTargetPreflight.targets(mixin);
            assertFalse(targets.isEmpty(), "mixin must declare targets: " + mixinName);
            for (String target : targets) {
                assertEquals(List.of(), MixinTargetPreflight.problems(mixin, target, rsLookup),
                        "preflight failed for " + mixinName + " -> " + target);
            }
        }

        // Dedicated-server safety: ZERO client references reachable from any RS mixin or helper.
        CommonCompatibilityAudit.Result audit = CommonCompatibilityAudit.inspect(
                ALL_RS_MIXINS,
                RefinedStorageCompatLayoutsTest::readClass
        );
        assertEquals(List.of(), audit.problems(), "client references found: " + audit.problems());
    }

    @Test
    void vaultIntegrationsRsChunkFixDetectionHandlesAbsentActiveInactiveAndUnreadable() {
        // Absent class (VI 1.0.16-1.0.21 or VI not installed) -> false when resource is not present.
        ClassLoader emptyLoader = new ClassLoader(null) { };
        assertFalse(RefinedStorageCompatLayouts.isVaultIntegrationsRsChunkFixActive(emptyLoader));
        assertFalse(RefinedStorageCompatLayouts.isVaultIntegrationsRsChunkFixActive(emptyLoader, false));

        // Resource confirmed present, but loader throws ClassNotFoundException -> fail-closed true.
        assertTrue(RefinedStorageCompatLayouts.isVaultIntegrationsRsChunkFixActive(emptyLoader, true));

        // Present and active == true -> true.
        ClassLoader activeLoader = storageFixLoader(true, false, false);
        assertTrue(RefinedStorageCompatLayouts.isVaultIntegrationsRsChunkFixActive(activeLoader));

        // Present and active == false -> false.
        ClassLoader inactiveLoader = storageFixLoader(false, false, false);
        assertFalse(RefinedStorageCompatLayouts.isVaultIntegrationsRsChunkFixActive(inactiveLoader));

        // Present but isActive() throws -> fail-closed true.
        ClassLoader throwingLoader = storageFixLoader(false, true, false);
        assertTrue(RefinedStorageCompatLayouts.isVaultIntegrationsRsChunkFixActive(throwingLoader));

        // Present but missing REFINED_STORAGE_NO_FORCED_CHUNK_LOADS field -> fail-closed true.
        ClassLoader missingFieldLoader = storageFixLoader(false, false, true);
        assertTrue(RefinedStorageCompatLayouts.isVaultIntegrationsRsChunkFixActive(missingFieldLoader));
    }

    private static ClassLoader storageFixLoader(boolean activeValue, boolean throwInIsActive, boolean omitField) {
        String internalName = RefinedStorageCompatLayouts.VI_STORAGE_FIX_CLASS.replace('.', '/');
        String desc = "L" + internalName + ";";
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, internalName, null, "java/lang/Object", null);

        if (!omitField) {
            cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                    RefinedStorageCompatLayouts.VI_RS_NO_FORCED_CHUNK_LOADS, desc, null, null).visitEnd();
        }

        MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(1, 1);
        init.visitEnd();

        if (!omitField) {
            MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
            clinit.visitCode();
            clinit.visitTypeInsn(Opcodes.NEW, internalName);
            clinit.visitInsn(Opcodes.DUP);
            clinit.visitMethodInsn(Opcodes.INVOKESPECIAL, internalName, "<init>", "()V", false);
            clinit.visitFieldInsn(Opcodes.PUTSTATIC, internalName,
                    RefinedStorageCompatLayouts.VI_RS_NO_FORCED_CHUNK_LOADS, desc);
            clinit.visitInsn(Opcodes.RETURN);
            clinit.visitMaxs(2, 0);
            clinit.visitEnd();
        }

        MethodVisitor isActive = cw.visitMethod(Opcodes.ACC_PUBLIC, "isActive", "()Z", null, null);
        isActive.visitCode();
        if (throwInIsActive) {
            isActive.visitTypeInsn(Opcodes.NEW, "java/lang/IllegalStateException");
            isActive.visitInsn(Opcodes.DUP);
            isActive.visitLdcInsn("simulated failure");
            isActive.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/IllegalStateException",
                    "<init>", "(Ljava/lang/String;)V", false);
            isActive.visitInsn(Opcodes.ATHROW);
        } else {
            isActive.visitInsn(activeValue ? Opcodes.ICONST_1 : Opcodes.ICONST_0);
            isActive.visitInsn(Opcodes.IRETURN);
        }
        isActive.visitMaxs(3, 1);
        isActive.visitEnd();
        cw.visitEnd();

        byte[] bytes = cw.toByteArray();
        return new ClassLoader(null) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                if (RefinedStorageCompatLayouts.VI_STORAGE_FIX_CLASS.equals(name)) {
                    return defineClass(name, bytes, 0, bytes.length);
                }
                throw new ClassNotFoundException(name);
            }
        };
    }

    private static ClassNode readClass(String internalName) {
        try (InputStream stream = RefinedStorageCompatLayoutsTest.class.getClassLoader()
                .getResourceAsStream(internalName + ".class")) {
            if (stream == null) {
                return null;
            }
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, 0);
            return node;
        } catch (Exception failure) {
            return null;
        }
    }

    private static Map<String, ClassNode> validRsClasses() {
        Map<String, ClassNode> map = new HashMap<>();

        ClassNode craftingManager = new ClassNode();
        craftingManager.name = RefinedStorageCompatLayouts.CRAFTING_MANAGER;
        craftingManager.superName = "java/lang/Object";
        craftingManager.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL,
                "tasks", "Ljava/util/Map;", null, null));
        craftingManager.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL,
                "tasksToAdd", "Ljava/util/List;", null, null));
        craftingManager.fields.add(new FieldNode(Opcodes.ACC_PRIVATE,
                "tasksToRead", "Lnet/minecraft/nbt/ListTag;", null, null));
        craftingManager.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "writeToNbt",
                RefinedStorageCompatLayouts.CRAFTING_MANAGER_WRITE_TO_NBT_DESC, null, null));
        map.put(craftingManager.name, craftingManager);

        ClassNode iCraftingTask = new ClassNode();
        iCraftingTask.name = RefinedStorageCompatLayouts.ICRAFTING_TASK;
        iCraftingTask.superName = "java/lang/Object";
        iCraftingTask.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "getId", RefinedStorageCompatLayouts.ICRAFTING_TASK_GET_ID_DESC, null, null));
        iCraftingTask.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "getPattern", RefinedStorageCompatLayouts.ICRAFTING_TASK_GET_PATTERN_DESC, null, null));
        iCraftingTask.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "writeToNbt", RefinedStorageCompatLayouts.ICRAFTING_TASK_WRITE_TO_NBT_DESC, null, null));
        map.put(iCraftingTask.name, iCraftingTask);

        ClassNode iCraftingPattern = new ClassNode();
        iCraftingPattern.name = RefinedStorageCompatLayouts.ICRAFTING_PATTERN;
        iCraftingPattern.superName = "java/lang/Object";
        iCraftingPattern.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "getCraftingTaskFactoryId", RefinedStorageCompatLayouts.ICRAFTING_PATTERN_FACTORY_ID_DESC, null, null));
        map.put(iCraftingPattern.name, iCraftingPattern);

        ClassNode network = new ClassNode();
        network.name = RefinedStorageCompatLayouts.NETWORK;
        network.superName = "java/lang/Object";
        network.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL,
                "level", "Lnet/minecraft/world/level/Level;", null, null));
        network.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL,
                "pos", "Lnet/minecraft/core/BlockPos;", null, null));
        network.fields.add(new FieldNode(Opcodes.ACC_PRIVATE, "amILoaded", "Z", null, null));
        network.fields.add(new FieldNode(Opcodes.ACC_PRIVATE, "couldRun", "Z", null, null));
        network.fields.add(new FieldNode(Opcodes.ACC_PRIVATE, "throttlingDisabled", "Z", null, null));
        network.fields.add(new FieldNode(Opcodes.ACC_PRIVATE, "ticksSinceUpdateChanged", "I", null, null));
        network.fields.add(new FieldNode(Opcodes.ACC_PRIVATE, "ticksSinceEnergyTypeChanged", "I", null, null));
        network.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "update", "()V", null, null));
        map.put(network.name, network);

        ClassNode iNetwork = new ClassNode();
        iNetwork.name = RefinedStorageCompatLayouts.INETWORK;
        iNetwork.superName = "java/lang/Object";
        iNetwork.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "getLevel", "()Lnet/minecraft/world/level/Level;", null, null));
        iNetwork.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "getPosition", "()Lnet/minecraft/core/BlockPos;", null, null));
        iNetwork.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "getNodeGraph", "()L" + RefinedStorageCompatLayouts.INETWORK_NODE_GRAPH + ";", null, null));
        map.put(iNetwork.name, iNetwork);

        ClassNode graph = new ClassNode();
        graph.name = RefinedStorageCompatLayouts.NETWORK_NODE_GRAPH;
        graph.superName = "java/lang/Object";
        graph.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL,
                "network", "L" + RefinedStorageCompatLayouts.INETWORK + ";", null, null));
        graph.fields.add(new FieldNode(Opcodes.ACC_PRIVATE, "entries", "Ljava/util/Set;", null, null));
        graph.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "invalidate",
                RefinedStorageCompatLayouts.NETWORK_NODE_GRAPH_INVALIDATE_DESC, null, null));
        map.put(graph.name, graph);

        ClassNode operator = new ClassNode();
        operator.name = RefinedStorageCompatLayouts.NETWORK_NODE_GRAPH_OPERATOR;
        operator.superName = "java/lang/Object";
        operator.fields.add(new FieldNode(Opcodes.ACC_FINAL,
                "this$0", "L" + RefinedStorageCompatLayouts.NETWORK_NODE_GRAPH + ";", null, null));
        operator.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL,
                "action", "L" + RefinedStorageCompatLayouts.ACTION + ";", null, null));
        operator.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "apply",
                RefinedStorageCompatLayouts.OPERATOR_APPLY_DESC, null, null));
        map.put(operator.name, operator);

        ClassNode graphEntry = new ClassNode();
        graphEntry.name = RefinedStorageCompatLayouts.NETWORK_NODE_GRAPH_ENTRY;
        graphEntry.superName = "java/lang/Object";
        graphEntry.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "<init>",
                RefinedStorageCompatLayouts.GRAPH_ENTRY_INIT_DESC, null, null));
        map.put(graphEntry.name, graphEntry);

        ClassNode listener = new ClassNode();
        listener.name = RefinedStorageCompatLayouts.NETWORK_LISTENER;
        listener.superName = "java/lang/Object";
        MethodNode onLevelTick = new MethodNode(Opcodes.ACC_PUBLIC, "onLevelTick",
                RefinedStorageCompatLayouts.LISTENER_ON_LEVEL_TICK_DESC, null, null);
        onLevelTick.instructions.add(new MethodInsnNode(
                Opcodes.INVOKEINTERFACE,
                RefinedStorageCompatLayouts.INETWORK_NODE,
                "update",
                "()V",
                true
        ));
        listener.methods.add(onLevelTick);
        map.put(listener.name, listener);

        ClassNode networkNode = new ClassNode();
        networkNode.name = RefinedStorageCompatLayouts.NETWORK_NODE;
        networkNode.superName = "java/lang/Object";
        networkNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "getLevel",
                "()Lnet/minecraft/world/level/Level;", null, null));
        networkNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "getPos",
                "()Lnet/minecraft/core/BlockPos;", null, null));
        networkNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "update", "()V", null, null));
        map.put(networkNode.name, networkNode);

        ClassNode iNetworkNode = new ClassNode();
        iNetworkNode.name = RefinedStorageCompatLayouts.INETWORK_NODE;
        iNetworkNode.superName = "java/lang/Object";
        iNetworkNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "update", "()V", null, null));
        iNetworkNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "getLevel", "()Lnet/minecraft/world/level/Level;", null, null));
        iNetworkNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "getPos", "()Lnet/minecraft/core/BlockPos;", null, null));
        iNetworkNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "getNetwork", "()L" + RefinedStorageCompatLayouts.INETWORK + ";", null, null));
        iNetworkNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                "onDisconnected", "(L" + RefinedStorageCompatLayouts.INETWORK + ";)V", null, null));
        iNetworkNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC,
                "canConduct", "(Lnet/minecraft/core/Direction;)Z", null, null));
        iNetworkNode.methods.add(new MethodNode(Opcodes.ACC_PUBLIC,
                "canReceive", "(Lnet/minecraft/core/Direction;)Z", null, null));
        map.put(iNetworkNode.name, iNetworkNode);

        ClassNode networkUtils = new ClassNode();
        networkUtils.name = RefinedStorageCompatLayouts.NETWORK_UTILS;
        networkUtils.superName = "java/lang/Object";
        networkUtils.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "getNodeFromBlockEntity", RefinedStorageCompatLayouts.NETWORK_UTILS_GET_NODE_DESC, null, null));
        map.put(networkUtils.name, networkUtils);

        ClassNode action = new ClassNode();
        action.name = RefinedStorageCompatLayouts.ACTION;
        action.superName = "java/lang/Enum";
        action.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                "PERFORM", "L" + RefinedStorageCompatLayouts.ACTION + ";", null, null));
        map.put(action.name, action);

        return map;
    }
}
