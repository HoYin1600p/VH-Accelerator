package dev.hoyin1600p.vhaccelerator.compat.quark;

import dev.hoyin1600p.vhaccelerator.compat.MixinTargetPreflight;
import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * ASM bytecode preflight for {@code QuarkModuleOrderMixin}.
 *
 * <p>Verifies that Quark's {@code ModuleFinder} exposes {@code getFoundModules()Ljava/util/Map;}
 * and {@code ModuleLoader} exposes {@code findModules()V} before applying the deterministic
 * module ordering mixin.
 */
public final class QuarkCompatLayouts {
    public static final String MIXIN =
            "dev.hoyin1600p.vhaccelerator.mixin.compat.quark.QuarkModuleOrderMixin";
    public static final String GROUP =
            "dev.hoyin1600p.vhaccelerator.mixin.compat.quark";

    static final String MODULE_FINDER = "vazkii/quark/base/module/ModuleFinder";
    static final String MODULE_LOADER = "vazkii/quark/base/module/ModuleLoader";

    private QuarkCompatLayouts() {
    }

    public static List<String> problems(MixinTargetPreflight.ClassLookup lookup) {
        List<String> problems = new ArrayList<>();

        ClassNode finder = find(lookup, MODULE_FINDER);
        if (finder == null) {
            problems.add("missing target class: " + MODULE_FINDER);
        } else {
            requireInstanceMethod(finder, "getFoundModules", "()Ljava/util/Map;", true, problems);
        }

        ClassNode loader = find(lookup, MODULE_LOADER);
        if (loader == null) {
            problems.add("missing required class: " + MODULE_LOADER);
        } else {
            requireInstanceMethod(loader, "findModules", "()V", false, problems);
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

    private static void requireInstanceMethod(
            ClassNode node,
            String name,
            String desc,
            boolean requirePublic,
            List<String> problems
    ) {
        if (node.methods != null) {
            for (MethodNode method : node.methods) {
                if (name.equals(method.name)
                        && desc.equals(method.desc)
                        && (method.access & Opcodes.ACC_STATIC) == 0
                        && (!requirePublic || (method.access & Opcodes.ACC_PUBLIC) != 0)) {
                    return;
                }
            }
        }
        problems.add("missing required method: " + node.name + "." + name + desc);
    }
}
