package dev.hoyin1600p.vhaccelerator.compat.vaulthunters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class VaultVersionTest {
    @Test
    void parsesOfficialRemasteredAndOriginalFormats() {
        VaultVersion remastered = VaultVersion.parse("1.18.2-22.0.3-remastered.7285").orElseThrow();
        assertEquals(22, remastered.major());
        assertEquals(0, remastered.minor());
        assertEquals(3, remastered.patch());
        assertEquals("remastered", remastered.flavor());
        assertEquals(7285, remastered.build());
        assertTrue(remastered.isRemastered());
        assertFalse(remastered.isOriginal());
        assertTrue(remastered.isKnownTrack());

        VaultVersion original = VaultVersion.parse("1.18.2-3.22.3.7286").orElseThrow();
        assertEquals(3, original.major());
        assertEquals(22, original.minor());
        assertEquals(3, original.patch());
        assertEquals("", original.flavor());
        assertEquals(7286, original.build());
        assertTrue(original.isOriginal());
        assertFalse(original.isRemastered());
        assertTrue(original.isKnownTrack());

        VaultVersion baseRemastered = VaultVersion.parse("1.18.2-20.0.3-remastered").orElseThrow();
        assertEquals(-1, baseRemastered.build());
        assertTrue(baseRemastered.isRemastered());

        VaultVersion v32162 = VaultVersion.parse("1.18.2-3.21.62").orElseThrow();
        assertEquals(-1, v32162.build());
        assertTrue(v32162.isOriginal());
        assertFalse(v32162.hasModifierStackIndex(false));
        assertTrue(v32162.hasModifierStackIndex(true));
        assertTrue(v32162.mayShipDeadVaults());
    }

    @Test
    void futureReleasesWithoutBuildNumbersSatisfyEarlierThresholds() {
        VaultVersion remasteredNoBuild = VaultVersion.parse("1.18.2-22.0.2-remastered").orElseThrow();
        assertTrue(remasteredNoBuild.hasCachedEventListeners());
        assertTrue(remasteredNoBuild.hasModifierStackIndex(false));
        assertTrue(remasteredNoBuild.hasEmptyItemStackEntityFix());
        assertFalse(remasteredNoBuild.hasOffThreadDisconnectFix());
        assertFalse(remasteredNoBuild.hasChallengeControllerInitFix());
        assertFalse(remasteredNoBuild.mayShipDeadVaults());

        VaultVersion originalNoBuild = VaultVersion.parse("1.18.2-3.22.2").orElseThrow();
        assertTrue(originalNoBuild.hasCachedEventListeners());
        assertTrue(originalNoBuild.hasModifierStackIndex(false));
        assertTrue(originalNoBuild.hasEmptyItemStackEntityFix());
        assertFalse(originalNoBuild.hasOffThreadDisconnectFix());
        assertFalse(originalNoBuild.hasChallengeControllerInitFix());
        assertFalse(originalNoBuild.mayShipDeadVaults());

        // Same patch without build number does not claim a build-gated fix.
        VaultVersion remastered2201NoBuild = VaultVersion.parse("1.18.2-22.0.1-remastered").orElseThrow();
        assertTrue(remastered2201NoBuild.hasCachedEventListeners());
        assertFalse(remastered2201NoBuild.hasModifierStackIndex(false));
        assertFalse(remastered2201NoBuild.hasEmptyItemStackEntityFix());

        VaultVersion remastered2203NoBuild = VaultVersion.parse("1.18.2-22.0.3-remastered").orElseThrow();
        assertFalse(remastered2203NoBuild.hasOffThreadDisconnectFix());
        assertFalse(remastered2203NoBuild.hasChallengeControllerInitFix());

        VaultVersion remastered2204NoBuild = VaultVersion.parse("1.18.2-22.0.4-remastered").orElseThrow();
        assertTrue(remastered2204NoBuild.hasOffThreadDisconnectFix());
        assertTrue(remastered2204NoBuild.hasChallengeControllerInitFix());

        VaultVersion original3224NoBuild = VaultVersion.parse("1.18.2-3.22.4").orElseThrow();
        assertTrue(original3224NoBuild.hasOffThreadDisconnectFix());
        assertTrue(original3224NoBuild.hasChallengeControllerInitFix());
    }

    @Test
    void rejectsNullBlankAndMalformedVersions() {
        assertEquals(Optional.empty(), VaultVersion.parse(null));
        assertEquals(Optional.empty(), VaultVersion.parse(""));
        assertEquals(Optional.empty(), VaultVersion.parse("   "));
        assertEquals(Optional.empty(), VaultVersion.parse("0.0NONE"));
        assertEquals(Optional.empty(), VaultVersion.parse("${file.jarVersion}"));
        assertEquals(Optional.empty(), VaultVersion.parse("1.18.2-22.0"));
        assertEquals(Optional.empty(), VaultVersion.parse("1.18.2-999999999999.0.0"));
    }

    @Test
    void unknownFlavorDoesNotClaimOfficialFixes() {
        VaultVersion custom = VaultVersion.parse("1.18.2-22.0.3-custom.9000").orElseThrow();
        assertFalse(custom.isRemastered());
        assertFalse(custom.isOriginal());
        assertFalse(custom.isKnownTrack());
        assertFalse(custom.hasCachedEventListeners());
        assertFalse(custom.hasModifierStackIndex(true));
        assertFalse(custom.hasEmptyItemStackEntityFix());
        assertFalse(custom.hasOffThreadDisconnectFix());
        assertFalse(custom.hasChallengeControllerInitFix());
        assertFalse(custom.mayShipDeadVaults());
    }
}
