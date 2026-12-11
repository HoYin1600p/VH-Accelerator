package dev.hoyin1600p.vhaccelerator.client.config.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

class VaultUiThemeTest {
    private static final String GUI_STYLE_COLOURS = "iskallia/vault/client/gui/style/GuiStyleColours";

    @Test
    void drawWithOwnColoursRunsDirectlyWhenVaultHookIsAbsent() {
        assertFalse(VaultUiTheme.hasDrawWithOwnColoursHook(),
                "Vault 3.22 GuiStyleColours should not be on the unit-test classpath");

        AtomicInteger runs = new AtomicInteger();
        VaultUiTheme.drawWithOwnColours(runs::incrementAndGet);
        assertEquals(1, runs.get());
    }

    @Test
    void currentPaletteFallsBackToDarkWhenVaultIsAbsent() {
        assertEquals(VaultUiTheme.FALLBACK_DARK, VaultUiTheme.currentPalette());
    }

    @Test
    void resolveHooksWithEmptyClassLoaderFallsBackCleanly() {
        ClassLoader emptyLoader = new ClassLoader(null) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                throw new ClassNotFoundException(name);
            }
        };
        VaultUiTheme.Hooks hooks = VaultUiTheme.resolveHooks(emptyLoader);
        assertNull(hooks.drawWithOwnColours());
        assertEquals(VaultUiTheme.FALLBACK_DARK, hooks.readCurrentPalette());
    }

    @Test
    void syntheticVaultHookTracksDepthAndPropagatesActionExceptionsWithoutReRunning() throws Exception {
        SyntheticColoursClassLoader loader = new SyntheticColoursClassLoader(false);
        VaultUiTheme.Hooks hooks = VaultUiTheme.resolveHooks(loader);
        assertNotNull(hooks.drawWithOwnColours(), "Synthetic GuiStyleColours hook should resolve");

        Class<?> coloursClass = Class.forName(GUI_STYLE_COLOURS.replace('/', '.'), true, loader);
        Field depthField = coloursClass.getField("ownColoursDepth");

        AtomicInteger runs = new AtomicInteger();
        AtomicInteger observedDepth = new AtomicInteger(-1);
        VaultUiTheme.invokeDrawWithOwnColours(hooks, () -> {
            runs.incrementAndGet();
            try {
                observedDepth.set(depthField.getInt(null));
            } catch (IllegalAccessException e) {
                throw new AssertionError(e);
            }
        });
        assertEquals(1, runs.get(), "drawAction must run exactly once");
        assertEquals(1, observedDepth.get(), "ownColoursDepth must be 1 while inside drawAction");
        assertEquals(0, depthField.getInt(null), "ownColoursDepth must return to 0 after drawAction");
        assertFalse(hooks.isDrawHookFailed());

        // When drawAction throws, it must run once and propagate the exact exception (never swallowed or re-drawn)
        IllegalStateException boom = new IllegalStateException("render failure");
        AtomicInteger throwingRuns = new AtomicInteger();
        IllegalStateException thrown = assertThrows(IllegalStateException.class, () ->
                VaultUiTheme.invokeDrawWithOwnColours(hooks, () -> {
                    throwingRuns.incrementAndGet();
                    throw boom;
                })
        );
        assertSame(boom, thrown);
        assertEquals(1, throwingRuns.get(), "throwing drawAction must never be invoked a second time");
        assertEquals(0, depthField.getInt(null), "try/finally in Vault hook must still reset depth");
        assertFalse(hooks.isDrawHookFailed(), "an exception inside drawAction must not disable the Vault hook");
    }

    @Test
    void brokenHookBeforeActionRunsFallsBackOnceAndDisablesHook() {
        SyntheticColoursClassLoader loader = new SyntheticColoursClassLoader(true);
        VaultUiTheme.Hooks hooks = VaultUiTheme.resolveHooks(loader);
        assertNotNull(hooks.drawWithOwnColours());
        assertFalse(hooks.isDrawHookFailed());

        AtomicInteger runs = new AtomicInteger();
        VaultUiTheme.invokeDrawWithOwnColours(hooks, runs::incrementAndGet);
        assertEquals(1, runs.get(), "fallback must still run drawAction once");
        assertTrue(hooks.isDrawHookFailed(), "broken hook should be cached as failed to stop retrying every frame");

        VaultUiTheme.invokeDrawWithOwnColours(hooks, runs::incrementAndGet);
        assertEquals(2, runs.get());
    }

    @Test
    void lightAndDarkPalettesProduceDistinctAccessibleColours() {
        VaultUiTheme.Palette light = VaultUiTheme.VANILLA_LIGHT;
        VaultUiTheme.Palette dark = VaultUiTheme.FALLBACK_DARK;

        assertTrue(light.light());
        assertFalse(dark.light());
        assertNotEquals(light.labelRgb(), dark.labelRgb());
        assertNotEquals(light.panelArgb(), dark.panelArgb());
        assertEquals(0xFF000000, light.panelArgb() & 0xFF000000);
        assertEquals(0xFF000000, dark.panelArgb() & 0xFF000000);
        assertEquals(0xFF000000, VaultUiTheme.opaque(0x123456) & 0xFF000000);
        assertEquals(0xFF123456, VaultUiTheme.opaque(0x123456));
        assertEquals(0xFF000000, VaultUiTheme.blend(0x000000, 0xFFFFFF, 0.0f));
        assertEquals(0xFFFFFFFF, VaultUiTheme.blend(0x000000, 0xFFFFFF, 1.0f));
    }

    private static final class SyntheticColoursClassLoader extends ClassLoader {
        private final byte[] bytes;

        SyntheticColoursClassLoader(boolean failBeforeRun) {
            super(VaultUiThemeTest.class.getClassLoader());
            this.bytes = generateGuiStyleColours(failBeforeRun);
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            if (GUI_STYLE_COLOURS.replace('/', '.').equals(name)) {
                return defineClass(name, bytes, 0, bytes.length);
            }
            throw new ClassNotFoundException(name);
        }

        private static byte[] generateGuiStyleColours(boolean failBeforeRun) {
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER,
                    GUI_STYLE_COLOURS, null, "java/lang/Object", null);
            cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "ownColoursDepth", "I", null, 0).visitEnd();

            MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                    "drawWithOwnColours", "(Ljava/lang/Runnable;)V", null, null);
            mv.visitCode();
            if (failBeforeRun) {
                mv.visitTypeInsn(Opcodes.NEW, "java/lang/IllegalStateException");
                mv.visitInsn(Opcodes.DUP);
                mv.visitLdcInsn("broken vault hook");
                mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/IllegalStateException",
                        "<init>", "(Ljava/lang/String;)V", false);
                mv.visitInsn(Opcodes.ATHROW);
            } else {
                // ownColoursDepth++; try { r.run(); } finally { ownColoursDepth--; }
                Label tryStart = new Label();
                Label tryEnd = new Label();
                Label catchAll = new Label();
                mv.visitTryCatchBlock(tryStart, tryEnd, catchAll, null);

                mv.visitFieldInsn(Opcodes.GETSTATIC, GUI_STYLE_COLOURS, "ownColoursDepth", "I");
                mv.visitInsn(Opcodes.ICONST_1);
                mv.visitInsn(Opcodes.IADD);
                mv.visitFieldInsn(Opcodes.PUTSTATIC, GUI_STYLE_COLOURS, "ownColoursDepth", "I");

                mv.visitLabel(tryStart);
                mv.visitVarInsn(Opcodes.ALOAD, 0);
                mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/lang/Runnable", "run", "()V", true);
                mv.visitLabel(tryEnd);

                mv.visitFieldInsn(Opcodes.GETSTATIC, GUI_STYLE_COLOURS, "ownColoursDepth", "I");
                mv.visitInsn(Opcodes.ICONST_1);
                mv.visitInsn(Opcodes.ISUB);
                mv.visitFieldInsn(Opcodes.PUTSTATIC, GUI_STYLE_COLOURS, "ownColoursDepth", "I");
                mv.visitInsn(Opcodes.RETURN);

                mv.visitLabel(catchAll);
                mv.visitVarInsn(Opcodes.ASTORE, 1);
                mv.visitFieldInsn(Opcodes.GETSTATIC, GUI_STYLE_COLOURS, "ownColoursDepth", "I");
                mv.visitInsn(Opcodes.ICONST_1);
                mv.visitInsn(Opcodes.ISUB);
                mv.visitFieldInsn(Opcodes.PUTSTATIC, GUI_STYLE_COLOURS, "ownColoursDepth", "I");
                mv.visitVarInsn(Opcodes.ALOAD, 1);
                mv.visitInsn(Opcodes.ATHROW);
            }
            mv.visitMaxs(0, 0);
            mv.visitEnd();

            cw.visitEnd();
            return cw.toByteArray();
        }
    }
}
