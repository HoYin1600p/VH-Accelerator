package dev.hoyin1600p.vhaccelerator.compat.modleaks;

import dev.hoyin1600p.vhaccelerator.compat.MixinTargetPreflight;
import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * ASM bytecode preflight for {@code VaultIntegrationsAltarConduitLeakMixin}.
 *
 * <p>Accepts vulnerable {@code vaultintegrations} builds (verified on 1.0.16-1.0.22) where
 * {@code AltarConduitNode} extends Refined Storage {@code NetworkNode}, holds
 * {@code aeNode}/{@code aeConnection}/{@code altarConduit}, removes itself from
 * {@code INetworkNodeManager} in {@code onDisconnected} without calling
 * {@code IManagedGridNode.destroy()}, and does not guard {@code setupAE} with controller checks.
 * Cleanly skips non-vulnerable forks/rewrites such as {@code 1.0.19-paradise}
 * (extends {@code Object}), {@code 1.0.24+} ({@code AltarConduitNode} removed), and any future
 * same-shape build that patches {@code onDisconnected} or {@code setupAE} upstream.</p>
 */
public final class VaultIntegrationsAltarConduitLayouts {
    public static final String MIXIN =
            "dev.hoyin1600p.vhaccelerator.mixin.compat.modleaks.VaultIntegrationsAltarConduitLeakMixin";
    public static final String GROUP = MIXIN;

    static final String ALTAR_CONDUIT_NODE = "iskallia/vaultintegrations/altar/AltarConduitNode";
    static final String RS_NETWORK_NODE = "com/refinedmods/refinedstorage/apiimpl/network/node/NetworkNode";
    static final String RS_NETWORK_NODE_MANAGER =
            "com/refinedmods/refinedstorage/api/network/node/INetworkNodeManager";
    static final String AE_MANAGED_GRID_NODE = "appeng/api/networking/IManagedGridNode";
    static final String ALTAR_CONDUIT_BLOCK_ENTITY =
            "iskallia/vaultintegrations/block/entity/AltarConduitBlockEntity";

    private VaultIntegrationsAltarConduitLayouts() {
    }

    public static List<String> problems(MixinTargetPreflight.ClassLookup lookup) {
        List<String> problems = new ArrayList<>();
        ClassNode node = find(lookup, ALTAR_CONDUIT_NODE);
        if (node == null) {
            problems.add("missing target class: " + ALTAR_CONDUIT_NODE);
            return problems;
        }
        if (!RS_NETWORK_NODE.equals(node.superName)) {
            problems.add("AltarConduitNode does not extend " + RS_NETWORK_NODE
                    + " (found super=" + node.superName + ")");
            return problems;
        }

        requireField(node, "aeNode", "Lappeng/api/networking/IManagedGridNode;", problems);
        requireField(node, "aeConnection", "Lappeng/api/networking/IGridConnection;", problems);
        requireField(node, "altarConduit",
                "Liskallia/vaultintegrations/block/entity/AltarConduitBlockEntity;", problems);

        MethodNode setupAe = requireMethod(node, "setupAE",
                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V", problems);
        MethodNode onDisconnected = requireMethod(node, "onDisconnected",
                "(Lcom/refinedmods/refinedstorage/api/network/INetwork;)V", problems);
        requireMethod(node, "disconnect", "()V", problems);
        requireMethod(node, "update", "()V", problems);
        requireMethod(node, "updateAEConnections", "()Lnet/minecraft/core/BlockPos;", problems);
        requireMethod(node, "onConnected",
                "(Lcom/refinedmods/refinedstorage/api/network/INetwork;)V", problems);

        if (onDisconnected != null) {
            if (!invokesMethod(onDisconnected, RS_NETWORK_NODE_MANAGER, "removeNode")) {
                problems.add("AltarConduitNode.onDisconnected no longer calls INetworkNodeManager.removeNode");
            }
            if (invokesMethod(onDisconnected, AE_MANAGED_GRID_NODE, "destroy")) {
                problems.add("AltarConduitNode.onDisconnected already calls IManagedGridNode.destroy upstream");
            }
        }
        if (setupAe != null) {
            if (invokesMethod(setupAe, ALTAR_CONDUIT_BLOCK_ENTITY, "getAEController")
                    || invokesMethod(setupAe, ALTAR_CONDUIT_BLOCK_ENTITY, "getRSController")) {
                problems.add("AltarConduitNode.setupAE already checks controller presence upstream");
            }
        }

        ClassNode managedGridNode = find(lookup, AE_MANAGED_GRID_NODE);
        if (managedGridNode == null) {
            problems.add("missing required class: " + AE_MANAGED_GRID_NODE);
        } else {
            requireMethod(managedGridNode, "destroy", "()V", problems);
            requireMethod(managedGridNode, "getNode", "()Lappeng/api/networking/IGridNode;", problems);
        }

        ClassNode blockEntity = find(lookup, ALTAR_CONDUIT_BLOCK_ENTITY);
        if (blockEntity == null) {
            problems.add("missing required class: " + ALTAR_CONDUIT_BLOCK_ENTITY);
        } else {
            requireMethod(blockEntity, "getAEController", "()Ljava/util/Optional;", problems);
        }

        return problems;
    }

    private static ClassNode find(MixinTargetPreflight.ClassLookup lookup, String internalName) {
        try {
            return lookup.find(internalName);
        } catch (Exception | LinkageError unavailable) {
            return null;
        }
    }

    private static void requireField(ClassNode node, String name, String desc, List<String> problems) {
        if (node.fields != null) {
            for (FieldNode field : node.fields) {
                if (name.equals(field.name) && desc.equals(field.desc)) {
                    return;
                }
            }
        }
        problems.add("missing required field: " + node.name + "." + name + ":" + desc);
    }

    private static MethodNode requireMethod(ClassNode node, String name, String desc, List<String> problems) {
        if (node.methods != null) {
            for (MethodNode method : node.methods) {
                if (name.equals(method.name) && desc.equals(method.desc)) {
                    return method;
                }
            }
        }
        problems.add("missing required method: " + node.name + "." + name + desc);
        return null;
    }

    private static boolean invokesMethod(MethodNode method, String owner, String name) {
        if (method.instructions == null) {
            return false;
        }
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode mi && owner.equals(mi.owner) && name.equals(mi.name)) {
                return true;
            }
        }
        return false;
    }
}
