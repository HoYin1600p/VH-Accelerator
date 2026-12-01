package dev.hoyin1600p.vhaccelerator.client.config;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingCatalog;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingCatalog.Setting;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingCatalog.Storage;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.TextComponent;

/**
 * Client-only command toggles for boolean settings in {@link Storage#CLIENT_TOML} (such as
 * {@code fastIpPing}). Registered only on the client command dispatcher so {@code /vha server}
 * always reaches the active server dispatcher without being shadowed.
 */
public final class ClientSettingsCommand {
    private ClientSettingsCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        LiteralArgumentBuilder<CommandSourceStack> client = Commands.literal("client")
                .executes(context -> listSummary(context.getSource()))
                .then(Commands.literal("list")
                        .executes(context -> listSummary(context.getSource())));

        for (Setting setting : booleanClientSettings()) {
            LiteralArgumentBuilder<CommandSourceStack> settingNode = Commands.literal(setting.id())
                    .executes(context -> reportSetting(context.getSource(), setting))
                    .then(Commands.literal("status")
                            .executes(context -> reportSetting(context.getSource(), setting)))
                    .then(Commands.literal("on")
                            .executes(context -> setBooleanSetting(context.getSource(), setting, true)))
                    .then(Commands.literal("off")
                            .executes(context -> setBooleanSetting(context.getSource(), setting, false)));
            client.then(settingNode);
        }
        return client;
    }

    public static List<Setting> booleanClientSettings() {
        List<Setting> result = new ArrayList<>();
        for (Setting setting : ConfigSettingCatalog.all()) {
            if (setting.storage() == Storage.CLIENT_TOML
                    && ConfigSettingStore.defaultValue(setting) instanceof Boolean) {
                result.add(setting);
            }
        }
        return List.copyOf(result);
    }

    private static int listSummary(CommandSourceStack source) {
        Map<Setting, Object> current = ConfigSettingStore.currentValues();
        int enabledCount = 0;
        int disabledCount = 0;
        List<String> nonDefaults = new ArrayList<>();
        List<Setting> settings = booleanClientSettings();
        for (Setting setting : settings) {
            Object value = current.get(setting);
            Object def = ConfigSettingStore.defaultValue(setting);
            if (Boolean.TRUE.equals(value)) {
                enabledCount++;
            } else {
                disabledCount++;
            }
            if (!Objects.equals(value, def)) {
                nonDefaults.add(setting.id() + "=" + formatValue(value));
            }
        }
        String suffix = nonDefaults.isEmpty()
                ? "All values match defaults."
                : "Non-default: " + String.join(", ", nonDefaults);
        source.sendSuccess(
                new TextComponent("[VH Accelerator] Client settings (" + settings.size()
                        + " toggles, " + enabledCount + " ON, " + disabledCount + " OFF). "
                        + suffix
                        + " Use /vha client <setting> [on|off|status]."),
                false
        );
        return 1;
    }

    private static int reportSetting(CommandSourceStack source, Setting setting) {
        Object value = ConfigSettingStore.currentValues().get(setting);
        Object def = ConfigSettingStore.defaultValue(setting);
        String restart = setting.restartRequired() ? " (client restart required on change)" : "";
        source.sendSuccess(
                new TextComponent("[VH Accelerator] Client setting " + setting.id() + " is "
                        + formatValue(value) + " (default=" + formatValue(def) + ")"
                        + restart + "."),
                false
        );
        return Boolean.TRUE.equals(value) ? 1 : 0;
    }

    private static int setBooleanSetting(CommandSourceStack source, Setting setting, boolean enabled) {
        List<Setting> restart = ConfigSettingStore.apply(Map.of(setting, enabled));
        String detail = restart.contains(setting)
                ? "Saved. Restart the client to apply."
                : setting.restartRequired()
                        ? "Already set; saved. Restart-bound setting."
                        : "Saved and applied.";
        source.sendSuccess(
                new TextComponent("[VH Accelerator] Client setting " + setting.id() + " is "
                        + formatValue(enabled) + ". " + detail),
                false
        );
        return 1;
    }

    private static String formatValue(Object value) {
        if (value instanceof Boolean bool) {
            return bool ? "ON" : "OFF";
        }
        return String.valueOf(value);
    }
}
