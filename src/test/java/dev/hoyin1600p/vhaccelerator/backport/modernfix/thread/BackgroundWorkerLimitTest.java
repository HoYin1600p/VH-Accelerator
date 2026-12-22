package dev.hoyin1600p.vhaccelerator.backport.modernfix.thread;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BackgroundWorkerLimitTest {
    private static final String PROPERTY = "max.bg.threads";
    private static final String OPT_IN_PROPERTY = "vhaccelerator.limitBackgroundWorkers";

    private String previousLimit;
    private String previousOptIn;

    @BeforeEach
    void clearProperties() {
        previousLimit = System.clearProperty(PROPERTY);
        previousOptIn = System.clearProperty(OPT_IN_PROPERTY);
    }

    @AfterEach
    void restoreProperties() {
        restore(PROPERTY, previousLimit);
        restore(OPT_IN_PROPERTY, previousOptIn);
    }

    @Test
    void reservesThreeProcessors() {
        assertEquals(29, BackgroundWorkerLimit.recommendedWorkerCount(32));
        assertEquals(13, BackgroundWorkerLimit.recommendedWorkerCount(16));
        assertEquals(5, BackgroundWorkerLimit.recommendedWorkerCount(8));
    }

    @Test
    void alwaysLeavesAtLeastOneBackgroundWorker() {
        assertEquals(1, BackgroundWorkerLimit.recommendedWorkerCount(4));
        assertEquals(1, BackgroundWorkerLimit.recommendedWorkerCount(3));
        assertEquals(1, BackgroundWorkerLimit.recommendedWorkerCount(1));
        assertEquals(1, BackgroundWorkerLimit.recommendedWorkerCount(0));
    }

    @Test
    void doesNothingUnlessRequested() {
        assertEquals(BackgroundWorkerLimit.Result.NOT_REQUESTED, BackgroundWorkerLimit.configure());
        assertNull(System.getProperty(PROPERTY));
    }

    @Test
    void appliesTheLimitWhenRequested() {
        System.setProperty(OPT_IN_PROPERTY, "true");

        assertEquals(BackgroundWorkerLimit.Result.CONFIGURED, BackgroundWorkerLimit.configure());
        assertEquals(
                Integer.toString(BackgroundWorkerLimit.recommendedWorkerCount(
                        Runtime.getRuntime().availableProcessors())),
                System.getProperty(PROPERTY));
    }

    @Test
    void keepsAnExplicitUserValue() {
        System.setProperty(OPT_IN_PROPERTY, "true");
        System.setProperty(PROPERTY, "2");

        assertEquals(BackgroundWorkerLimit.Result.USER_VALUE_RETAINED, BackgroundWorkerLimit.configure());
        assertEquals("2", System.getProperty(PROPERTY));
    }

    private static void restore(String name, String value) {
        if (value == null) {
            System.clearProperty(name);
        } else {
            System.setProperty(name, value);
        }
    }
}
