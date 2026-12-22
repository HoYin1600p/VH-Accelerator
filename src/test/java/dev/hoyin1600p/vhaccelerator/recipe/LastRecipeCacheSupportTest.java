package dev.hoyin1600p.vhaccelerator.recipe;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LastRecipeCacheSupportTest {
    private final Object manager = new Object();
    private final Object type = new Object();
    private final Object container = new Object();
    private final Object recipe = new Object();

    @BeforeEach
    void clearCache() {
        LastRecipeCacheSupport.clear();
    }

    @Test
    void returnsRememberedRecipeOnlyForSameManagerTypeAndContainer() {
        assertNull(LastRecipeCacheSupport.candidate(manager, type, container));

        LastRecipeCacheSupport.remember(manager, type, container, recipe);

        assertSame(recipe, LastRecipeCacheSupport.candidate(manager, type, container));
        assertNull(LastRecipeCacheSupport.candidate(new Object(), type, container));
        assertNull(LastRecipeCacheSupport.candidate(manager, new Object(), container));
        assertNull(LastRecipeCacheSupport.candidate(manager, type, new Object()));
    }

    @Test
    void invalidatingOneManagerLeavesTheOtherIntact() {
        Object client = new Object();
        Object clientContainer = new Object();
        LastRecipeCacheSupport.remember(manager, type, container, recipe);
        LastRecipeCacheSupport.remember(client, type, clientContainer, recipe);
        long serverEpoch = IndexedRecipeTable.epochFor(manager);
        long clientEpoch = IndexedRecipeTable.epochFor(client);

        IndexedRecipeTable.invalidateManager(client);

        assertNotEquals(clientEpoch, IndexedRecipeTable.epochFor(client));
        assertTrue(serverEpoch == IndexedRecipeTable.epochFor(manager));
        assertSame(recipe, LastRecipeCacheSupport.candidate(manager, type, container));
        assertNull(LastRecipeCacheSupport.candidate(client, type, clientContainer));
    }

    @Test
    void sharedTagEpochInvalidatesEveryManager() {
        LastRecipeCacheSupport.remember(manager, type, container, recipe);

        RecipeIndexEpoch.invalidate();

        assertNull(LastRecipeCacheSupport.candidate(manager, type, container));
    }

    @Test
    void stayBounded() {
        List<Object> containers = new ArrayList<>();
        for (int i = 0; i < LastRecipeCacheSupport.MAX_ENTRIES * 3; i++) {
            Object next = new Object();
            containers.add(next);
            LastRecipeCacheSupport.remember(manager, type, next, recipe);
            assertTrue(LastRecipeCacheSupport.size() <= LastRecipeCacheSupport.MAX_ENTRIES);
        }
    }
}
