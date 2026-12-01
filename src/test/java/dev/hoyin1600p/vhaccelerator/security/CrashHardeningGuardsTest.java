package dev.hoyin1600p.vhaccelerator.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextComponent;
import net.minecraft.network.chat.TranslatableComponent;
import net.minecraft.network.chat.TranslatableFormatException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CrashHardeningGuardsTest {

    @BeforeEach
    void resetMetrics() {
        CrashHardeningMetrics.resetForTests();
    }

    @Test
    void snbtDepthExceptionMatchesMinecraftLimitAndRecordsMetric() {
        assertEquals(512, CrashHardeningGuards.MAX_SNBT_DEPTH);
        StringReader reader = new StringReader("{{{");
        reader.setCursor(2);
        CommandSyntaxException ex = CrashHardeningGuards.snbtDepthExceeded(reader);
        assertTrue(ex.getMessage().contains("512"));
        assertEquals(1, CrashHardeningMetrics.snapshot().snbtDepthBlocked());
    }

    @Test
    void translatableTemplateAllowsNormalPayloadsAndBlocksBombs() {
        TranslatableComponent host = new TranslatableComponent("vha.test");
        TextComponent child = new TextComponent("hello");

        // Normal: 0 args, literal percent escapes, 4 repeats of a component arg, 10 repeats of a plain String arg.
        CrashHardeningGuards.validateTranslatableTemplate(host, "Plain text 100%%", new Object[0]);
        CrashHardeningGuards.validateTranslatableTemplate(host, "%1$s %1$s %1$s %1$s", new Object[] {child});
        CrashHardeningGuards.validateTranslatableTemplate(
                host,
                "%1$s".repeat(10),
                new Object[] {"plain-string"}
        );
        assertEquals(0, CrashHardeningMetrics.snapshot().translatableTemplateBlocked());
        assertTrue(CrashHardeningMetrics.snapshot().translatableActive());

        // 5 repeats of a Component argument -> blocked via TranslatableFormatException.
        assertThrows(
                TranslatableFormatException.class,
                () -> CrashHardeningGuards.validateTranslatableTemplate(
                        host,
                        "%1$s%1$s%1$s%1$s%1$s",
                        new Object[] {child}
                )
        );
        assertEquals(1, CrashHardeningMetrics.snapshot().translatableTemplateBlocked());

        // 65 placeholders -> blocked via TranslatableFormatException.
        assertThrows(
                TranslatableFormatException.class,
                () -> CrashHardeningGuards.validateTranslatableTemplate(
                        host,
                        "%1$s".repeat(65),
                        new Object[] {"x"}
                )
        );
        assertEquals(2, CrashHardeningMetrics.snapshot().translatableTemplateBlocked());
    }

    @Test
    void guardedVisitStopsDeepRecursionAndExponentialBranchingAndUnwindsOnException() {
        // 1. Deep linear recursion (depth 100) stops cleanly at MAX_TRANSLATABLE_VISIT_DEPTH (32).
        AtomicInteger reachedDepth = new AtomicInteger();
        FormattedText deepChain = new FormattedText() {
            @Override
            public <T> Optional<T> visit(ContentConsumer<T> consumer) {
                if (reachedDepth.incrementAndGet() >= 100) {
                    return Optional.empty();
                }
                return CrashHardeningGuards.guardedVisitPlain(this, consumer);
            }

            @Override
            public <T> Optional<T> visit(StyledContentConsumer<T> consumer, Style style) {
                return Optional.empty();
            }
        };
        CrashHardeningGuards.guardedVisitPlain(deepChain, s -> Optional.empty());
        assertEquals(CrashHardeningGuards.MAX_TRANSLATABLE_VISIT_DEPTH, reachedDepth.get());
        assertEquals(1, CrashHardeningMetrics.snapshot().translatableVisitBlocked());

        // 2. Exponential binary branching (2^20 = 1,048,576 nodes) stops at MAX_TRANSLATABLE_TOTAL_VISITS.
        AtomicInteger visits = new AtomicInteger();
        FormattedText binaryBomb = buildBinaryBomb(20, visits);
        CrashHardeningGuards.guardedVisitStyled(binaryBomb, (style, s) -> Optional.empty(), Style.EMPTY);
        assertTrue(
                visits.get() <= CrashHardeningGuards.MAX_TRANSLATABLE_TOTAL_VISITS + 1,
                "Expected visits capped near " + CrashHardeningGuards.MAX_TRANSLATABLE_TOTAL_VISITS
                        + " but saw " + visits.get()
        );
        assertEquals(2, CrashHardeningMetrics.snapshot().translatableVisitBlocked());

        // 3. Exception unwinding: throwing inside consumer must NOT leave ThreadLocal depth stuck.
        assertThrows(
                IllegalStateException.class,
                () -> CrashHardeningGuards.guardedVisitPlain(
                        FormattedText.of("boom"),
                        s -> {
                            throw new IllegalStateException("test");
                        }
                )
        );
        List<String> collected = new ArrayList<>();
        CrashHardeningGuards.guardedVisitPlain(
                FormattedText.of("ok"),
                s -> {
                    collected.add(s);
                    return Optional.empty();
                }
        );
        assertEquals(List.of("ok"), collected);
        assertEquals(2, CrashHardeningMetrics.snapshot().translatableVisitBlocked());
    }

    @Test
    void byteBufGuardsCapForgedPreallocationsAndRejectImpossibleLengths() {
        // Normal collection capacity passes untouched.
        AtomicInteger requestedCapacity = new AtomicInteger(-1);
        List<Object> normal = CrashHardeningGuards.guardContainerFactory(
                "readCollection",
                cap -> {
                    requestedCapacity.set(cap);
                    return new ArrayList<>(cap);
                },
                12,
                64
        );
        assertEquals(12, requestedCapacity.get());
        assertTrue(normal.isEmpty());
        assertEquals(0, CrashHardeningMetrics.snapshot().byteBufCapacityCapped());

        // Forged 1-billion collection count with 5 readable bytes caps pre-allocation to 5 (zero OOM).
        CrashHardeningGuards.guardContainerFactory(
                "readCollection",
                cap -> {
                    requestedCapacity.set(cap);
                    return new ArrayList<>(cap);
                },
                1_000_000_000,
                5
        );
        assertEquals(5, requestedCapacity.get());
        assertEquals(1, CrashHardeningMetrics.snapshot().byteBufCapacityCapped());

        // Negative collection count throws DecoderException immediately.
        assertThrows(
                DecoderException.class,
                () -> CrashHardeningGuards.guardContainerFactory(
                        "readMap",
                        ArrayList::new,
                        -1,
                        16
                )
        );
        assertEquals(1, CrashHardeningMetrics.snapshot().byteBufInvalidLengthBlocked());

        // Minimum-byte-length array checks.
        assertEquals(0, CrashHardeningGuards.validateMinimumByteLength("readByteArray", 0, 0, 1));
        assertEquals(16, CrashHardeningGuards.validateMinimumByteLength("readVarIntArray", 16, 16, 1));
        assertEquals(2, CrashHardeningGuards.validateMinimumByteLength("readLongArray", 2, 16, Long.BYTES));

        assertThrows(
                DecoderException.class,
                () -> CrashHardeningGuards.validateMinimumByteLength("readIntIdList", -5, 100, 1)
        );
        assertThrows(
                DecoderException.class,
                () -> CrashHardeningGuards.validateMinimumByteLength("readByteArray", 10_000_000, 8, 1)
        );
        assertThrows(
                DecoderException.class,
                () -> CrashHardeningGuards.validateMinimumByteLength("readLongArray", 2, 15, Long.BYTES)
        );
        assertEquals(4, CrashHardeningMetrics.snapshot().byteBufInvalidLengthBlocked());
        assertTrue(CrashHardeningMetrics.snapshot().byteBufActive());
        assertFalse(CrashHardeningMetrics.snapshot().tagParserActive());
    }

    private static FormattedText buildBinaryBomb(int levelsRemaining, AtomicInteger counter) {
        if (levelsRemaining <= 0) {
            return FormattedText.of("leaf");
        }
        FormattedText child = buildBinaryBomb(levelsRemaining - 1, counter);
        return new FormattedText() {
            @Override
            public <T> Optional<T> visit(ContentConsumer<T> consumer) {
                return Optional.empty();
            }

            @Override
            public <T> Optional<T> visit(StyledContentConsumer<T> consumer, Style style) {
                counter.incrementAndGet();
                Optional<T> first = CrashHardeningGuards.guardedVisitStyled(child, consumer, style);
                if (first.isPresent()) {
                    return first;
                }
                return CrashHardeningGuards.guardedVisitStyled(child, consumer, style);
            }
        };
    }
}
