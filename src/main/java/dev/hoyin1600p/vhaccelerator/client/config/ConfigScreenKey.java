package dev.hoyin1600p.vhaccelerator.client.config;

import com.mojang.blaze3d.platform.InputConstants;
import dev.hoyin1600p.vhaccelerator.client.config.ui.VaultSettingsScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.ClientRegistry;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;

/**
 * Unbound key in Controls under the mod's category that opens VH Accelerator's native Vault-styled
 * settings screen.
 *
 * <p>Wiring:
 * <ul>
 *   <li>FMLClientSetupEvent: {@code event.enqueueWork(ConfigScreenKey::register);}</li>
 *   <li>Client initialization: {@code MinecraftForge.EVENT_BUS.addListener(ConfigScreenKey::onClientTick);}</li>
 * </ul>
 */
public final class ConfigScreenKey {
    public static final KeyMapping OPEN_CONFIG = new KeyMapping(
            "key.vhaccelerator.open_config",
            KeyConflictContext.IN_GAME,
            InputConstants.UNKNOWN,
            "key.categories.vhaccelerator"
    );

    private ConfigScreenKey() {
    }

    public static void register() {
        ClientRegistry.registerKeyBinding(OPEN_CONFIG);
    }

    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        while (OPEN_CONFIG.consumeClick()) {
            open();
        }
    }

    private static void open() {
        Minecraft minecraft = Minecraft.getInstance();
        VaultSettingsScreen.open(minecraft.screen);
    }
}
