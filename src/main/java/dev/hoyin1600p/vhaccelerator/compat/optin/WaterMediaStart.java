package dev.hoyin1600p.vhaccelerator.compat.optin;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Runs WaterMedia's {@code start()}, on a background thread when opted in. */
public final class WaterMediaStart {
    static final String THREAD_NAME = "VHA WaterMedia init";

    private WaterMediaStart() {
    }

    public static void run(Object waterMedia) {
        if (!ThirdPartyPerfFlags.deferWaterMediaStart()) {
            start(waterMedia);
            return;
        }
        Thread thread = new Thread(() -> {
            try {
                start(waterMedia);
            } catch (Throwable failure) {
                VHAccelerator.LOGGER.error("Deferred WaterMedia start failed", failure);
            }
        }, THREAD_NAME);
        thread.setDaemon(true);
        thread.start();
    }

    private static void start(Object waterMedia) {
        try {
            Method method = waterMedia.getClass().getMethod("start");
            method.invoke(waterMedia);
        } catch (InvocationTargetException failure) {
            WaterMediaStart.<RuntimeException>rethrow(failure.getCause());
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not call WaterMedia start()", failure);
        }
    }

    /** Lets WaterMedia's own exception reach its caller unchanged. */
    @SuppressWarnings("unchecked")
    private static <E extends Throwable> void rethrow(Throwable failure) throws E {
        throw (E) failure;
    }
}
