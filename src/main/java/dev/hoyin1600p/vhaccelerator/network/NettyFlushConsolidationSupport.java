/*
 * SPDX-License-Identifier: LGPL-3.0-or-later
 *
 * Follows the flush consolidation approach of Krypton Reforged (MIT), using Netty's own handler.
 */
package dev.hoyin1600p.vhaccelerator.network;

import dev.hoyin1600p.vhaccelerator.mixin.plugin.ForeignOverlapCoordinator;
import io.netty.channel.ChannelPipeline;
import io.netty.handler.flush.FlushConsolidationHandler;
import java.util.List;
import java.util.function.Predicate;

/** Opt-in Netty flush consolidation. Off by default, and yields to networking and proxy mods. */
public final class NettyFlushConsolidationSupport {
    static final String OPT_IN_PROPERTY = "vhaccelerator.nettyFlushConsolidation";
    static final String HANDLER_NAME = "vhaccelerator_flush_consolidation";
    private static final List<String> YIELD_TO = List.of("krypton", "kryptonreforged", "pluto", "connectivity", "ambassador");

    private NettyFlushConsolidationSupport() {
    }

    /** Adds the handler if opted in; returns whether this call added it. */
    public static boolean install(ChannelPipeline pipeline) {
        return install(pipeline, ForeignOverlapCoordinator::isModLoaded);
    }

    static boolean install(ChannelPipeline pipeline, Predicate<String> modLoaded) {
        if (!Boolean.getBoolean(OPT_IN_PROPERTY)
                || YIELD_TO.stream().anyMatch(modLoaded)
                || pipeline.get(FlushConsolidationHandler.class) != null) {
            return false;
        }
        String anchor = pipeline.get("packet_handler") != null ? "packet_handler"
                : pipeline.get("encoder") != null ? "encoder" : null;
        if (anchor == null) {
            return false;
        }
        // Only flush() calls are coalesced; message bytes and frame lengths pass through untouched.
        pipeline.addBefore(anchor, HANDLER_NAME, new FlushConsolidationHandler(256, true));
        return true;
    }
}
