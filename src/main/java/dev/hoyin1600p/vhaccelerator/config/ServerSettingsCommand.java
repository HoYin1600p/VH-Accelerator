package dev.hoyin1600p.vhaccelerator.config;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.TextComponent;

/**
 * Operator-only (OP level 4) command toggles for every common/server setting in
 * {@link ServerSettingCatalog}. Routes reads and writes through {@link ServerSettingsService}
 * so authorization, atomic saving, rollback, side effects, and audit logs match the OP-4
 * Server Settings screen identically.
 */
public final class ServerSettingsCommand {
    private ServerSettingsCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        LiteralArgumentBuilder<CommandSourceStack> server = Commands.literal("server")
                .requires(source -> source.hasPermission(4))
                .executes(context -> listSummary(context.getSource()))
                .then(Commands.literal("list")
                        .requires(source -> source.hasPermission(4))
                        .executes(context -> listSummary(context.getSource())));

        for (ServerSettingCatalog.Entry entry : ServerSettingCatalog.all()) {
            LiteralArgumentBuilder<CommandSourceStack> settingNode = Commands.literal(entry.id())
                    .requires(source -> source.hasPermission(4))
                    .executes(context -> reportSetting(context.getSource(), entry))
                    .then(Commands.literal("status")
                            .requires(source -> source.hasPermission(4))
                            .executes(context -> reportSetting(context.getSource(), entry)))
                    .then(Commands.literal("on")
                            .requires(source -> source.hasPermission(4))
                            .executes(context -> setBooleanSetting(context.getSource(), entry, true)))
                    .then(Commands.literal("off")
                            .requires(source -> source.hasPermission(4))
                            .executes(context -> setBooleanSetting(context.getSource(), entry, false)));
            server.then(settingNode);
        }
        return server;
    }

    static int listSummary(CommandSourceStack source) {
        if (!source.hasPermission(4)) {
            source.sendFailure(new TextComponent(
                    "[VH Accelerator] Operator level 4 is required to inspect server settings."));
            return 0;
        }
        ServerSettingsService.Result result = ServerSettingsService.handle(
                () -> source.hasPermission(4),
                source.getTextName(),
                Map.of(),
                new ForgeServerSettings()
        );
        if (result.status() != ServerSettingsService.Status.OK) {
            sendFailure(source, result.status());
            return 0;
        }
        int enabledCount = 0;
        int disabledCount = 0;
        List<String> nonDefaults = new ArrayList<>();
        for (ServerSettingCatalog.Entry entry : ServerSettingCatalog.all()) {
            ServerSettingsService.Row row = result.values().get(entry.key());
            if (row == null) {
                continue;
            }
            if (row.value() instanceof Boolean bool) {
                if (bool) {
                    enabledCount++;
                } else {
                    disabledCount++;
                }
            }
            if (!Objects.equals(row.value(), row.defaultValue())) {
                nonDefaults.add(entry.id() + "=" + formatValue(row.value()));
            }
        }
        String suffix = nonDefaults.isEmpty()
                ? "All values match defaults."
                : "Non-default: " + String.join(", ", nonDefaults);
        source.sendSuccess(
                new TextComponent("[VH Accelerator] Server settings (" + result.values().size()
                        + " total, " + enabledCount + " ON, " + disabledCount + " OFF). "
                        + suffix
                        + " Use /vha server <setting> [on|off|status]."),
                false
        );
        return 1;
    }

    static int reportSetting(CommandSourceStack source, ServerSettingCatalog.Entry entry) {
        if (!source.hasPermission(4)) {
            source.sendFailure(new TextComponent(
                    "[VH Accelerator] Operator level 4 is required to inspect server settings."));
            return 0;
        }
        ServerSettingsService.Result result = ServerSettingsService.handle(
                () -> source.hasPermission(4),
                source.getTextName(),
                Map.of(),
                new ForgeServerSettings()
        );
        if (result.status() != ServerSettingsService.Status.OK) {
            sendFailure(source, result.status());
            return 0;
        }
        ServerSettingsService.Row row = result.values().get(entry.key());
        if (row == null) {
            source.sendFailure(new TextComponent(
                    "[VH Accelerator] Server setting '" + entry.id() + "' is unavailable."));
            return 0;
        }
        String restart = row.restartRequired() ? " (server restart required on change)" : "";
        source.sendSuccess(
                new TextComponent("[VH Accelerator] Server setting " + entry.id() + " is "
                        + formatValue(row.value()) + " (default=" + formatValue(row.defaultValue())
                        + ")" + restart + "."),
                false
        );
        return Boolean.TRUE.equals(row.value()) ? 1 : 0;
    }

    static int setBooleanSetting(
            CommandSourceStack source,
            ServerSettingCatalog.Entry entry,
            boolean enabled
    ) {
        if (!source.hasPermission(4)) {
            source.sendFailure(new TextComponent(
                    "[VH Accelerator] Operator level 4 is required to change server settings."));
            return 0;
        }
        ForgeServerSettings store = new ForgeServerSettings();
        ServerSettingsService.Definition definition = store.definitions().get(entry.key());
        if (definition == null || !(definition.defaultValue() instanceof Boolean)) {
            source.sendFailure(new TextComponent(
                    "[VH Accelerator] Server setting '" + entry.id() + "' is not a boolean toggle."));
            return 0;
        }
        ServerSettingsService.Result result = ServerSettingsService.handle(
                () -> source.hasPermission(4),
                source.getTextName(),
                Map.of(entry.key(), enabled),
                store
        );
        if (result.status() != ServerSettingsService.Status.OK) {
            sendFailure(source, result.status());
            return 0;
        }
        String detail = result.restartKeys().contains(entry.key())
                ? "Saved. Restart the server to apply."
                : entry.restartRequired()
                        ? "Already set; saved. Restart-bound setting."
                        : "Saved and applied.";
        source.sendSuccess(
                new TextComponent("[VH Accelerator] Server setting " + entry.id() + " is "
                        + formatValue(enabled) + ". " + detail),
                false
        );
        return 1;
    }

    private static void sendFailure(CommandSourceStack source, ServerSettingsService.Status status) {
        String message = switch (status) {
            case DENIED -> "[VH Accelerator] Operator level 4 is required for server settings.";
            case UNAVAILABLE -> "[VH Accelerator] Server config is not loaded yet.";
            case INVALID -> "[VH Accelerator] Invalid server setting value.";
            case SAVE_FAILED -> "[VH Accelerator] Could not save server settings; previous values were kept.";
            case OK -> "[VH Accelerator] Server settings request failed.";
        };
        source.sendFailure(new TextComponent(message));
    }

    private static String formatValue(Object value) {
        if (value instanceof Boolean bool) {
            return bool ? "ON" : "OFF";
        }
        return String.valueOf(value);
    }
}
