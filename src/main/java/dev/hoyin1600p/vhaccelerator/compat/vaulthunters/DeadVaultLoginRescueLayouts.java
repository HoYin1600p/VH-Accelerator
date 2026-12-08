package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import dev.hoyin1600p.vhaccelerator.compat.MixinTargetPreflight;
import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * ASM bytecode preflight verifying the Vault Hunters classes and signatures used by
 * {@link DeadVaultLoginRescue} across supported Vault Hunters builds.
 */
public final class DeadVaultLoginRescueLayouts {
    public static final String MIXIN =
            "dev.hoyin1600p.vhaccelerator.mixin.compat.vaulthunters.DeadVaultLoginRescueMixin";
    public static final String GROUP = MIXIN;

    static final String VIRTUAL_WORLD = "iskallia/vault/core/world/storage/VirtualWorld";
    static final String SERVER_VAULTS = "iskallia/vault/world/data/ServerVaults";
    static final String VAULT = "iskallia/vault/core/vault/Vault";
    static final String DATA_OBJECT = "iskallia/vault/core/data/DataObject";
    static final String IDATA_OBJECT = "iskallia/vault/core/data/IDataObject";
    static final String SERVER_LEVEL = "net/minecraft/server/level/ServerLevel";

    private DeadVaultLoginRescueLayouts() {
    }

    public static List<String> problems(MixinTargetPreflight.ClassLookup lookup) {
        List<String> problems = new ArrayList<>();

        ClassNode virtualWorld = find(lookup, VIRTUAL_WORLD);
        if (virtualWorld == null) {
            problems.add("missing required class: " + VIRTUAL_WORLD);
        } else {
            if (!SERVER_LEVEL.equals(virtualWorld.superName)) {
                problems.add(VIRTUAL_WORLD + " does not extend " + SERVER_LEVEL
                        + " (found super=" + virtualWorld.superName + ")");
            }
            requirePublicMethod(virtualWorld, "isMarkedForDeletion", "()Z", problems);
        }

        ClassNode serverVaults = find(lookup, SERVER_VAULTS);
        if (serverVaults == null) {
            problems.add("missing required class: " + SERVER_VAULTS);
        } else {
            requirePublicStaticMethod(
                    serverVaults,
                    "get",
                    "(Lnet/minecraft/world/level/Level;)Ljava/util/Optional;",
                    problems
            );
            requirePublicStaticMethod(
                    serverVaults,
                    "get",
                    "(Ljava/util/UUID;)Ljava/util/Optional;",
                    problems
            );
        }

        ClassNode vault = find(lookup, VAULT);
        if (vault == null) {
            problems.add("missing required class: " + VAULT);
        } else {
            if (!DATA_OBJECT.equals(vault.superName)) {
                problems.add(VAULT + " does not extend " + DATA_OBJECT
                        + " (found super=" + vault.superName + ")");
            }
            requirePublicStaticFinalField(
                    vault,
                    "FINISHED",
                    "Liskallia/vault/core/data/key/FieldKey;",
                    problems
            );
        }

        ClassNode iDataObject = find(lookup, IDATA_OBJECT);
        if (iDataObject == null) {
            problems.add("missing required class: " + IDATA_OBJECT);
        } else {
            requirePublicMethod(
                    iDataObject,
                    "has",
                    "(Liskallia/vault/core/data/key/GenericFieldKey;)Z",
                    problems
            );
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

    private static void requirePublicMethod(
            ClassNode node,
            String name,
            String desc,
            List<String> problems
    ) {
        if (node.methods != null) {
            for (MethodNode method : node.methods) {
                if (name.equals(method.name)
                        && desc.equals(method.desc)
                        && (method.access & Opcodes.ACC_PUBLIC) != 0
                        && (method.access & Opcodes.ACC_STATIC) == 0) {
                    return;
                }
            }
        }
        problems.add("missing required public method: " + node.name + "." + name + desc);
    }

    private static void requirePublicStaticMethod(
            ClassNode node,
            String name,
            String desc,
            List<String> problems
    ) {
        int required = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC;
        if (node.methods != null) {
            for (MethodNode method : node.methods) {
                if (name.equals(method.name)
                        && desc.equals(method.desc)
                        && (method.access & required) == required) {
                    return;
                }
            }
        }
        problems.add("missing required public static method: " + node.name + "." + name + desc);
    }

    private static void requirePublicStaticFinalField(
            ClassNode node,
            String name,
            String desc,
            List<String> problems
    ) {
        int required = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL;
        if (node.fields != null) {
            for (FieldNode field : node.fields) {
                if (name.equals(field.name)
                        && desc.equals(field.desc)
                        && (field.access & required) == required) {
                    return;
                }
            }
        }
        problems.add("missing required public static final field: " + node.name + "." + name + ":" + desc);
    }
}
