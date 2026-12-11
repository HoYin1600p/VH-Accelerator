package dev.hoyin1600p.vhaccelerator.client.config.ui;

import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.client.update.UpdateNotice;
import dev.hoyin1600p.vhaccelerator.client.update.UpdateNoticeService;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.fml.ModList;

/**
 * Registers a native "VH Accelerator" button inside Vault Hunters' Options screen
 * ({@code OptionsCatalogue.register}, available in {@code the_vault 3.22.2+}).
 *
 * <p>Uses pure reflection with exact constructor resolution and a single stored {@link Consumer}
 * instance so {@code CopyOnWriteArrayList.addIfAbsent} prevents duplicates, while creating a fresh
 * {@code ButtonEntry} on each {@code clientEntries()} call. Fails soft silently on Vault builds
 * older than 3.22.2 or when Vault Hunters is not installed.</p>
 */
public final class VaultOptionsIntegration {
    private static final String VAULT_MOD_ID = "the_vault";
    private static final String OPTIONS_CATALOGUE_CLASS =
            "iskallia.vault.client.gui.screen.options.entry.OptionsCatalogue";
    private static final String BUTTON_ENTRY_CLASS =
            "iskallia.vault.client.gui.screen.options.entry.ButtonEntry";
    private static final String MENU_TAB_CLASS =
            "iskallia.vault.client.gui.screen.options.MenuTab";
    private static final String OPTIONS_MENU_TAB_CLASS =
            "iskallia.vault.client.gui.screen.options.OptionsMenuTab";

    // Fixed English strings intentionally match Vault Hunters' own OptionsCatalogue entries.
    private static final String ENTRY_ID = "vhaccelerator_settings";
    private static final String SECTION_NAME = "Optimization Mods";
    private static final String ENTRY_LABEL = "VH Accelerator";
    private static final String ENTRY_DESCRIPTION =
            "Open VH Accelerator's settings screen to configure launch, vault generation, compatibility, and server options.";
    private static final String BUTTON_LABEL = "Settings...";

    private static final AtomicBoolean ATTEMPTED = new AtomicBoolean();
    private static volatile Consumer<List<Object>> registeredConsumer;

    private VaultOptionsIntegration() {
    }

    /** Safe to call during {@code FMLClientSetupEvent}; no-ops when Vault 3.22.2+ is unavailable. */
    public static void registerIfAvailable() {
        if (!ATTEMPTED.compareAndSet(false, true)) {
            return;
        }
        if (!ModList.get().isLoaded(VAULT_MOD_ID)) {
            return;
        }
        boolean ok = registerWithClassLoader(VaultOptionsIntegration.class.getClassLoader(), () -> {
            Minecraft minecraft = Minecraft.getInstance();
            Screen parent = minecraft.screen;
            minecraft.tell(() -> VaultSettingsScreen.open(parent));
        });
        if (ok) {
            VHAccelerator.LOGGER.info("Registered VH Accelerator settings button in Vault Hunters Options (3.22.2+)");
        }
    }

    /** Testable core registration routine taking an explicit {@link ClassLoader} and click action. */
    static boolean registerWithClassLoader(ClassLoader loader, Runnable onOpenClick) {
        return registerWithClassLoader(loader, onOpenClick, UpdateNoticeService::currentNotice);
    }

    /** Testable core registration routine with injectable update-notice supplier. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static boolean registerWithClassLoader(
            ClassLoader loader,
            Runnable onOpenClick,
            Supplier<UpdateNotice> noticeSupplier
    ) {
        try {
            Class<?> catalogueClass = Class.forName(OPTIONS_CATALOGUE_CLASS, false, loader);
            Method registerMethod = catalogueClass.getMethod("register", Consumer.class);

            Class<?> menuTabClass = Class.forName(MENU_TAB_CLASS, false, loader);
            Class<?> optionsMenuTabClass = Class.forName(OPTIONS_MENU_TAB_CLASS, false, loader);
            Object vaultTab = Enum.valueOf((Class<? extends Enum>) optionsMenuTabClass, "VAULT");

            Class<?> buttonEntryClass = Class.forName(BUTTON_ENTRY_CLASS, false, loader);
            Constructor<?> buttonCtor = buttonEntryClass.getConstructor(
                    String.class,
                    menuTabClass,
                    String.class,
                    String.class,
                    String.class,
                    String.class,
                    Runnable.class,
                    Supplier.class
            );

            Supplier<String> alwaysEnabled = () -> null;
            Consumer<List<Object>> consumer = registeredConsumer;
            if (consumer == null) {
                consumer = entries -> {
                    try {
                        UpdateNotice notice = noticeSupplier != null ? noticeSupplier.get() : null;
                        Object entry = buttonCtor.newInstance(
                                ENTRY_ID,
                                vaultTab,
                                SECTION_NAME,
                                formatEntryLabel(notice),
                                formatEntryDescription(notice),
                                BUTTON_LABEL,
                                onOpenClick,
                                alwaysEnabled
                        );
                        entries.add(entry);
                    } catch (Throwable failure) {
                        VHAccelerator.LOGGER.debug("Could not construct Vault Options ButtonEntry for VHA", failure);
                    }
                };
                registeredConsumer = consumer;
            }
            registerMethod.invoke(null, consumer);
            return true;
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalArgumentException unavailable) {
            // Expected on Vault < 3.22.2 (OptionsCatalogue.register was added in 3.22.2).
            VHAccelerator.LOGGER.debug("Vault Hunters OptionsCatalogue.register unavailable; skipping button registration");
            return false;
        } catch (Throwable failure) {
            VHAccelerator.LOGGER.debug("Could not register VH Accelerator button in Vault Hunters Options", failure);
            return false;
        }
    }

    static String formatEntryLabel(UpdateNotice notice) {
        if (notice == null) {
            return ENTRY_LABEL;
        }
        if (notice.severity() == UpdateNotice.Severity.CRITICAL) {
            return ENTRY_LABEL + " \u00A7c(Critical Update)";
        }
        return ENTRY_LABEL + " \u00A76(Update)";
    }

    static String formatEntryDescription(UpdateNotice notice) {
        if (notice == null) {
            return ENTRY_DESCRIPTION;
        }
        boolean critical = notice.severity() == UpdateNotice.Severity.CRITICAL;
        String color = critical ? "\u00A7c" : "\u00A76";
        String heading = (critical ? "Critical Update Available" : "Update Available")
                + " (v" + notice.targetVersion() + ")";
        String detail = notice.message() != null && !notice.message().isBlank()
                ? ": " + notice.message().trim()
                : "";
        return ENTRY_DESCRIPTION + "\n" + color + heading + detail;
    }

    static void resetForTesting() {
        ATTEMPTED.set(false);
        registeredConsumer = null;
    }
}
