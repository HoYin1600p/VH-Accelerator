package dev.hoyin1600p.vhaccelerator.client.config.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

class VaultOptionsIntegrationTest {
    private static final String MENU_TAB = "iskallia/vault/client/gui/screen/options/MenuTab";
    private static final String OPTIONS_MENU_TAB = "iskallia/vault/client/gui/screen/options/OptionsMenuTab";
    private static final String BUTTON_ENTRY = "iskallia/vault/client/gui/screen/options/entry/ButtonEntry";
    private static final String OPTIONS_CATALOGUE = "iskallia/vault/client/gui/screen/options/entry/OptionsCatalogue";

    @BeforeEach
    void setUp() {
        VaultOptionsIntegration.resetForTesting();
    }

    @AfterEach
    void tearDown() {
        VaultOptionsIntegration.resetForTesting();
    }

    @Test
    void absentOptionsCatalogueIsGracefulNoOp() {
        ClassLoader empty = new ClassLoader(null) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                throw new ClassNotFoundException(name);
            }
        };
        assertFalse(VaultOptionsIntegration.registerWithClassLoader(empty, () -> {}));
    }

    @Test
    void vault3220WithoutRegisterMethodIsGracefulNoOp() {
        SyntheticVaultClassLoader loader = new SyntheticVaultClassLoader(false);
        assertFalse(VaultOptionsIntegration.registerWithClassLoader(loader, () -> {}));
    }

    @Test
    @SuppressWarnings("unchecked")
    void vault3222RegistersOneStoredConsumerCreatingFreshEntriesAndResolvesExactCtor() throws Exception {
        SyntheticVaultClassLoader loader = new SyntheticVaultClassLoader(true);
        AtomicInteger clicks = new AtomicInteger();

        assertTrue(VaultOptionsIntegration.registerWithClassLoader(loader, clicks::incrementAndGet));
        assertTrue(VaultOptionsIntegration.registerWithClassLoader(loader, clicks::incrementAndGet));

        Class<?> catalogue = Class.forName(OPTIONS_CATALOGUE.replace('/', '.'), true, loader);
        Field consumersField = catalogue.getField("CONSUMERS");
        CopyOnWriteArrayList<Consumer<List<Object>>> consumers =
                (CopyOnWriteArrayList<Consumer<List<Object>>>) consumersField.get(null);

        assertEquals(1, consumers.size(), "addIfAbsent must deduplicate the single stored Consumer");

        Consumer<List<Object>> registered = consumers.get(0);
        List<Object> firstScreenEntries = new ArrayList<>();
        List<Object> secondScreenEntries = new ArrayList<>();
        registered.accept(firstScreenEntries);
        registered.accept(secondScreenEntries);

        assertEquals(1, firstScreenEntries.size());
        assertEquals(1, secondScreenEntries.size());
        Object firstEntry = firstScreenEntries.get(0);
        Object secondEntry = secondScreenEntries.get(0);
        assertNotSame(firstEntry, secondEntry, "Each clientEntries() call must construct a fresh ButtonEntry");
        assertSame(firstEntry.getClass(), secondEntry.getClass());

        Field buttonLabelField = firstEntry.getClass().getField("buttonLabel");
        assertEquals("Settings...", buttonLabelField.get(firstEntry));

        Field actionField = firstEntry.getClass().getField("action");
        ((Runnable) actionField.get(firstEntry)).run();
        assertEquals(1, clicks.get());
    }

    /**
     * Generates minimal in-memory Vault 3.22.x classes matching the javap signatures verified in
     * the Opus design review (including the competing Supplier-label ButtonEntry overload).
     */
    private static final class SyntheticVaultClassLoader extends ClassLoader {
        private final Map<String, byte[]> classes = new HashMap<>();

        SyntheticVaultClassLoader(boolean includeRegisterMethod) {
            super(VaultOptionsIntegrationTest.class.getClassLoader());
            classes.put(MENU_TAB.replace('/', '.'), generateMenuTab());
            classes.put(OPTIONS_MENU_TAB.replace('/', '.'), generateOptionsMenuTab());
            classes.put(BUTTON_ENTRY.replace('/', '.'), generateButtonEntry());
            classes.put(OPTIONS_CATALOGUE.replace('/', '.'), generateOptionsCatalogue(includeRegisterMethod));
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            byte[] bytes = classes.get(name);
            if (bytes == null) {
                throw new ClassNotFoundException(name);
            }
            return defineClass(name, bytes, 0, bytes.length);
        }

        private static byte[] generateMenuTab() {
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT,
                    MENU_TAB, null, "java/lang/Object", null);
            cw.visitEnd();
            return cw.toByteArray();
        }

        private static byte[] generateOptionsMenuTab() {
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER | Opcodes.ACC_ENUM,
                    OPTIONS_MENU_TAB,
                    "Ljava/lang/Enum<L" + OPTIONS_MENU_TAB + ";>;L" + MENU_TAB + ";",
                    "java/lang/Enum",
                    new String[] {MENU_TAB});

            cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_ENUM,
                    "VAULT", "L" + OPTIONS_MENU_TAB + ";", null, null).visitEnd();
            cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_SYNTHETIC,
                    "$VALUES", "[L" + OPTIONS_MENU_TAB + ";", null, null).visitEnd();

            MethodVisitor init = cw.visitMethod(Opcodes.ACC_PRIVATE, "<init>", "(Ljava/lang/String;I)V", null, null);
            init.visitCode();
            init.visitVarInsn(Opcodes.ALOAD, 0);
            init.visitVarInsn(Opcodes.ALOAD, 1);
            init.visitVarInsn(Opcodes.ILOAD, 2);
            init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Enum", "<init>", "(Ljava/lang/String;I)V", false);
            init.visitInsn(Opcodes.RETURN);
            init.visitMaxs(0, 0);
            init.visitEnd();

            MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
            clinit.visitCode();
            clinit.visitTypeInsn(Opcodes.NEW, OPTIONS_MENU_TAB);
            clinit.visitInsn(Opcodes.DUP);
            clinit.visitLdcInsn("VAULT");
            clinit.visitInsn(Opcodes.ICONST_0);
            clinit.visitMethodInsn(Opcodes.INVOKESPECIAL, OPTIONS_MENU_TAB, "<init>", "(Ljava/lang/String;I)V", false);
            clinit.visitFieldInsn(Opcodes.PUTSTATIC, OPTIONS_MENU_TAB, "VAULT", "L" + OPTIONS_MENU_TAB + ";");
            clinit.visitInsn(Opcodes.ICONST_1);
            clinit.visitTypeInsn(Opcodes.ANEWARRAY, OPTIONS_MENU_TAB);
            clinit.visitInsn(Opcodes.DUP);
            clinit.visitInsn(Opcodes.ICONST_0);
            clinit.visitFieldInsn(Opcodes.GETSTATIC, OPTIONS_MENU_TAB, "VAULT", "L" + OPTIONS_MENU_TAB + ";");
            clinit.visitInsn(Opcodes.AASTORE);
            clinit.visitFieldInsn(Opcodes.PUTSTATIC, OPTIONS_MENU_TAB, "$VALUES", "[L" + OPTIONS_MENU_TAB + ";");
            clinit.visitInsn(Opcodes.RETURN);
            clinit.visitMaxs(0, 0);
            clinit.visitEnd();

            MethodVisitor values = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                    "values", "()[L" + OPTIONS_MENU_TAB + ";", null, null);
            values.visitCode();
            values.visitFieldInsn(Opcodes.GETSTATIC, OPTIONS_MENU_TAB, "$VALUES", "[L" + OPTIONS_MENU_TAB + ";");
            values.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "[L" + OPTIONS_MENU_TAB + ";", "clone", "()Ljava/lang/Object;", false);
            values.visitTypeInsn(Opcodes.CHECKCAST, "[L" + OPTIONS_MENU_TAB + ";");
            values.visitInsn(Opcodes.ARETURN);
            values.visitMaxs(0, 0);
            values.visitEnd();

            cw.visitEnd();
            return cw.toByteArray();
        }

        private static byte[] generateButtonEntry() {
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER,
                    BUTTON_ENTRY, null, "java/lang/Object", null);
            cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, "buttonLabel", "Ljava/lang/String;", null, null).visitEnd();
            cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, "action", "Ljava/lang/Runnable;", null, null).visitEnd();

            // Exact 8-arg String-label constructor
            String desc1 = "(Ljava/lang/String;L" + MENU_TAB
                    + ";Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/Runnable;Ljava/util/function/Supplier;)V";
            MethodVisitor ctor1 = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", desc1, null, null);
            ctor1.visitCode();
            ctor1.visitVarInsn(Opcodes.ALOAD, 0);
            ctor1.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
            ctor1.visitVarInsn(Opcodes.ALOAD, 0);
            ctor1.visitVarInsn(Opcodes.ALOAD, 6);
            ctor1.visitFieldInsn(Opcodes.PUTFIELD, BUTTON_ENTRY, "buttonLabel", "Ljava/lang/String;");
            ctor1.visitVarInsn(Opcodes.ALOAD, 0);
            ctor1.visitVarInsn(Opcodes.ALOAD, 7);
            ctor1.visitFieldInsn(Opcodes.PUTFIELD, BUTTON_ENTRY, "action", "Ljava/lang/Runnable;");
            ctor1.visitInsn(Opcodes.RETURN);
            ctor1.visitMaxs(0, 0);
            ctor1.visitEnd();

            // Competing 3.22.2+ overload where arg 6 is Supplier<String>
            String desc2 = "(Ljava/lang/String;L" + MENU_TAB
                    + ";Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/util/function/Supplier;Ljava/lang/Runnable;Ljava/util/function/Supplier;)V";
            MethodVisitor ctor2 = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", desc2, null, null);
            ctor2.visitCode();
            ctor2.visitVarInsn(Opcodes.ALOAD, 0);
            ctor2.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
            ctor2.visitVarInsn(Opcodes.ALOAD, 0);
            ctor2.visitLdcInsn("WRONG_OVERLOAD");
            ctor2.visitFieldInsn(Opcodes.PUTFIELD, BUTTON_ENTRY, "buttonLabel", "Ljava/lang/String;");
            ctor2.visitVarInsn(Opcodes.ALOAD, 0);
            ctor2.visitVarInsn(Opcodes.ALOAD, 7);
            ctor2.visitFieldInsn(Opcodes.PUTFIELD, BUTTON_ENTRY, "action", "Ljava/lang/Runnable;");
            ctor2.visitInsn(Opcodes.RETURN);
            ctor2.visitMaxs(0, 0);
            ctor2.visitEnd();

            cw.visitEnd();
            return cw.toByteArray();
        }

        private static byte[] generateOptionsCatalogue(boolean includeRegisterMethod) {
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER,
                    OPTIONS_CATALOGUE, null, "java/lang/Object", null);
            cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                    "CONSUMERS", "Ljava/util/concurrent/CopyOnWriteArrayList;", null, null).visitEnd();

            MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
            clinit.visitCode();
            clinit.visitTypeInsn(Opcodes.NEW, "java/util/concurrent/CopyOnWriteArrayList");
            clinit.visitInsn(Opcodes.DUP);
            clinit.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/util/concurrent/CopyOnWriteArrayList", "<init>", "()V", false);
            clinit.visitFieldInsn(Opcodes.PUTSTATIC, OPTIONS_CATALOGUE, "CONSUMERS",
                    "Ljava/util/concurrent/CopyOnWriteArrayList;");
            clinit.visitInsn(Opcodes.RETURN);
            clinit.visitMaxs(0, 0);
            clinit.visitEnd();

            if (includeRegisterMethod) {
                MethodVisitor reg = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                        "register", "(Ljava/util/function/Consumer;)V", null, null);
                reg.visitCode();
                reg.visitFieldInsn(Opcodes.GETSTATIC, OPTIONS_CATALOGUE, "CONSUMERS",
                        "Ljava/util/concurrent/CopyOnWriteArrayList;");
                reg.visitVarInsn(Opcodes.ALOAD, 0);
                reg.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/util/concurrent/CopyOnWriteArrayList",
                        "addIfAbsent", "(Ljava/lang/Object;)Z", false);
                reg.visitInsn(Opcodes.POP);
                reg.visitInsn(Opcodes.RETURN);
                reg.visitMaxs(0, 0);
                reg.visitEnd();
            }

            cw.visitEnd();
            return cw.toByteArray();
        }
    }

    @Test
    void entryLabelAndDescriptionIncludeColoredUpdateSeverityWhenAvailable() {
        assertEquals("VH Accelerator", VaultOptionsIntegration.formatEntryLabel(null));
        assertFalse(VaultOptionsIntegration.formatEntryDescription(null).contains("Update Available"));

        var normal = new dev.hoyin1600p.vhaccelerator.client.update.UpdateNotice(
                "vhaccelerator",
                "VH Accelerator",
                "1.4.1",
                dev.hoyin1600p.vhaccelerator.client.update.UpdateNotice.Severity.NORMAL,
                "Faster startup",
                "https://www.curseforge.com/minecraft/mc-mods/vh-accelerator"
        );
        assertEquals("VH Accelerator \u00A76(Update)", VaultOptionsIntegration.formatEntryLabel(normal));
        assertTrue(VaultOptionsIntegration.formatEntryDescription(normal)
                .endsWith("\n\u00A76Update Available (v1.4.1): Faster startup"));

        var critical = new dev.hoyin1600p.vhaccelerator.client.update.UpdateNotice(
                "vhaccelerator",
                "VH Accelerator",
                "1.4.2",
                dev.hoyin1600p.vhaccelerator.client.update.UpdateNotice.Severity.CRITICAL,
                "Vault 3.22.4 crash fix",
                "https://www.curseforge.com/minecraft/mc-mods/vh-accelerator"
        );
        assertEquals("VH Accelerator \u00A7c(Critical Update)", VaultOptionsIntegration.formatEntryLabel(critical));
        assertTrue(VaultOptionsIntegration.formatEntryDescription(critical)
                .endsWith("\n\u00A7cCritical Update Available (v1.4.2): Vault 3.22.4 crash fix"));
    }
}
