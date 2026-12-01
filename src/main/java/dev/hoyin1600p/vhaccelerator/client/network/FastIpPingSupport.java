package dev.hoyin1600p.vhaccelerator.client.network;

import com.google.common.net.InetAddresses;
import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.client.VHAcceleratorClientConfig;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.Optional;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import net.minecraft.client.multiplayer.resolver.ResolvedServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddressResolver;
import net.minecraft.client.multiplayer.resolver.ServerRedirectHandler;

/**
 * Eliminates blocking reverse-DNS PTR lookups and pointless DNS SRV queries for
 * numeric IPv4/IPv6 server addresses, and scales the multiplayer server-list
 * pinger pool so offline servers cannot stall the rest of the list.
 */
public final class FastIpPingSupport {
    public static final int PINGER_MAX_THREADS = 32;
    public static final long PINGER_KEEP_ALIVE_SECONDS = 30L;

    private static final AtomicLong LITERAL_IP_RESOLUTIONS = new AtomicLong();
    private static final AtomicLong SKIPPED_SRV_LOOKUPS = new AtomicLong();
    private static final AtomicBoolean LOGGED_RESOLVER_INSTALLED = new AtomicBoolean();
    private static final AtomicBoolean LOGGED_FIRST_LITERAL_HIT = new AtomicBoolean();
    private static final AtomicBoolean PINGER_POOL_UPGRADED = new AtomicBoolean();

    private FastIpPingSupport() {
    }

    public static boolean isEnabled() {
        return !VHAcceleratorConfig.compareModeEnabled()
                && VHAcceleratorClientConfig.optimizationsEnabled()
                && VHAcceleratorClientConfig.launchValue(
                        VHAcceleratorClientConfig.VALUES.fastIpPing,
                        true
                );
    }

    /**
     * Returns {@code true} only for pure IPv4/IPv6 numeric literals (no DNS name,
     * no scoped IPv6 {@code %zone} suffix). Never touches the OS resolver.
     */
    public static boolean isIpLiteral(String host) {
        return host != null
                && !host.isEmpty()
                && host.indexOf('%') < 0
                && InetAddresses.isInetAddress(host);
    }

    /**
     * Parses a numeric IP literal purely in Java and pre-populates its
     * {@code holder.hostName} with the canonical IP string so subsequent
     * {@link InetAddress#getHostName()} and {@link InetSocketAddress#getHostName()}
     * calls return immediately without triggering a reverse DNS PTR query.
     *
     * @return a pre-named {@link InetAddress}, or {@code null} if {@code host} is not a literal IP
     */
    public static InetAddress resolveLiteralIp(String host) {
        if (!isIpLiteral(host)) {
            return null;
        }
        try {
            InetAddress parsed = InetAddresses.forString(host);
            return InetAddress.getByAddress(parsed.getHostAddress(), parsed.getAddress());
        } catch (IllegalArgumentException | UnknownHostException ignored) {
            return null;
        }
    }

    public static ServerAddressResolver wrapResolver(ServerAddressResolver delegate) {
        return wrapResolver(delegate, FastIpPingSupport::isEnabled);
    }

    static ServerAddressResolver wrapResolver(
            ServerAddressResolver delegate,
            BooleanSupplier enabledSupplier
    ) {
        if (delegate == null) {
            return null;
        }
        if (LOGGED_RESOLVER_INSTALLED.compareAndSet(false, true)) {
            VHAccelerator.LOGGER.info(
                    "[VHA][FastIpPing] Installed numeric-IP resolver and SRV-skip wrapper on ServerNameResolver"
            );
        }
        return address -> {
            if (address != null && enabledSupplier.getAsBoolean()) {
                InetAddress patched = resolveLiteralIp(address.getHost());
                if (patched != null) {
                    long count = LITERAL_IP_RESOLUTIONS.incrementAndGet();
                    if (LOGGED_FIRST_LITERAL_HIT.compareAndSet(false, true)) {
                        VHAccelerator.LOGGER.info(
                                "[VHA][FastIpPing] Resolved numeric IP without reverse DNS (first hit; total={})",
                                count
                        );
                    } else if (VHAcceleratorConfig.debugDiagnosticsEnabled()) {
                        VHAccelerator.LOGGER.debug(
                                "[VHA][FastIpPing] Resolved numeric IP without reverse DNS (total={})",
                                count
                        );
                    }
                    return Optional.of(ResolvedServerAddress.from(
                            new InetSocketAddress(patched, address.getPort())
                    ));
                }
            }
            return delegate.resolve(address);
        };
    }

    public static ServerRedirectHandler wrapRedirectHandler(ServerRedirectHandler delegate) {
        return wrapRedirectHandler(delegate, FastIpPingSupport::isEnabled);
    }

    static ServerRedirectHandler wrapRedirectHandler(
            ServerRedirectHandler delegate,
            BooleanSupplier enabledSupplier
    ) {
        if (delegate == null) {
            return null;
        }
        return address -> {
            if (address != null && enabledSupplier.getAsBoolean() && isIpLiteral(address.getHost())) {
                SKIPPED_SRV_LOOKUPS.incrementAndGet();
                return Optional.empty();
            }
            return delegate.lookupRedirect(address);
        };
    }

    /**
     * Replaces vanilla's fixed 5-thread {@code ScheduledThreadPoolExecutor} with a
     * lazily grown, idle-expiring pool (0 threads at idle, up to 32 concurrent pings,
     * unbounded overflow queue so large server lists never reject tasks).
     */
    public static ThreadPoolExecutor createScalingPingerPool(ThreadFactory factory) {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                PINGER_MAX_THREADS,
                PINGER_MAX_THREADS,
                PINGER_KEEP_ALIVE_SECONDS,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(),
                factory
        );
        pool.allowCoreThreadTimeOut(true);
        if (PINGER_POOL_UPGRADED.compareAndSet(false, true)) {
            VHAccelerator.LOGGER.info(
                    "[VHA][FastIpPing] Upgraded multiplayer server pinger pool to {} idle-expiring workers ({}s keep-alive)",
                    PINGER_MAX_THREADS,
                    PINGER_KEEP_ALIVE_SECONDS
            );
        }
        return pool;
    }

    public static long literalIpResolutions() {
        return LITERAL_IP_RESOLUTIONS.get();
    }

    public static long skippedSrvLookups() {
        return SKIPPED_SRV_LOOKUPS.get();
    }

    public static boolean pingerPoolUpgraded() {
        return PINGER_POOL_UPGRADED.get();
    }

    static void resetMetricsForTest() {
        LITERAL_IP_RESOLUTIONS.set(0L);
        SKIPPED_SRV_LOOKUPS.set(0L);
        LOGGED_RESOLVER_INSTALLED.set(false);
        LOGGED_FIRST_LITERAL_HIT.set(false);
        PINGER_POOL_UPGRADED.set(false);
    }
}
