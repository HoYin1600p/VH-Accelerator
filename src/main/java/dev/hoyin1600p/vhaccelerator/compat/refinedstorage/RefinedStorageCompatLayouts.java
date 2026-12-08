package dev.hoyin1600p.vhaccelerator.compat.refinedstorage;

import dev.hoyin1600p.vhaccelerator.compat.MixinTargetPreflight;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * ASM preflight layouts for VHA's Refined Storage compatibility subgroups
 * ({@code refinedstorage.crafting_save} and {@code refinedstorage.unloaded_chunks}),
 * plus runtime conflict detection for VaultIntegrations' RS chunk-load fix.
 */
public final class RefinedStorageCompatLayouts {
    public static final String GROUP_CRAFTING_SAVE =
            "dev.hoyin1600p.vhaccelerator.mixin.compat.refinedstorage.crafting_save";
    public static final String GROUP_UNLOADED_CHUNKS =
            "dev.hoyin1600p.vhaccelerator.mixin.compat.refinedstorage.unloaded_chunks";

    // Feature #3: crafting task save preservation
    public static final String CRAFTING_MANAGER =
            "com/refinedmods/refinedstorage/apiimpl/autocrafting/CraftingManager";
    public static final String ICRAFTING_TASK =
            "com/refinedmods/refinedstorage/api/autocrafting/task/ICraftingTask";
    public static final String ICRAFTING_PATTERN =
            "com/refinedmods/refinedstorage/api/autocrafting/ICraftingPattern";

    public static final String CRAFTING_MANAGER_WRITE_TO_NBT_DESC =
            "(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/nbt/CompoundTag;";
    public static final String ICRAFTING_TASK_GET_ID_DESC = "()Ljava/util/UUID;";
    public static final String ICRAFTING_TASK_GET_PATTERN_DESC =
            "()L" + ICRAFTING_PATTERN + ";";
    public static final String ICRAFTING_TASK_WRITE_TO_NBT_DESC =
            "(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/nbt/CompoundTag;";
    public static final String ICRAFTING_PATTERN_FACTORY_ID_DESC =
            "()Lnet/minecraft/resources/ResourceLocation;";

    // Feature #4: unloaded-chunk skip, graph adoption, and late-load reconnect
    public static final String NETWORK =
            "com/refinedmods/refinedstorage/apiimpl/network/Network";
    public static final String INETWORK =
            "com/refinedmods/refinedstorage/api/network/INetwork";
    public static final String NETWORK_NODE_GRAPH =
            "com/refinedmods/refinedstorage/apiimpl/network/NetworkNodeGraph";
    public static final String NETWORK_NODE_GRAPH_OPERATOR =
            "com/refinedmods/refinedstorage/apiimpl/network/NetworkNodeGraph$Operator";
    public static final String NETWORK_NODE_GRAPH_ENTRY =
            "com/refinedmods/refinedstorage/apiimpl/network/NetworkNodeGraphEntry";
    public static final String INETWORK_NODE_GRAPH =
            "com/refinedmods/refinedstorage/api/network/INetworkNodeGraph";
    public static final String NETWORK_LISTENER =
            "com/refinedmods/refinedstorage/apiimpl/network/NetworkListener";
    public static final String NETWORK_NODE =
            "com/refinedmods/refinedstorage/apiimpl/network/node/NetworkNode";
    public static final String INETWORK_NODE =
            "com/refinedmods/refinedstorage/api/network/node/INetworkNode";
    public static final String NETWORK_UTILS =
            "com/refinedmods/refinedstorage/util/NetworkUtils";
    public static final String ACTION =
            "com/refinedmods/refinedstorage/api/util/Action";

    public static final String NETWORK_NODE_GRAPH_INVALIDATE_DESC =
            "(L" + ACTION + ";Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V";
    public static final String OPERATOR_APPLY_DESC =
            "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)V";
    public static final String LISTENER_ON_LEVEL_TICK_DESC =
            "(Lnet/minecraftforge/event/TickEvent$WorldTickEvent;)V";
    public static final String NETWORK_UTILS_GET_NODE_DESC =
            "(Lnet/minecraft/world/level/block/entity/BlockEntity;)L" + INETWORK_NODE + ";";
    public static final String GRAPH_ENTRY_INIT_DESC =
            "(L" + INETWORK_NODE + ";)V";

    static final String VI_STORAGE_FIX_CLASS = "iskallia.vaultintegrations.storage.StorageFix";
    static final String VI_RS_NO_FORCED_CHUNK_LOADS = "REFINED_STORAGE_NO_FORCED_CHUNK_LOADS";

    private RefinedStorageCompatLayouts() {
    }

    /**
     * Verifies Refined Storage bytecode required by {@code refinedstorage.crafting_save}.
     */
    public static List<String> problemsCraftingSave(MixinTargetPreflight.ClassLookup lookup) {
        List<String> problems = new ArrayList<>();

        ClassNode craftingManager = find(lookup, CRAFTING_MANAGER);
        if (craftingManager == null) {
            problems.add("missing target class: " + CRAFTING_MANAGER);
        } else {
            requireInstanceMethod(craftingManager, "writeToNbt", CRAFTING_MANAGER_WRITE_TO_NBT_DESC, problems);
            requireInstanceField(craftingManager, "tasks", "Ljava/util/Map;", problems);
            requireInstanceField(craftingManager, "tasksToAdd", "Ljava/util/List;", problems);
            requireInstanceField(craftingManager, "tasksToRead", "Lnet/minecraft/nbt/ListTag;", problems);
        }

        ClassNode task = find(lookup, ICRAFTING_TASK);
        if (task == null) {
            problems.add("missing target class: " + ICRAFTING_TASK);
        } else {
            requireInstanceMethod(task, "getId", ICRAFTING_TASK_GET_ID_DESC, problems);
            requireInstanceMethod(task, "getPattern", ICRAFTING_TASK_GET_PATTERN_DESC, problems);
            requireInstanceMethod(task, "writeToNbt", ICRAFTING_TASK_WRITE_TO_NBT_DESC, problems);
        }

        ClassNode pattern = find(lookup, ICRAFTING_PATTERN);
        if (pattern == null) {
            problems.add("missing target class: " + ICRAFTING_PATTERN);
        } else {
            requireInstanceMethod(pattern, "getCraftingTaskFactoryId", ICRAFTING_PATTERN_FACTORY_ID_DESC, problems);
        }

        return problems;
    }

    /**
     * Verifies Refined Storage bytecode required by {@code refinedstorage.unloaded_chunks}.
     */
    public static List<String> problemsUnloadedChunks(MixinTargetPreflight.ClassLookup lookup) {
        List<String> problems = new ArrayList<>();

        ClassNode network = find(lookup, NETWORK);
        if (network == null) {
            problems.add("missing target class: " + NETWORK);
        } else {
            requireInstanceMethod(network, "update", "()V", problems);
            requireInstanceField(network, "level", "Lnet/minecraft/world/level/Level;", problems);
            requireInstanceField(network, "pos", "Lnet/minecraft/core/BlockPos;", problems);
            requireInstanceField(network, "amILoaded", "Z", problems);
            requireInstanceField(network, "couldRun", "Z", problems);
            requireInstanceField(network, "throttlingDisabled", "Z", problems);
            requireInstanceField(network, "ticksSinceUpdateChanged", "I", problems);
            requireInstanceField(network, "ticksSinceEnergyTypeChanged", "I", problems);
        }

        ClassNode iNetwork = find(lookup, INETWORK);
        if (iNetwork == null) {
            problems.add("missing target class: " + INETWORK);
        } else {
            requireInstanceMethod(iNetwork, "getLevel", "()Lnet/minecraft/world/level/Level;", problems);
            requireInstanceMethod(iNetwork, "getPosition", "()Lnet/minecraft/core/BlockPos;", problems);
            requireInstanceMethod(iNetwork, "getNodeGraph", "()L" + INETWORK_NODE_GRAPH + ";", problems);
        }

        ClassNode graph = find(lookup, NETWORK_NODE_GRAPH);
        if (graph == null) {
            problems.add("missing target class: " + NETWORK_NODE_GRAPH);
        } else {
            requireInstanceMethod(graph, "invalidate", NETWORK_NODE_GRAPH_INVALIDATE_DESC, problems);
            requireInstanceField(graph, "network", "L" + INETWORK + ";", problems);
        }

        ClassNode operator = find(lookup, NETWORK_NODE_GRAPH_OPERATOR);
        if (operator == null) {
            problems.add("missing target class: " + NETWORK_NODE_GRAPH_OPERATOR);
        } else {
            requireInstanceMethod(operator, "apply", OPERATOR_APPLY_DESC, problems);
            requireInstanceField(operator, "this$0", "L" + NETWORK_NODE_GRAPH + ";", problems);
        }

        ClassNode listener = find(lookup, NETWORK_LISTENER);
        if (listener == null) {
            problems.add("missing target class: " + NETWORK_LISTENER);
        } else {
            MethodNode onLevelTick = findMethod(listener, "onLevelTick", LISTENER_ON_LEVEL_TICK_DESC, false);
            if (onLevelTick == null) {
                problems.add("missing instance method: " + NETWORK_LISTENER + ".onLevelTick"
                        + LISTENER_ON_LEVEL_TICK_DESC);
            } else if (!callsMethod(onLevelTick, INETWORK_NODE, "update", "()V")) {
                problems.add("missing INetworkNode.update()V call site in " + NETWORK_LISTENER + ".onLevelTick");
            }
        }

        ClassNode networkNode = find(lookup, NETWORK_NODE);
        if (networkNode == null) {
            problems.add("missing target class: " + NETWORK_NODE);
        } else {
            requireInstanceMethod(networkNode, "getLevel", "()Lnet/minecraft/world/level/Level;", problems);
            requireInstanceMethod(networkNode, "getPos", "()Lnet/minecraft/core/BlockPos;", problems);
            requireInstanceMethod(networkNode, "update", "()V", problems);
        }

        ClassNode iNetworkNode = find(lookup, INETWORK_NODE);
        if (iNetworkNode == null) {
            problems.add("missing target class: " + INETWORK_NODE);
        } else {
            requireInstanceMethod(iNetworkNode, "update", "()V", problems);
            requireInstanceMethod(iNetworkNode, "getLevel", "()Lnet/minecraft/world/level/Level;", problems);
            requireInstanceMethod(iNetworkNode, "getPos", "()Lnet/minecraft/core/BlockPos;", problems);
            requireInstanceMethod(iNetworkNode, "getNetwork", "()L" + INETWORK + ";", problems);
            requireInstanceMethod(iNetworkNode, "canConduct", "(Lnet/minecraft/core/Direction;)Z", problems);
            requireInstanceMethod(iNetworkNode, "canReceive", "(Lnet/minecraft/core/Direction;)Z", problems);
        }

        ClassNode networkUtils = find(lookup, NETWORK_UTILS);
        if (networkUtils == null) {
            problems.add("missing target class: " + NETWORK_UTILS);
        } else if (findMethod(networkUtils, "getNodeFromBlockEntity", NETWORK_UTILS_GET_NODE_DESC, true) == null) {
            problems.add("missing static method: " + NETWORK_UTILS + ".getNodeFromBlockEntity"
                    + NETWORK_UTILS_GET_NODE_DESC);
        }

        ClassNode action = find(lookup, ACTION);
        if (action == null) {
            problems.add("missing target class: " + ACTION);
        } else if (findField(action, "PERFORM", "L" + ACTION + ";", true) == null) {
            problems.add("missing static field: " + ACTION + ".PERFORM:L" + ACTION + ";");
        }

        return problems;
    }

    /**
     * Detects whether VaultIntegrations' {@code REFINED_STORAGE_NO_FORCED_CHUNK_LOADS} storage fix is active.
     *
     * <p>Returns {@code false} when {@code iskallia.vaultintegrations.storage.StorageFix} does not exist
     * (e.g., VaultIntegrations 1.0.16–1.0.21 or VaultIntegrations absent). When {@code StorageFix} does exist,
     * fails closed ({@code true}) if {@code REFINED_STORAGE_NO_FORCED_CHUNK_LOADS.isActive()} returns {@code true}
     * or cannot be read cleanly.
     */
    public static boolean isVaultIntegrationsRsChunkFixActive(ClassLoader loader) {
        return isVaultIntegrationsRsChunkFixActive(loader, false);
    }

    /**
     * Variant that accepts whether {@code StorageFix.class} was already confirmed present as a mod resource.
     * When {@code storageFixResourcePresent} is {@code true}, a {@link ClassNotFoundException} indicates a
     * classloader visibility mismatch rather than an absent class, so this probe fails closed ({@code true}).
     */
    public static boolean isVaultIntegrationsRsChunkFixActive(
            ClassLoader loader,
            boolean storageFixResourcePresent
    ) {
        ClassLoader effective = loader != null ? loader : RefinedStorageCompatLayouts.class.getClassLoader();
        Class<?> storageFixClass;
        try {
            storageFixClass = Class.forName(VI_STORAGE_FIX_CLASS, false, effective);
        } catch (ClassNotFoundException absent) {
            return storageFixResourcePresent;
        } catch (Throwable unreadable) {
            return true;
        }

        try {
            Field constantField = storageFixClass.getField(VI_RS_NO_FORCED_CHUNK_LOADS);
            Object constant = constantField.get(null);
            if (constant == null) {
                return true;
            }
            Method isActiveMethod = storageFixClass.getMethod("isActive");
            Object result = isActiveMethod.invoke(constant);
            if (result instanceof Boolean active) {
                return active;
            }
            return true;
        } catch (Throwable unreadable) {
            return true;
        }
    }

    private static ClassNode find(MixinTargetPreflight.ClassLookup lookup, String internalName) {
        if (lookup == null) {
            return null;
        }
        try {
            return lookup.find(internalName);
        } catch (Exception | LinkageError unavailable) {
            return null;
        }
    }

    private static void requireInstanceMethod(
            ClassNode owner,
            String name,
            String desc,
            List<String> problems
    ) {
        if (findMethod(owner, name, desc, false) == null) {
            problems.add("missing instance method: " + owner.name + "." + name + desc);
        }
    }

    private static void requireInstanceField(
            ClassNode owner,
            String name,
            String desc,
            List<String> problems
    ) {
        if (findField(owner, name, desc, false) == null) {
            problems.add("missing instance field: " + owner.name + "." + name + ":" + desc);
        }
    }

    private static MethodNode findMethod(ClassNode owner, String name, String desc, boolean wantStatic) {
        if (owner.methods == null) {
            return null;
        }
        for (MethodNode method : owner.methods) {
            boolean isStatic = (method.access & Opcodes.ACC_STATIC) != 0;
            if (isStatic == wantStatic && name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }

    private static FieldNode findField(ClassNode owner, String name, String desc, boolean wantStatic) {
        if (owner.fields == null) {
            return null;
        }
        for (FieldNode field : owner.fields) {
            boolean isStatic = (field.access & Opcodes.ACC_STATIC) != 0;
            if (isStatic == wantStatic && name.equals(field.name) && desc.equals(field.desc)) {
                return field;
            }
        }
        return null;
    }

    private static boolean callsMethod(MethodNode method, String owner, String name, String desc) {
        if (method.instructions == null) {
            return false;
        }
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
}
