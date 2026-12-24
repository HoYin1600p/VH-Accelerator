package dev.hoyin1600p.vhaccelerator.logging;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.Filter;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.appender.AbstractOutputStreamAppender;
import org.apache.logging.log4j.core.appender.AsyncAppender;
import org.apache.logging.log4j.core.appender.FileAppender;
import org.apache.logging.log4j.core.appender.RandomAccessFileAppender;
import org.apache.logging.log4j.core.appender.RollingFileAppender;
import org.apache.logging.log4j.core.appender.RollingRandomAccessFileAppender;
import org.apache.logging.log4j.core.config.AppenderControl;
import org.apache.logging.log4j.core.config.AppenderRef;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;

/**
 * Opt-in: puts stock Log4j2 file appenders behind Log4j2's own {@link AsyncAppender}.
 * When the queue is full, DEBUG/TRACE events are dropped and INFO and above are written synchronously.
 */
public final class AsyncLogWrapper {
    static final String OPT_IN_PROPERTY = "vhaccelerator.asyncLogWrapper";
    static final String ASYNC_PREFIX = "VHAAsync-";
    private static final String OVERFLOW_PREFIX = "VHAAsyncOverflow-";
    private static final int QUEUE_CAPACITY = 4096;
    private static final long DRAIN_TIMEOUT_MILLIS = 5000L;
    private static final Logger LOGGER = LogManager.getLogger("VH Accelerator");
    private static final List<Wrapped> WRAPPED = new ArrayList<>();
    private static boolean shutdownHookRegistered;

    private AsyncLogWrapper() {
    }

    public static boolean enabled() {
        return Boolean.getBoolean(OPT_IN_PROPERTY);
    }

    /** Wraps the live file appenders if opted in; returns whether anything was wrapped. */
    public static synchronized boolean install() {
        if (!enabled()) {
            return false;
        }
        try {
            if (!(LogManager.getContext(false) instanceof LoggerContext context)) {
                return false;
            }
            int wrapped = install(context.getConfiguration());
            if (wrapped == 0) {
                return false;
            }
            if (!shutdownHookRegistered) {
                Runtime.getRuntime().addShutdownHook(new Thread(AsyncLogWrapper::flushNow, "VHA async log flush"));
                shutdownHookRegistered = true;
            }
            LOGGER.info("Asynchronous writing enabled for {} log file appender(s)", wrapped);
            return true;
        } catch (RuntimeException | LinkageError failure) {
            flushNow();
            LOGGER.warn("Could not enable asynchronous log writing; logging stays synchronous", failure);
            return false;
        }
    }

    static synchronized int install(Configuration configuration) {
        if (!WRAPPED.isEmpty()) {
            return 0;
        }
        Set<LoggerConfig> loggers = new LinkedHashSet<>(configuration.getLoggers().values());
        loggers.add(configuration.getRootLogger());
        for (Appender appender : new ArrayList<>(configuration.getAppenders().values())) {
            if (!isStockFileAppender(appender)) {
                continue;
            }
            // Only refs declared by the configuration expose the level and filter that must be preserved.
            List<Binding> bindings = new ArrayList<>();
            for (LoggerConfig logger : loggers) {
                if (!logger.getAppenders().containsKey(appender.getName())) {
                    continue;
                }
                for (AppenderRef ref : logger.getAppenderRefs()) {
                    if (appender.getName().equals(ref.getRef())) {
                        bindings.add(new Binding(logger, ref.getLevel(), ref.getFilter()));
                        break;
                    }
                }
            }
            if (!bindings.isEmpty()) {
                wrap(configuration, (AbstractOutputStreamAppender<?>) appender, bindings);
            }
        }
        return WRAPPED.size();
    }

    /**
     * Crash and shutdown hook: restores synchronous appenders, drains the queues and flushes the files.
     * Safe to call repeatedly, or when nothing was installed.
     */
    public static synchronized void flushNow() {
        for (Wrapped wrapped : WRAPPED) {
            try {
                wrapped.restore();
            } catch (RuntimeException | LinkageError failure) {
                LOGGER.warn("Could not flush asynchronous log appender {}", wrapped.delegate().getName(), failure);
            }
        }
        WRAPPED.clear();
    }

    private static boolean isStockFileAppender(Appender appender) {
        return appender instanceof FileAppender
                || appender instanceof RollingFileAppender
                || appender instanceof RandomAccessFileAppender
                || appender instanceof RollingRandomAccessFileAppender;
    }

    private static void wrap(
            Configuration configuration,
            AbstractOutputStreamAppender<?> delegate,
            List<Binding> bindings
    ) {
        OverflowAppender overflow = new OverflowAppender(OVERFLOW_PREFIX + delegate.getName(), delegate);
        overflow.start();
        configuration.addAppender(overflow);

        var builder = AsyncAppender.newBuilder();
        builder.setName(ASYNC_PREFIX + delegate.getName());
        builder.setConfiguration(configuration);
        builder.setAppenderRefs(new AppenderRef[] {
                AppenderRef.createAppenderRef(delegate.getName(), null, null)
        });
        builder.setErrorRef(overflow.getName());
        builder.setBufferSize(QUEUE_CAPACITY);
        builder.setBlocking(false);
        builder.setIncludeLocation(false);
        builder.setShutdownTimeout(DRAIN_TIMEOUT_MILLIS);
        AsyncAppender async = builder.build();
        async.start();
        configuration.addAppender(async);

        WRAPPED.add(new Wrapped(delegate, async, bindings));
        for (Binding binding : bindings) {
            binding.swap(async, delegate.getName());
        }
    }

    private record Binding(LoggerConfig logger, Level level, Filter filter) {
        /** Attaches before detaching, so a concurrent event may be duplicated but never lost. */
        void swap(Appender attach, String detach) {
            logger.addAppender(attach, level, filter);
            logger.removeAppender(detach);
            if (filter != null) {
                filter.start(); // removeAppender stops the filter that the new reference shares
            }
        }
    }

    private record Wrapped(AbstractOutputStreamAppender<?> delegate, AsyncAppender async, List<Binding> bindings) {
        void restore() {
            for (Binding binding : bindings) {
                binding.swap(delegate, async.getName());
            }
            async.stop();
            if (delegate.isStarted()) {
                delegate.getManager().flush();
            }
        }
    }

    private static final class OverflowAppender extends AbstractAppender {
        private final AppenderControl delegate;

        OverflowAppender(String name, Appender delegate) {
            super(name, null, null, true, Property.EMPTY_ARRAY);
            this.delegate = new AppenderControl(delegate, null, null);
        }

        @Override
        public void append(LogEvent event) {
            if (event.getLevel().isMoreSpecificThan(Level.INFO)) {
                delegate.callAppender(event);
            }
        }
    }
}
