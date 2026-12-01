package dev.hoyin1600p.vhaccelerator.bugfix;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TickCrashGuardSupportTest {

    @BeforeEach
    void setUp() {
        TickCrashGuardSupport.reset();
    }

    @Test
    void classifiesRecoverableVsFatalThrowables() {
        assertTrue(TickCrashGuardSupport.isRecoverable(new NullPointerException("npe")));
        assertTrue(TickCrashGuardSupport.isRecoverable(new IllegalStateException("bad state")));
        assertTrue(TickCrashGuardSupport.isRecoverable(new ArrayIndexOutOfBoundsException(5)));
        assertTrue(TickCrashGuardSupport.isRecoverable(new AssertionError("mod assert")));

        assertFalse(TickCrashGuardSupport.isRecoverable(new OutOfMemoryError("oom")));
        assertFalse(TickCrashGuardSupport.isRecoverable(new StackOverflowError("so")));
        assertFalse(TickCrashGuardSupport.isRecoverable(new ThreadDeath()));
        assertFalse(TickCrashGuardSupport.isRecoverable(new NoClassDefFoundError("missing")));
        assertFalse(TickCrashGuardSupport.isRecoverable(new IncompatibleClassChangeError("abi")));
    }

    @Test
    void blockEntityGuardRethrowsFatalErrorsAndAllowsHealthyTicks() {
        assertFalse(TickCrashGuardSupport.runGuardedBlockEntityTick(
                (level, pos, state, be) -> { },
                null,
                null,
                null,
                null
        ));

        assertThrows(OutOfMemoryError.class, () -> TickCrashGuardSupport.runGuardedBlockEntityTick(
                (level, pos, state, be) -> {
                    throw new OutOfMemoryError("fatal");
                },
                null,
                null,
                null,
                null
        ));
    }
}
