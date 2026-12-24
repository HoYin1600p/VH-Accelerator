package dev.hoyin1600p.vhaccelerator.mixin.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

class OptInMixinTargetSafetyTest {
    @Test
    void waterMediaRedirectIsInstanceAndDistantHorizonsRedirectIsStatic() throws IOException {
        ClassNode waterMedia = readClass(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/watermedia/WaterMediaDeferredStartMixin.class");
        MethodNode wmHandler = findMethod(waterMedia, "vha$startWaterMedia");
        assertNotNull(wmHandler, "WaterMediaDeferredStartMixin.vha$startWaterMedia must exist");
        assertFalse((wmHandler.access & Opcodes.ACC_STATIC) != 0,
                "Post-super() <init> @Redirect handler must be non-static in Mixin 0.8.5");

        ClassNode dh = readClass(
                "dev/hoyin1600p/vhaccelerator/mixin/compat/distanthorizons/DistantHorizonsNoExplicitGcMixin.class");
        MethodNode dhHandler = findMethod(dh, "vha$skipExplicitGc");
        assertNotNull(dhHandler, "DistantHorizonsNoExplicitGcMixin.vha$skipExplicitGc must exist");
        assertTrue((dhHandler.access & Opcodes.ACC_STATIC) != 0,
                "SharedApi.setDhWorld / finishAsyncClientWorldClose are static so handler must be static");
    }

    @Test
    void languageAndSpriteMixinsUseExplicitSrgLambdaTargetsWithoutRemap() throws IOException {
        assertSrgTarget(
                "dev/hoyin1600p/vhaccelerator/mixin/client/LanguageReloadOnlyMixin.class",
                "vhaccelerator$reloadLanguageOnly",
                "Lorg/spongepowered/asm/mixin/injection/Redirect;",
                "m_96098_(Lnet/minecraft/client/gui/components/Button;)V",
                "Lnet/minecraft/client/Minecraft;m_91391_()Ljava/util/concurrent/CompletableFuture;"
        );
        assertSrgTarget(
                "dev/hoyin1600p/vhaccelerator/mixin/client/SpriteMipmapParallelMixin.class",
                "vhaccelerator$useSharedWorkers",
                "Lorg/spongepowered/asm/mixin/injection/ModifyArg;",
                "m_174698_(ILjava/util/Queue;Ljava/util/List;Lnet/minecraft/server/packs/resources/ResourceManager;"
                        + "Lnet/minecraft/client/renderer/texture/TextureAtlasSprite$Info;IIII)V",
                "Ljava/util/concurrent/CompletableFuture;runAsync(Ljava/lang/Runnable;"
                        + "Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"
        );
    }

    private static void assertSrgTarget(
            String resource,
            String handlerName,
            String annotationDesc,
            String expectedMethod,
            String expectedInvokeTarget
    ) throws IOException {
        ClassNode node = readClass(resource);
        MethodNode handler = findMethod(node, handlerName);
        assertNotNull(handler, handlerName + " must exist in " + resource);
        AnnotationNode ann = findAnnotation(handler, annotationDesc);
        assertNotNull(ann, handlerName + " must carry " + annotationDesc);

        @SuppressWarnings("unchecked")
        List<String> methods = (List<String>) annotationValue(ann, "method");
        assertEquals(List.of(expectedMethod), methods, "Expected exact SRG method target");
        assertFalse(methods.get(0).contains("lambda$"), "Must not use unmapped lambda$ target name");
        assertEquals(Boolean.FALSE, annotationValue(ann, "remap"), "SRG target must set remap = false");

        AnnotationNode at = (AnnotationNode) annotationValue(ann, "at");
        assertNotNull(at, "Missing @At annotation on " + handlerName);
        assertEquals(expectedInvokeTarget, annotationValue(at, "target"), "Expected exact invoke target");
        assertEquals(Boolean.FALSE, annotationValue(at, "remap"), "@At must set remap = false for SRG target");
    }

    private static ClassNode readClass(String resource) throws IOException {
        ClassLoader loader = OptInMixinTargetSafetyTest.class.getClassLoader();
        try (InputStream in = loader.getResourceAsStream(resource)) {
            assertNotNull(in, "Missing compiled class resource: " + resource);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static MethodNode findMethod(ClassNode node, String name) {
        for (MethodNode method : node.methods) {
            if (name.equals(method.name)) {
                return method;
            }
        }
        return null;
    }

    private static AnnotationNode findAnnotation(MethodNode method, String desc) {
        if (method.invisibleAnnotations != null) {
            for (AnnotationNode ann : method.invisibleAnnotations) {
                if (desc.equals(ann.desc)) {
                    return ann;
                }
            }
        }
        if (method.visibleAnnotations != null) {
            for (AnnotationNode ann : method.visibleAnnotations) {
                if (desc.equals(ann.desc)) {
                    return ann;
                }
            }
        }
        return null;
    }

    private static Object annotationValue(AnnotationNode ann, String key) {
        if (ann.values == null) {
            return null;
        }
        for (int i = 0; i < ann.values.size(); i += 2) {
            if (key.equals(ann.values.get(i))) {
                return ann.values.get(i + 1);
            }
        }
        return null;
    }
}
