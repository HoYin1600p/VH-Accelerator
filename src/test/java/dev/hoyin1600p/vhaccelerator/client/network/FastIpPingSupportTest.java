package dev.hoyin1600p.vhaccelerator.client.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.multiplayer.resolver.ResolvedServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddressResolver;
import net.minecraft.client.multiplayer.resolver.ServerRedirectHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class FastIpPingSupportTest {
    @BeforeEach
    void resetMetrics() {
        FastIpPingSupport.resetMetricsForTest();
    }

    @Test
    void detectsOnlyPureNumericIpLiterals() {
        assertTrue(FastIpPingSupport.isIpLiteral("127.0.0.1"));
        assertTrue(FastIpPingSupport.isIpLiteral("192.168.1.50"));
        assertTrue(FastIpPingSupport.isIpLiteral("::1"));
        assertTrue(FastIpPingSupport.isIpLiteral("2001:db8::1"));

        assertFalse(FastIpPingSupport.isIpLiteral(null));
        assertFalse(FastIpPingSupport.isIpLiteral(""));
        assertFalse(FastIpPingSupport.isIpLiteral("localhost"));
        assertFalse(FastIpPingSupport.isIpLiteral("play.example.com"));
        assertFalse(FastIpPingSupport.isIpLiteral("fe80::1%eth0"));
    }

    @Test
    void resolveLiteralIpPrepopulatesHostNameWithoutReverseDns() {
        InetAddress ipv4 = FastIpPingSupport.resolveLiteralIp("198.51.100.42");
        assertNotNull(ipv4);
        assertEquals("198.51.100.42", ipv4.getHostAddress());
        assertEquals("198.51.100.42", ipv4.getHostName());

        InetAddress ipv6 = FastIpPingSupport.resolveLiteralIp("2001:db8::1");
        assertNotNull(ipv6);
        assertEquals(ipv6.getHostAddress(), ipv6.getHostName());

        assertNull(FastIpPingSupport.resolveLiteralIp("play.example.com"));
    }

    @Test
    void wrappedResolverBypassesDelegateForLiteralIpsAndDelegatesHostnames() {
        AtomicInteger delegateCalls = new AtomicInteger();
        ServerAddressResolver delegate = address -> {
            delegateCalls.incrementAndGet();
            return Optional.empty();
        };

        ServerAddressResolver wrapped = FastIpPingSupport.wrapResolver(delegate, () -> true);
        Optional<ResolvedServerAddress> resolved = wrapped.resolve(new ServerAddress("192.0.2.15", 25570));
        assertTrue(resolved.isPresent());
        assertEquals("192.0.2.15", resolved.get().getHostIp());
        assertEquals("192.0.2.15", resolved.get().getHostName());
        assertEquals(25570, resolved.get().getPort());
        InetSocketAddress socketAddress = resolved.get().asInetSocketAddress();
        assertEquals("192.0.2.15", socketAddress.getHostName());
        assertEquals(0, delegateCalls.get());
        assertEquals(1L, FastIpPingSupport.literalIpResolutions());

        // Hostname falls through to delegate untouched.
        assertTrue(wrapped.resolve(new ServerAddress("play.example.com", 25565)).isEmpty());
        assertEquals(1, delegateCalls.get());
        assertEquals(1L, FastIpPingSupport.literalIpResolutions());

        // Disabled flag delegates even numeric IPs.
        ServerAddressResolver disabled = FastIpPingSupport.wrapResolver(delegate, () -> false);
        assertTrue(disabled.resolve(new ServerAddress("192.0.2.15", 25565)).isEmpty());
        assertEquals(2, delegateCalls.get());
    }

    @Test
    void wrappedRedirectHandlerSkipsSrvLookupForLiteralIps() {
        AtomicInteger delegateCalls = new AtomicInteger();
        ServerRedirectHandler delegate = address -> {
            delegateCalls.incrementAndGet();
            return Optional.of(new ServerAddress("target.example.com", 25566));
        };

        ServerRedirectHandler wrapped = FastIpPingSupport.wrapRedirectHandler(delegate, () -> true);
        assertTrue(wrapped.lookupRedirect(new ServerAddress("198.51.100.7", 25565)).isEmpty());
        assertEquals(0, delegateCalls.get());
        assertEquals(1L, FastIpPingSupport.skippedSrvLookups());

        assertTrue(wrapped.lookupRedirect(new ServerAddress("play.example.com", 25565)).isPresent());
        assertEquals(1, delegateCalls.get());

        ServerRedirectHandler disabled = FastIpPingSupport.wrapRedirectHandler(delegate, () -> false);
        assertTrue(disabled.lookupRedirect(new ServerAddress("198.51.100.7", 25565)).isPresent());
        assertEquals(2, delegateCalls.get());
    }

    @Test
    void scalingPingerPoolRunsMoreThanFiveConcurrentTasksAndExpiresIdleThreads() throws Exception {
        ThreadPoolExecutor pool = FastIpPingSupport.createScalingPingerPool(r -> {
            Thread t = new Thread(r, "test-pinger");
            t.setDaemon(true);
            return t;
        });
        try {
            assertTrue(FastIpPingSupport.pingerPoolUpgraded());
            assertTrue(pool.allowsCoreThreadTimeOut());
            assertEquals(FastIpPingSupport.PINGER_MAX_THREADS, pool.getCorePoolSize());
            assertEquals(FastIpPingSupport.PINGER_MAX_THREADS, pool.getMaximumPoolSize());
            assertEquals(FastIpPingSupport.PINGER_KEEP_ALIVE_SECONDS, pool.getKeepAliveTime(TimeUnit.SECONDS));

            // Vanilla's 5-thread pool would deadlock a 10-party barrier; our 32-worker pool passes immediately.
            CountDownLatch allStarted = new CountDownLatch(10);
            CountDownLatch release = new CountDownLatch(1);
            for (int i = 0; i < 10; i++) {
                pool.execute(() -> {
                    allStarted.countDown();
                    try {
                        release.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            assertTrue(allStarted.await(5, TimeUnit.SECONDS), "Expected 10 concurrent ping workers");
            release.countDown();
        } finally {
            pool.shutdownNow();
        }
    }
}
