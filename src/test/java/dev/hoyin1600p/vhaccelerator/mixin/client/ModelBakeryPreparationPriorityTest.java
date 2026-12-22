package dev.hoyin1600p.vhaccelerator.mixin.client;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

class ModelBakeryPreparationPriorityTest {
    @Test
    void preparationStartsBeforeEitherConsumerAwaitsIt() throws IOException {
        int start = priority("ModelBakeryPreparationStartMixin");
        assertTrue(start < priority("ModelBakeryBlockStateMixin"));
        assertTrue(start < priority("ModelBakeryLocationPreloadMixin"));
    }

    /** {@code @Mixin} has class retention, so it is read from the bytecode. */
    private static int priority(String mixin) throws IOException {
        ClassNode node = new ClassNode();
        try (InputStream input = ModelBakeryPreparationPriorityTest.class
                .getResourceAsStream(mixin + ".class")) {
            assertNotNull(input, mixin);
            new ClassReader(input).accept(node, ClassReader.SKIP_CODE);
        }
        AnnotationNode annotation = node.invisibleAnnotations.stream()
                .filter(candidate -> candidate.desc.equals(
                        "Lorg/spongepowered/asm/mixin/Mixin;"))
                .findFirst()
                .orElseThrow();
        for (int index = 0; index < annotation.values.size(); index += 2) {
            if (annotation.values.get(index).equals("priority")) {
                return (Integer) annotation.values.get(index + 1);
            }
        }
        return 1_000;
    }
}
