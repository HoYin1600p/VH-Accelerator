package dev.hoyin1600p.vhaccelerator.security;

import com.mojang.brigadier.ImmutableStringReader;
import com.mojang.brigadier.LiteralMessage;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import io.netty.handler.codec.DecoderException;
import java.util.Optional;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TranslatableComponent;
import net.minecraft.network.chat.TranslatableFormatException;

/**
 * Pure validation and bounding logic for Piece 6 (Packet &amp; NBT Crash Exploit Hardening).
 *
 * <p>All limits are chosen so legitimate Minecraft, Forge, and Vault Hunters payloads
 * never hit them while known 1.18.2 crash, StackOverflowError, CPU-amplification, and
 * multi-gigabyte OOM vectors are stopped cleanly.
 */
public final class CrashHardeningGuards {
    /** Matches Minecraft 1.20.2+'s {@code NbtAccounter} / {@code TagParser} nesting cap. */
    public static final int MAX_SNBT_DEPTH = 512;

    /** Maximum {@code %s} / {@code %n$s} substitutions in a single translation template. */
    public static final int MAX_TRANSLATABLE_PLACEHOLDERS = 64;

    /** Maximum times a single {@link Component} argument may be expanded in one template. */
    public static final int MAX_SAME_COMPONENT_ARG_REPEATS = 4;

    /** Maximum nesting depth while visiting {@link TranslatableComponent} parts. */
    public static final int MAX_TRANSLATABLE_VISIT_DEPTH = 32;

    /** Maximum total part visits per root {@link TranslatableComponent} traversal. */
    public static final int MAX_TRANSLATABLE_TOTAL_VISITS = 4096;

    private static final SimpleCommandExceptionType ERROR_SNBT_DEPTH =
            new SimpleCommandExceptionType(new LiteralMessage(
                    "SNBT nesting depth exceeds maximum allowed (" + MAX_SNBT_DEPTH + ")"));

    private static final Pattern FORMAT_PATTERN = Pattern.compile("%(?:(\\d+)\\$)?([A-Za-z%]|$)");

    private static final ThreadLocal<VisitState> VISIT_STATE = ThreadLocal.withInitial(VisitState::new);

    private CrashHardeningGuards() {
    }

    public static CommandSyntaxException snbtDepthExceeded(ImmutableStringReader reader) {
        CrashHardeningMetrics.recordSnbtDepthBlocked(MAX_SNBT_DEPTH);
        return ERROR_SNBT_DEPTH.createWithContext(reader);
    }

    /**
     * Validates a {@link TranslatableComponent} template against placeholder-spam and
     * repeated-component amplification bombs (MC-251042). Throws
     * {@link TranslatableFormatException}, which vanilla {@code TranslatableComponent.decompose()}
     * catches and degrades cleanly to literal text.
     */
    public static void validateTranslatableTemplate(
            TranslatableComponent component,
            String template,
            Object[] args
    ) {
        CrashHardeningMetrics.markTranslatableActive();
        if (args == null || args.length == 0 || template == null || template.indexOf('%') < 0) {
            return;
        }
        Matcher matcher = FORMAT_PATTERN.matcher(template);
        int totalPlaceholders = 0;
        int nextAutoIndex = 0;
        int[] componentArgCounts = null;
        int pos = 0;
        while (matcher.find(pos)) {
            int start = matcher.start();
            int end = matcher.end();
            String type = matcher.group(2);
            if ("s".equals(type)) {
                totalPlaceholders++;
                if (totalPlaceholders > MAX_TRANSLATABLE_PLACEHOLDERS) {
                    CrashHardeningMetrics.recordTranslatableTemplateBlocked(
                            "placeholder_count", totalPlaceholders);
                    throw new TranslatableFormatException(
                            component,
                            "Too many format placeholders (" + totalPlaceholders + ")"
                    );
                }
                String indexGroup = matcher.group(1);
                int argIndex;
                if (indexGroup != null) {
                    try {
                        argIndex = Integer.parseInt(indexGroup) - 1;
                    } catch (NumberFormatException overflow) {
                        // Let vanilla's IllegalArgumentException -> TranslatableFormatException path handle it.
                        return;
                    }
                } else {
                    argIndex = nextAutoIndex++;
                }
                if (argIndex >= 0 && argIndex < args.length && args[argIndex] instanceof Component) {
                    if (componentArgCounts == null) {
                        componentArgCounts = new int[args.length];
                    }
                    int count = ++componentArgCounts[argIndex];
                    if (count > MAX_SAME_COMPONENT_ARG_REPEATS) {
                        CrashHardeningMetrics.recordTranslatableTemplateBlocked(
                                "repeated_component_arg", count);
                        throw new TranslatableFormatException(
                                component,
                                "Repeated component argument %" + (argIndex + 1) + "$s (" + count + "x)"
                        );
                    }
                }
            }
            pos = end > start ? end : start + 1;
        }
    }

    public static <T> Optional<T> guardedVisitStyled(
            FormattedText part,
            FormattedText.StyledContentConsumer<T> consumer,
            Style style
    ) {
        CrashHardeningMetrics.markTranslatableActive();
        VisitState state = VISIT_STATE.get();
        if (state.depth == 0) {
            state.visits = 0;
            state.blockedInRoot = false;
        }
        if (state.depth >= MAX_TRANSLATABLE_VISIT_DEPTH || state.visits >= MAX_TRANSLATABLE_TOTAL_VISITS) {
            if (!state.blockedInRoot) {
                state.blockedInRoot = true;
                CrashHardeningMetrics.recordTranslatableVisitBlocked(state.depth, state.visits);
            }
            return Optional.empty();
        }
        state.depth++;
        state.visits++;
        try {
            return part.visit(consumer, style);
        } finally {
            state.depth--;
        }
    }

    public static <T> Optional<T> guardedVisitPlain(
            FormattedText part,
            FormattedText.ContentConsumer<T> consumer
    ) {
        CrashHardeningMetrics.markTranslatableActive();
        VisitState state = VISIT_STATE.get();
        if (state.depth == 0) {
            state.visits = 0;
            state.blockedInRoot = false;
        }
        if (state.depth >= MAX_TRANSLATABLE_VISIT_DEPTH || state.visits >= MAX_TRANSLATABLE_TOTAL_VISITS) {
            if (!state.blockedInRoot) {
                state.blockedInRoot = true;
                CrashHardeningMetrics.recordTranslatableVisitBlocked(state.depth, state.visits);
            }
            return Optional.empty();
        }
        state.depth++;
        state.visits++;
        try {
            return part.visit(consumer);
        } finally {
            state.depth--;
        }
    }

    /**
     * Guards {@code FriendlyByteBuf.readCollection} / {@code readMap} initial-capacity
     * factory calls: rejects negative counts with {@link DecoderException} and caps only
     * the pre-allocation hint to {@code readableBytes} so forged counts cannot OOM the JVM
     * while hypothetical zero-byte readers still work via normal container growth.
     */
    public static <C> C guardContainerFactory(
            String method,
            IntFunction<C> factory,
            int count,
            int readableBytes
    ) {
        CrashHardeningMetrics.markByteBufActive();
        int safeReadable = Math.max(0, readableBytes);
        if (count < 0) {
            CrashHardeningMetrics.recordByteBufInvalidLengthBlocked(method, count, safeReadable);
            throw new DecoderException("Invalid negative " + method + " length: " + count);
        }
        int safeCapacity = count;
        if (count > safeReadable) {
            safeCapacity = safeReadable;
            CrashHardeningMetrics.recordByteBufCapacityCapped(method, count, safeReadable);
        }
        return factory.apply(safeCapacity);
    }

    /**
     * Validates an array/list element count where every element is mathematically guaranteed
     * to consume at least {@code minBytesPerElement} bytes from the buffer.
     */
    public static int validateMinimumByteLength(
            String method,
            int count,
            int readableBytes,
            int minBytesPerElement
    ) {
        CrashHardeningMetrics.markByteBufActive();
        int safeReadable = Math.max(0, readableBytes);
        int maxPossible = minBytesPerElement <= 1 ? safeReadable : safeReadable / minBytesPerElement;
        if (count < 0 || count > maxPossible) {
            CrashHardeningMetrics.recordByteBufInvalidLengthBlocked(method, count, safeReadable);
            throw new DecoderException(
                    "Invalid " + method + " length " + count + " (readable bytes: " + safeReadable + ")"
            );
        }
        return count;
    }

    private static final class VisitState {
        int depth;
        int visits;
        boolean blockedInRoot;
    }
}
