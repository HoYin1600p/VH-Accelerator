package dev.hoyin1600p.vhaccelerator.compat;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.hoyin1600p.vhaccelerator.compat.vaulthunters.vaultgen.VaultGenLayouts;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * Pure-ASM bytecode integrity check for compatibility mixin groups.
 *
 * <p>Reads class bytes without initializing optional or client classes and enforces exact group
 * and per-section registration counts, bounded transitive VHA helper-class closure, and explicit
 * contract coverage without generating or comparing a packaged JSON inventory.
 *
 * <p>Traversal covers statically declared instruction owners, superclass and interface fallback
 * for inherited method lookups, {@link Handle} constants (including {@code invokedynamic} bootstrap
 * handles and arguments), {@link Type} constants (unwrapping array element types), root
 * {@code <init>} constructors, and {@code <clinit>} initializers. Dynamic concrete dispatch on
 * interface-typed fields (for example {@code RuntimeBridge} -> {@code LiveRuntimeBridge}) is out
 * of scope for static instruction inspection.
 */
class CompatGroupBytecodeIntegrityTest {
    private static final String OWN_PREFIX = "dev/hoyin1600p/vhaccelerator/";
    private static final String MIXIN_CONFIG = "src/main/resources/vhaccelerator.mixins.json";
    private static final String INVENTORY_RESOURCE = "dev/hoyin1600p/vhaccelerator/compatibility-inventory.json";
    private static final String INVENTORY_CLASS_NAME = "dev.hoyin1600p.vhaccelerator.compat.CompatibilityInventory";
    private static final String INVENTORY_CLASS_RESOURCE = "dev/hoyin1600p/vhaccelerator/compat/CompatibilityInventory.class";
    private static final String COMMON_FERRITECORE_GROUP = "dev.hoyin1600p.vhaccelerator.mixin.compat.ferritecore";
    private static final String CLIENT_FERRITECORE_GROUP = "dev.hoyin1600p.vhaccelerator.mixin.client.compat.ferritecore";
    private static final String UNCONTRACTED_JEI_V10_GROUP = "dev.hoyin1600p.vhaccelerator.mixin.compat.jei.v10";

    // Exact baseline counts for vhaccelerator.mixins.json; update intentionally when adding/removing compat units.
    private static final int EXPECTED_COMPAT_GROUPS = 89;
    private static final int EXPECTED_COMPAT_MIXINS = 155;
    private static final int EXPECTED_MIXINS_SECTION_COMPAT = 69;
    private static final int EXPECTED_CLIENT_SECTION_COMPAT = 86;
    private static final int EXPECTED_SERVER_SECTION_COMPAT = 0;
    private static final int EXPECTED_EXPLICIT_CONTRACT_GROUPS = 23;

    // Bounded closure limits to prevent runaway traversal while ensuring every compat group fits within budget.
    private static final int MAX_HELPER_CLASSES = 512;
    private static final int MAX_VISITED_METHODS = 8191;

    @FunctionalInterface
    interface ClassLookup {
        ClassNode find(String internalName) throws Exception;
    }

    @Test
    void compatibilityInventoryResourceAndClassAreAbsent() {
        ClassLoader loader = CompatMixinGroups.class.getClassLoader();
        assertNull(loader.getResource(INVENTORY_RESOURCE),
                "Removed compatibility inventory JSON must not remain on the classpath: " + INVENTORY_RESOURCE);
        assertNull(loader.getResource(INVENTORY_CLASS_RESOURCE),
                "Removed CompatibilityInventory bytecode must not remain on the classpath: " + INVENTORY_CLASS_RESOURCE);
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName(INVENTORY_CLASS_NAME, false, loader),
                "Removed CompatibilityInventory class must not be loadable: " + INVENTORY_CLASS_NAME);
    }

    @Test
    void configuredCompatibilityGroupsPassBytecodeClosureAndContractChecks() throws Exception {
        ConfiguredCompat configured = readCompatibilityGroups();
        Map<String, List<String>> groups = configured.groups();
        Map<String, Integer> sectionCounts = configured.sectionCounts();
        int uniqueCompatMixins = groups.values().stream().mapToInt(List::size).sum();

        assertEquals(EXPECTED_COMPAT_GROUPS, groups.size(),
                "Compatibility group count changed; update EXPECTED_COMPAT_GROUPS after intentional additions/removals");
        assertEquals(EXPECTED_COMPAT_MIXINS, uniqueCompatMixins,
                "Unique compatibility mixin count changed; update EXPECTED_COMPAT_MIXINS after intentional additions/removals");
        assertEquals(EXPECTED_MIXINS_SECTION_COMPAT, sectionCounts.get("mixins"),
                "Common mixins section compatibility count changed; update EXPECTED_MIXINS_SECTION_COMPAT intentionally");
        assertEquals(EXPECTED_CLIENT_SECTION_COMPAT, sectionCounts.get("client"),
                "Client section compatibility count changed; update EXPECTED_CLIENT_SECTION_COMPAT intentionally");
        assertEquals(EXPECTED_SERVER_SECTION_COMPAT, sectionCounts.get("server"),
                "Server section compatibility count changed; update EXPECTED_SERVER_SECTION_COMPAT intentionally");

        int explicitContractGroups = 0;
        for (var entry : groups.entrySet()) {
            String group = entry.getKey();
            Walker walker = new Walker();
            for (String mixin : entry.getValue()) {
                ClassNode node = walker.resolve(mixin.replace('.', '/'));
                assertNotNull(node, "Compatibility mixin bytecode unavailable: " + mixin);
                List<String> targets = MixinTargetPreflight.targets(node);
                assertFalse(targets.isEmpty(),
                        "Compatibility mixin must declare non-empty @Mixin targets: " + mixin);
                for (String target : targets) {
                    assertFalse(target == null || target.isBlank(),
                            "Compatibility mixin must not declare a blank @Mixin target: " + mixin);
                }
                walker.enqueueDeclaredMethods(node);
            }
            walker.walk();

            if (CommonCompatibilityLayouts.isCommonGroup(group)
                    || StartupAdapterLayouts.isGroup(group)
                    || VaultGenLayouts.isGroup(group)) {
                explicitContractGroups++;
                assertNotNull(CommonCompatibilityLayouts.contract(group),
                        "Explicit contract group must return a non-null contract: " + group);
            } else {
                assertNull(CommonCompatibilityLayouts.contract(group),
                        "Group outside explicit contract predicates must return a null contract: " + group);
            }
        }

        assertEquals(EXPECTED_EXPLICIT_CONTRACT_GROUPS, explicitContractGroups,
                "Explicit contract group count changed; update EXPECTED_EXPLICIT_CONTRACT_GROUPS intentionally");

        assertTrue(groups.containsKey(COMMON_FERRITECORE_GROUP),
                "Expected common FerriteCore group to be registered");
        assertTrue(CommonCompatibilityLayouts.isCommonGroup(COMMON_FERRITECORE_GROUP));
        assertNotNull(CommonCompatibilityLayouts.contract(COMMON_FERRITECORE_GROUP),
                "Common FerriteCore group must have an explicit contract");

        assertTrue(groups.containsKey(CLIENT_FERRITECORE_GROUP),
                "Expected client FerriteCore group to be registered");
        assertFalse(CommonCompatibilityLayouts.isCommonGroup(CLIENT_FERRITECORE_GROUP),
                "Client FerriteCore group must not be classified as a common contract group");
        assertNull(CommonCompatibilityLayouts.contract(CLIENT_FERRITECORE_GROUP),
                "Client FerriteCore group must return a null contract");

        assertTrue(groups.containsKey(UNCONTRACTED_JEI_V10_GROUP),
                "Expected JEI v10 group to be registered");
        assertNull(CommonCompatibilityLayouts.contract(UNCONTRACTED_JEI_V10_GROUP),
                "Uncontracted JEI v10 group must return a null contract");
    }

    @Test
    void walkerVisitsMultiHopChainIncludingInitFieldHandleTypeAndFallback() throws Exception {
        String pkg = OWN_PREFIX + "fixture/";
        String root = pkg + "RootMixin";
        String initHelper = pkg + "InitHelper";
        String fieldOwner = pkg + "FieldOwner";
        String directType = pkg + "DirectType";
        String arrayElemType = pkg + "ArrayElemType";
        String handleTarget = pkg + "HandleTarget";
        String baseClass = pkg + "BaseClass";
        String baseTarget = pkg + "BaseTarget";
        String bridgeIface = pkg + "BridgeIface";
        String ifaceTarget = pkg + "IfaceTarget";
        String subClass = pkg + "SubClass";

        ClassNode rootNode = classNode(root, "java/lang/Object", List.of());
        rootNode.methods.add(methodNode("<init>", "()V",
                new MethodInsnNode(Opcodes.INVOKESTATIC, initHelper, "boot", "()V", false)));
        rootNode.methods.add(methodNode("entry", "()V",
                new FieldInsnNode(Opcodes.GETSTATIC, fieldOwner, "FLAG", "I"),
                new LdcInsnNode(Type.getType("L" + directType + ";")),
                new LdcInsnNode(Type.getType("[L" + arrayElemType + ";")),
                new LdcInsnNode(Type.getMethodType("()V")),
                new LdcInsnNode(Type.INT_TYPE),
                new LdcInsnNode(new Handle(Opcodes.H_INVOKESTATIC, handleTarget, "viaHandle", "()V", false)),
                new MethodInsnNode(Opcodes.INVOKEVIRTUAL, subClass, "inheritedMethod", "()V", false),
                new MethodInsnNode(Opcodes.INVOKEVIRTUAL, subClass, "ifaceMethod", "()V", false)));

        ClassNode initHelperNode = classNode(initHelper, "java/lang/Object", List.of());
        initHelperNode.methods.add(methodNode("boot", "()V"));

        ClassNode fieldOwnerNode = classNode(fieldOwner, "java/lang/Object", List.of());
        ClassNode directTypeNode = classNode(directType, "java/lang/Object", List.of());
        ClassNode arrayElemTypeNode = classNode(arrayElemType, "java/lang/Object", List.of());

        ClassNode handleTargetNode = classNode(handleTarget, "java/lang/Object", List.of());
        handleTargetNode.methods.add(methodNode("viaHandle", "()V"));

        ClassNode baseTargetNode = classNode(baseTarget, "java/lang/Object", List.of());
        baseTargetNode.methods.add(methodNode("leaf", "()V"));

        ClassNode baseClassNode = classNode(baseClass, "java/lang/Object", List.of());
        baseClassNode.methods.add(methodNode("inheritedMethod", "()V",
                new MethodInsnNode(Opcodes.INVOKESTATIC, baseTarget, "leaf", "()V", false)));

        ClassNode ifaceTargetNode = classNode(ifaceTarget, "java/lang/Object", List.of());
        ifaceTargetNode.methods.add(methodNode("leaf", "()V"));

        ClassNode bridgeIfaceNode = classNode(bridgeIface, "java/lang/Object", List.of());
        bridgeIfaceNode.access |= Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT;
        bridgeIfaceNode.methods.add(methodNode("ifaceMethod", "()V",
                new MethodInsnNode(Opcodes.INVOKESTATIC, ifaceTarget, "leaf", "()V", false)));

        ClassNode subClassNode = classNode(subClass, baseClass, List.of(bridgeIface));

        Map<String, ClassNode> fixture = Map.ofEntries(
                Map.entry(root, rootNode),
                Map.entry(initHelper, initHelperNode),
                Map.entry(fieldOwner, fieldOwnerNode),
                Map.entry(directType, directTypeNode),
                Map.entry(arrayElemType, arrayElemTypeNode),
                Map.entry(handleTarget, handleTargetNode),
                Map.entry(baseClass, baseClassNode),
                Map.entry(baseTarget, baseTargetNode),
                Map.entry(bridgeIface, bridgeIfaceNode),
                Map.entry(ifaceTarget, ifaceTargetNode),
                Map.entry(subClass, subClassNode));

        Walker walker = new Walker(fixture::get, MAX_HELPER_CLASSES, MAX_VISITED_METHODS);
        walker.resolve(root);
        walker.enqueueDeclaredMethods(rootNode);
        walker.walk();

        assertEquals(fixture.keySet(), walker.classes.keySet());
        assertTrue(walker.visited.contains(new MethodRef(root, "<init>", "()V")));
        assertTrue(walker.visited.contains(new MethodRef(initHelper, "boot", "()V")));
        assertTrue(walker.visited.contains(new MethodRef(handleTarget, "viaHandle", "()V")));
        assertTrue(walker.visited.contains(new MethodRef(baseTarget, "leaf", "()V")));
        assertTrue(walker.visited.contains(new MethodRef(ifaceTarget, "leaf", "()V")));
    }

    @Test
    void walkerTerminatesCleanlyOnCyclicReferences() throws Exception {
        String a = OWN_PREFIX + "fixture/CycleA";
        String b = OWN_PREFIX + "fixture/CycleB";
        ClassNode nodeA = classNode(a, "java/lang/Object", List.of());
        nodeA.methods.add(methodNode("ping", "()V",
                new MethodInsnNode(Opcodes.INVOKESTATIC, b, "pong", "()V", false)));
        ClassNode nodeB = classNode(b, "java/lang/Object", List.of());
        nodeB.methods.add(methodNode("pong", "()V",
                new MethodInsnNode(Opcodes.INVOKESTATIC, a, "ping", "()V", false)));

        Map<String, ClassNode> fixture = Map.of(a, nodeA, b, nodeB);
        Walker walker = new Walker(fixture::get, 4, 8);
        walker.resolve(a);
        walker.enqueueDeclaredMethods(nodeA);
        walker.walk();

        assertEquals(Set.of(a, b), walker.classes.keySet());
        assertTrue(walker.visited.contains(new MethodRef(a, "ping", "()V")));
        assertTrue(walker.visited.contains(new MethodRef(b, "pong", "()V")));
    }

    @Test
    void walkerFailsWhenTransitiveOwnHelperIsMissing() throws Exception {
        String root = OWN_PREFIX + "fixture/Root";
        String missing = OWN_PREFIX + "fixture/MissingHelper";
        ClassNode rootNode = classNode(root, "java/lang/Object", List.of());
        rootNode.methods.add(methodNode("go", "()V",
                new MethodInsnNode(Opcodes.INVOKESTATIC, missing, "boom", "()V", false)));

        Map<String, ClassNode> fixture = Map.of(root, rootNode);
        Walker walker = new Walker(fixture::get, MAX_HELPER_CLASSES, MAX_VISITED_METHODS);
        walker.resolve(root);
        walker.enqueueDeclaredMethods(rootNode);

        AssertionError error = assertThrows(AssertionError.class, walker::walk);
        assertTrue(error.getMessage().contains(missing), error.getMessage());
    }

    @Test
    void walkerFailsWhenClassOrMethodLimitsAreExceeded() throws Exception {
        String c1 = OWN_PREFIX + "fixture/LimitC1";
        String c2 = OWN_PREFIX + "fixture/LimitC2";
        String c3 = OWN_PREFIX + "fixture/LimitC3";
        ClassNode n1 = classNode(c1, "java/lang/Object", List.of());
        n1.methods.add(methodNode("go", "()V",
                new MethodInsnNode(Opcodes.INVOKESTATIC, c2, "go", "()V", false)));
        ClassNode n2 = classNode(c2, "java/lang/Object", List.of());
        n2.methods.add(methodNode("go", "()V",
                new MethodInsnNode(Opcodes.INVOKESTATIC, c3, "go", "()V", false)));
        ClassNode n3 = classNode(c3, "java/lang/Object", List.of());
        n3.methods.add(methodNode("go", "()V"));

        Map<String, ClassNode> classFixture = Map.of(c1, n1, c2, n2, c3, n3);
        Walker classWalker = new Walker(classFixture::get, 2, 16);
        classWalker.resolve(c1);
        classWalker.enqueueDeclaredMethods(n1);
        AssertionError classError = assertThrows(AssertionError.class, classWalker::walk);
        assertTrue(classError.getMessage().contains("Helper class closure exceeded max limit (2)"),
                classError.getMessage());

        String m1 = OWN_PREFIX + "fixture/LimitM1";
        ClassNode methodNodeOwner = classNode(m1, "java/lang/Object", List.of());
        methodNodeOwner.methods.add(methodNode("a", "()V",
                new MethodInsnNode(Opcodes.INVOKESTATIC, m1, "b", "()V", false),
                new MethodInsnNode(Opcodes.INVOKESTATIC, m1, "c", "()V", false)));
        methodNodeOwner.methods.add(methodNode("b", "()V"));
        methodNodeOwner.methods.add(methodNode("c", "()V"));

        Map<String, ClassNode> methodFixture = Map.of(m1, methodNodeOwner);
        Walker methodWalker = new Walker(methodFixture::get, 8, 2);
        methodWalker.resolve(m1);
        methodWalker.enqueueDeclaredMethods(methodNodeOwner);
        AssertionError methodError = assertThrows(AssertionError.class, methodWalker::walk);
        assertTrue(methodError.getMessage().contains("Method traversal exceeded max limit (2)"),
                methodError.getMessage());
    }

    private static ClassNode classNode(String internalName, String superName, List<String> interfaces) {
        ClassNode node = new ClassNode();
        node.version = Opcodes.V17;
        node.access = Opcodes.ACC_PUBLIC;
        node.name = internalName;
        node.superName = superName;
        node.interfaces = new ArrayList<>(interfaces);
        node.methods = new ArrayList<>();
        node.fields = new ArrayList<>();
        return node;
    }

    private static MethodNode methodNode(String name, String desc, AbstractInsnNode... instructions) {
        MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC, name, desc, null, null);
        for (AbstractInsnNode instruction : instructions) {
            method.instructions.add(instruction);
        }
        return method;
    }

    private record ConfiguredCompat(Map<String, List<String>> groups, Map<String, Integer> sectionCounts) { }

    private static ConfiguredCompat readCompatibilityGroups() throws Exception {
        JsonObject config = JsonParser.parseString(Files.readString(Path.of(MIXIN_CONFIG))).getAsJsonObject();
        String mixinPackage = config.get("package").getAsString();
        Set<String> seenRegistrations = new LinkedHashSet<>();
        Map<String, List<String>> groups = new LinkedHashMap<>();
        Map<String, Integer> sectionCounts = new LinkedHashMap<>();

        for (String section : List.of("mixins", "client", "server")) {
            int sectionCompatCount = 0;
            if (config.has(section)) {
                for (var element : config.getAsJsonArray(section)) {
                    String mixin = mixinPackage + "." + element.getAsString();
                    assertTrue(seenRegistrations.add(mixin),
                            "Duplicate mixin registration in " + MIXIN_CONFIG + " (" + section + "): " + mixin);
                    String group = CompatMixinGroups.groupOf(mixin);
                    if (group == null) {
                        continue;
                    }
                    sectionCompatCount++;
                    groups.computeIfAbsent(group, unused -> new ArrayList<>()).add(mixin);
                }
            }
            sectionCounts.put(section, sectionCompatCount);
        }
        return new ConfiguredCompat(groups, sectionCounts);
    }

    private record MethodRef(String owner, String name, String descriptor) { }

    /** Bounded transitive bytecode walker restricted to VHA-owned classes. */
    private static final class Walker {
        private final ClassLookup lookup;
        private final int maxClasses;
        private final int maxVisitedMethods;
        final Map<String, ClassNode> classes = new LinkedHashMap<>();
        final ArrayDeque<MethodRef> pending = new ArrayDeque<>();
        final Set<MethodRef> visited = new LinkedHashSet<>();

        Walker() {
            this(MixinTargetPreflightTest::read, MAX_HELPER_CLASSES, MAX_VISITED_METHODS);
        }

        Walker(ClassLookup lookup, int maxClasses, int maxVisitedMethods) {
            this.lookup = lookup;
            this.maxClasses = maxClasses;
            this.maxVisitedMethods = maxVisitedMethods;
        }

        ClassNode resolve(String owner) throws Exception {
            ClassNode existing = classes.get(owner);
            if (existing != null) {
                return existing;
            }
            assertTrue(classes.size() < maxClasses,
                    "Helper class closure exceeded max limit (" + maxClasses + ") at " + owner);
            ClassNode node = lookup.find(owner);
            assertNotNull(node, "Referenced VHA helper class bytecode unavailable: " + owner);
            classes.put(owner, node);
            pending.add(new MethodRef(owner, "<clinit>", "()V"));
            return node;
        }

        void enqueueDeclaredMethods(ClassNode node) {
            if (node.methods == null) {
                return;
            }
            for (MethodNode method : node.methods) {
                pending.add(new MethodRef(node.name, method.name, method.desc));
            }
        }

        void walk() throws Exception {
            while (!pending.isEmpty()) {
                MethodRef ref = pending.removeFirst();
                if (!visited.add(ref)) {
                    continue;
                }
                assertTrue(visited.size() <= maxVisitedMethods,
                        "Method traversal exceeded max limit (" + maxVisitedMethods + ") at "
                                + ref.owner + "." + ref.name + ref.descriptor);
                ClassNode node = resolve(ref.owner);
                MethodNode method = findMethod(node, ref.name, ref.descriptor);
                if (method == null) {
                    followSuperclassFallback(node, ref);
                    continue;
                }
                if (method.instructions == null) {
                    continue;
                }
                for (AbstractInsnNode instruction : method.instructions) {
                    visitInstruction(instruction);
                }
            }
        }

        private void visitInstruction(AbstractInsnNode instruction) throws Exception {
            if (instruction instanceof MethodInsnNode call) {
                followCall(call.owner, call.name, call.desc);
            } else if (instruction instanceof FieldInsnNode field) {
                followField(field.owner);
            } else if (instruction instanceof TypeInsnNode type) {
                if (type.desc.startsWith(OWN_PREFIX)) {
                    resolve(type.desc);
                }
            } else if (instruction instanceof LdcInsnNode value) {
                followConstant(value.cst);
            } else if (instruction instanceof InvokeDynamicInsnNode dynamic) {
                followConstant(dynamic.bsm);
                if (dynamic.bsmArgs != null) {
                    for (Object argument : dynamic.bsmArgs) {
                        followConstant(argument);
                    }
                }
            }
        }

        private void followSuperclassFallback(ClassNode node, MethodRef ref) throws Exception {
            if (ref.name.startsWith("<")) {
                return;
            }
            if (node.superName != null && node.superName.startsWith(OWN_PREFIX)) {
                followCall(node.superName, ref.name, ref.descriptor);
            }
            if (node.interfaces != null) {
                for (String iface : node.interfaces) {
                    if (iface.startsWith(OWN_PREFIX)) {
                        followCall(iface, ref.name, ref.descriptor);
                    }
                }
            }
        }

        private void followCall(String owner, String name, String descriptor) throws Exception {
            if (owner.startsWith(OWN_PREFIX)) {
                resolve(owner);
                pending.add(new MethodRef(owner, name, descriptor));
            }
        }

        private void followField(String owner) throws Exception {
            if (owner.startsWith(OWN_PREFIX)) {
                resolve(owner);
            }
        }

        private void followConstant(Object value) throws Exception {
            if (value instanceof Handle handle) {
                if (handle.getTag() > Opcodes.H_PUTSTATIC) {
                    followCall(handle.getOwner(), handle.getName(), handle.getDesc());
                } else {
                    followField(handle.getOwner());
                }
            } else if (value instanceof Type type) {
                Type target = type.getSort() == Type.ARRAY ? type.getElementType() : type;
                if (target.getSort() == Type.OBJECT) {
                    String internalName = target.getInternalName();
                    if (internalName.startsWith(OWN_PREFIX)) {
                        resolve(internalName);
                    }
                }
            }
        }

        private static MethodNode findMethod(ClassNode node, String name, String descriptor) {
            if (node.methods == null) {
                return null;
            }
            for (MethodNode candidate : node.methods) {
                if (candidate.name.equals(name) && candidate.desc.equals(descriptor)) {
                    return candidate;
                }
            }
            return null;
        }
    }
}
