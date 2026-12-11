package dev.hoyin1600p.vhaccelerator.client.config.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class VaultUiThemeTest {
    @Test
    void drawWithOwnColoursRunsDirectlyWhenVaultHookIsAbsent() {
        assertFalse(VaultUiTheme.hasDrawWithOwnColoursHook(),
                "Vault 3.22 GuiStyleColours should not be on the unit-test classpath");

        AtomicInteger runs = new AtomicInteger();
        VaultUiTheme.drawWithOwnColours(runs::incrementAndGet);
        assertEquals(1, runs.get());
    }

    @Test
    void currentPaletteFallsBackToDarkWhenVaultIsAbsent() {
        assertEquals(VaultUiTheme.FALLBACK_DARK, VaultUiTheme.currentPalette());
    }

    @Test
    void resolveHooksWithEmptyClassLoaderFallsBackCleanly() {
        ClassLoader emptyLoader = new ClassLoader(null) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                throw new ClassNotFoundException(name);
            }
        };
        VaultUiTheme.Hooks hooks = VaultUiTheme.resolveHooks(emptyLoader);
        assertNull(hooks.drawWithOwnColours());
        assertEquals(VaultUiTheme.FALLBACK_DARK, hooks.readCurrentPalette());
    }

    @Test
    void lightAndDarkPalettesProduceDistinctAccessibleColours() {
        VaultUiTheme.Palette light = VaultUiTheme.VANILLA_LIGHT;
        VaultUiTheme.Palette dark = VaultUiTheme.FALLBACK_DARK;

        assertTrue(light.light());
        assertFalse(dark.light());
        assertNotEquals(light.labelRgb(), dark.labelRgb());
        assertNotEquals(light.panelArgb(), dark.panelArgb());
        assertEquals(0xFF000000, light.panelArgb() & 0xFF000000);
        assertEquals(0xFF000000, dark.panelArgb() & 0xFF000000);
        assertEquals(0xFF000000, VaultUiTheme.opaque(0x123456) & 0xFF000000);
        assertEquals(0xFF123456, VaultUiTheme.opaque(0x123456));
        assertEquals(0xFF000000, VaultUiTheme.blend(0x000000, 0xFFFFFF, 0.0f));
        assertEquals(0xFFFFFFFF, VaultUiTheme.blend(0x000000, 0xFFFFFF, 1.0f));
    }
}
