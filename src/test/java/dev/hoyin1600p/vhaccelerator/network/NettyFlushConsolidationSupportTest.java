package dev.hoyin1600p.vhaccelerator.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.flush.FlushConsolidationHandler;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NettyFlushConsolidationSupportTest {
    private final EmbeddedChannel channel = new EmbeddedChannel();

    @BeforeEach
    void optIn() {
        System.setProperty(NettyFlushConsolidationSupport.OPT_IN_PROPERTY, "true");
    }

    @AfterEach
    void cleanUp() {
        System.clearProperty(NettyFlushConsolidationSupport.OPT_IN_PROPERTY);
        channel.finishAndReleaseAll();
    }

    @Test
    void isOffByDefault() {
        System.clearProperty(NettyFlushConsolidationSupport.OPT_IN_PROPERTY);
        channel.pipeline().addLast("packet_handler", new ChannelInboundHandlerAdapter());

        assertFalse(NettyFlushConsolidationSupport.install(channel.pipeline(), mod -> false));
        assertNull(channel.pipeline().get(FlushConsolidationHandler.class));
    }

    @Test
    void insertsOnceBeforePacketHandler() {
        channel.pipeline().addLast("encoder", new ChannelOutboundHandlerAdapter());
        channel.pipeline().addLast("packet_handler", new ChannelInboundHandlerAdapter());

        assertTrue(NettyFlushConsolidationSupport.install(channel.pipeline(), mod -> false));
        assertFalse(NettyFlushConsolidationSupport.install(channel.pipeline(), mod -> false));

        List<String> names = channel.pipeline().names();
        assertEquals(names.indexOf("packet_handler") - 1,
                names.indexOf(NettyFlushConsolidationSupport.HANDLER_NAME));
        assertEquals(1, names.stream().filter(NettyFlushConsolidationSupport.HANDLER_NAME::equals).count());
    }

    @Test
    void fallsBackToEncoderAsAnchor() {
        channel.pipeline().addLast("encoder", new ChannelOutboundHandlerAdapter());

        assertTrue(NettyFlushConsolidationSupport.install(channel.pipeline(), mod -> false));

        List<String> names = channel.pipeline().names();
        assertEquals(names.indexOf("encoder") - 1, names.indexOf(NettyFlushConsolidationSupport.HANDLER_NAME));
    }

    @Test
    void leavesAnExistingConsolidationHandlerAlone() {
        channel.pipeline().addLast("other_mod_flush", new FlushConsolidationHandler());
        channel.pipeline().addLast("packet_handler", new ChannelInboundHandlerAdapter());

        assertFalse(NettyFlushConsolidationSupport.install(channel.pipeline(), mod -> false));
        assertNull(channel.pipeline().get(NettyFlushConsolidationSupport.HANDLER_NAME));
    }

    @Test
    void skipsPipelinesWithoutAnAnchor() {
        assertFalse(NettyFlushConsolidationSupport.install(channel.pipeline(), mod -> false));
    }

    @Test
    void yieldsToNetworkingAndProxyMods() {
        channel.pipeline().addLast("packet_handler", new ChannelInboundHandlerAdapter());

        for (String loaded : List.of("krypton", "kryptonreforged", "pluto", "connectivity", "ambassador")) {
            assertFalse(NettyFlushConsolidationSupport.install(channel.pipeline(), loaded::equals), loaded);
        }
        assertNull(channel.pipeline().get(FlushConsolidationHandler.class));
    }
}
