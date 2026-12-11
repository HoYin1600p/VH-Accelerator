package dev.hoyin1600p.vhaccelerator.client.compat.jei;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class JeiSearchThreadSafetyTest {
    @Test
    void disablesBothOffThreadJeiSearchOptionsWhenVaultHuntersIsLoaded() {
        assertFalse(JeiSearchThreadSafety.offThreadSearchAllowed(true));
        assertFalse(JeiSearchThreadSafety.asyncSearchIndexEffective(true, true));
        assertFalse(JeiSearchThreadSafety.asyncSearchIndexEffective(false, true));
        assertFalse(JeiSearchThreadSafety.parallelSearchPrefixesEffective(true, true));
        assertFalse(JeiSearchThreadSafety.parallelSearchPrefixesEffective(false, true));
    }

    @Test
    void respectsConfiguredFlagsWhenVaultHuntersIsAbsent() {
        assertTrue(JeiSearchThreadSafety.offThreadSearchAllowed(false));
        assertTrue(JeiSearchThreadSafety.asyncSearchIndexEffective(true, false));
        assertFalse(JeiSearchThreadSafety.asyncSearchIndexEffective(false, false));
        assertTrue(JeiSearchThreadSafety.parallelSearchPrefixesEffective(true, false));
        assertFalse(JeiSearchThreadSafety.parallelSearchPrefixesEffective(false, false));
    }
}
