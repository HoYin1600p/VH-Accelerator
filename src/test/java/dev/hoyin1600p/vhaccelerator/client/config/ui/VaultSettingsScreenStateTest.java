package dev.hoyin1600p.vhaccelerator.client.config.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingCatalog;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingCatalog.Category;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingCatalog.Setting;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingCatalog.Storage;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingStore;
import dev.hoyin1600p.vhaccelerator.client.config.ui.VaultSettingsState.SettingEntry;
import dev.hoyin1600p.vhaccelerator.client.update.UpdateNotice;
import dev.hoyin1600p.vhaccelerator.client.update.UpdateNoticeFilter;
import dev.hoyin1600p.vhaccelerator.client.update.UpdateNoticeService;
import dev.hoyin1600p.vhaccelerator.config.ServerSettingsService;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IllegalFormatException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class VaultSettingsScreenStateTest {
    private static BiFunction<String, Object[], String> english;

    @BeforeAll
    static void loadLang() throws Exception {
        JsonObject json;
        try (InputStream stream = VaultSettingsScreenStateTest.class.getResourceAsStream(
                "/assets/vhaccelerator/lang/en_us.json")) {
            json = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        // Mirror Minecraft 1.18.2 I18n.get(key, args): always formats with args and returns
        // "Format error: <template>" on IllegalFormatException so double-formatting bugs fail loudly.
        english = (key, args) -> {
            String template = json.has(key) ? json.get(key).getAsString() : key;
            try {
                return String.format(Locale.ROOT, template, args == null ? new Object[0] : args);
            } catch (IllegalFormatException ignored) {
                return "Format error: " + template;
            }
        };
    }

    private static VaultSettingsState buildDisconnectedState() {
        Map<Setting, Object> defaults = ConfigSettingStore.defaults();
        return VaultSettingsState.build(
                new LinkedHashMap<>(defaults),
                defaults,
                ConfigSettingStore::intRange,
                ConfigSettingStore::doubleRange,
                false,
                ServerSettingsService.Result.failure(ServerSettingsService.Status.UNAVAILABLE),
                new Object(),
                english
        );
    }

    private static VaultSettingsState buildConnectedAuthorizedState() {
        Map<Setting, Object> defaults = ConfigSettingStore.defaults();
        Map<String, ServerSettingsService.Row> rows = new LinkedHashMap<>();
        for (Setting setting : ConfigSettingCatalog.serverSettings()) {
            Object def = defaults.get(setting);
            int[] ints = ConfigSettingStore.intRange(setting);
            double[] doubles = ConfigSettingStore.doubleRange(setting);
            Number min = null;
            Number max = null;
            if (ints != null) {
                min = ints[0];
                max = ints[1];
            } else if (doubles != null) {
                min = doubles[0];
                max = doubles[1];
            }
            rows.put(String.join(".", setting.path()),
                    new ServerSettingsService.Row(def, def, min, max, setting.restartRequired()));
        }
        ServerSettingsService.Result ok = new ServerSettingsService.Result(
                ServerSettingsService.Status.OK, rows, List.of());
        return VaultSettingsState.build(
                new LinkedHashMap<>(defaults),
                defaults,
                ConfigSettingStore::intRange,
                ConfigSettingStore::doubleRange,
                true,
                ok,
                new Object(),
                english
        );
    }

    @Test
    void searchFiltersAcrossAllCategoriesByTitleSummaryDescriptionAndKey() {
        VaultSettingsState state = buildDisconnectedState();
        state.selectCategory(Category.GENERAL);

        // Search by config id/key from Vault category while on General tab
        state.setSearchQuery("vaultGroupTickBudgetMillis");
        assertTrue(state.isSearching());
        assertEquals(1, state.searchMatchCount());
        assertEquals("vaultGroupTickBudgetMillis", state.visibleEntries().get(0).setting().id());

        // Search by multi-word phrase matching title/summary
        state.setSearchQuery("atlas stitch");
        assertTrue(state.searchMatchCount() >= 1);
        assertTrue(state.visibleEntries().stream()
                .anyMatch(e -> e.setting().id().equals("parallelAtlasStitching")));

        // No match
        state.setSearchQuery("zzzz_nonexistent_setting_xyz");
        assertEquals(0, state.searchMatchCount());
        assertTrue(state.visibleEntries().isEmpty());

        // Clear restores selected category
        state.setSearchQuery("   ");
        assertFalse(state.isSearching());
        assertEquals(state.entriesIn(Category.GENERAL), state.visibleEntries());
    }

    @Test
    void dirtyTrackingResetAndEnumCyclingWorkCorrectly() {
        VaultSettingsState state = buildDisconnectedState();
        assertFalse(state.isDirty());
        assertEquals(0, state.dirtyCount());

        SettingEntry boolEntry = state.allEntries().stream()
                .filter(e -> e.setting().id().equals("checkForUpdates"))
                .findFirst().orElseThrow();
        boolean initial = (Boolean) boolEntry.currentValue();
        boolEntry.toggleBoolean();
        assertTrue(boolEntry.isDirty());
        assertTrue(state.isDirty());
        assertEquals(1, state.dirtyCount());
        assertTrue(state.hasDirtyInCategory(Category.GENERAL));
        assertEquals(Map.of(boolEntry.setting(), !initial), state.dirtyLocalChanges());

        boolEntry.resetToDefault();
        assertFalse(boolEntry.isDirty());
        assertFalse(state.isDirty());

        SettingEntry enumEntry = state.allEntries().stream()
                .filter(e -> e.setting().id().equals("updateTypes"))
                .findFirst().orElseThrow();
        UpdateNoticeFilter first = (UpdateNoticeFilter) enumEntry.currentValue();
        enumEntry.cycleEnum(1);
        assertNotEquals(first, enumEntry.currentValue());
        enumEntry.cycleEnum(-1);
        assertEquals(first, enumEntry.currentValue());
    }

    @Test
    void numericSliderAndTextValidationBlockInvalidSaves() {
        VaultSettingsState state = buildDisconnectedState();
        SettingEntry budget = state.allEntries().stream()
                .filter(e -> e.setting().id().equals("vaultGroupTickBudgetMillis"))
                .findFirst().orElseThrow();

        assertTrue(budget.hasSlider());
        budget.setFromSliderFraction(0.0);
        assertEquals(1, budget.currentValue());
        budget.setFromSliderFraction(1.0);
        assertEquals(25, budget.currentValue());

        budget.setTextDraft("12");
        assertFalse(budget.invalid());
        assertEquals(12, budget.currentValue());
        assertFalse(state.hasInvalidEntries());

        budget.setTextDraft("999");
        assertTrue(budget.invalid());
        assertEquals("Range: 1 to 25", budget.validationError());
        assertFalse(budget.validationError().startsWith("Format error:"));
        assertTrue(state.hasInvalidEntries());
        assertEquals(1, state.invalidCount());

        budget.setTextDraft("not_a_number");
        assertTrue(budget.invalid());
        assertEquals("Integer (1 to 25)", budget.validationError());
        assertFalse(budget.validationError().startsWith("Format error:"));
        assertTrue(state.hasInvalidEntries());

        budget.resetToDefault();
        assertFalse(budget.invalid());
        assertFalse(state.hasInvalidEntries());
        assertEquals(4, budget.currentValue());
    }

    @Test
    void connectedModeSeparatesLocalClientAndOp4RemoteServerSettings() {
        VaultSettingsState state = buildConnectedAuthorizedState();
        assertTrue(state.isRemoteServerAuthorized());

        // Local entries must only be CLIENT_TOML when connected
        assertTrue(state.allEntries().stream()
                .filter(e -> !e.remote())
                .allMatch(e -> e.setting().storage() == Storage.CLIENT_TOML));

        // Remote tab must hold every server setting
        List<SettingEntry> remoteEntries = state.entriesIn(Category.REMOTE_SERVER);
        assertEquals(ConfigSettingCatalog.serverSettings().size(), remoteEntries.size());

        // Editing a remote entry records it in dirtyServerChanges, never dirtyLocalChanges
        SettingEntry remoteBool = remoteEntries.stream()
                .filter(e -> e.valueType() == VaultSettingsState.ValueType.BOOLEAN)
                .findFirst().orElseThrow();
        Object before = remoteBool.currentValue();
        remoteBool.toggleBoolean();
        assertTrue(state.dirtyLocalChanges().isEmpty());
        assertEquals(Map.of(remoteBool.dottedKey(), !Boolean.TRUE.equals(before)), state.dirtyServerChanges());
    }

    @Test
    void presetsComputeExpectedDefaultsAndExperimentalTargets() {
        VaultSettingsState disconnected = buildDisconnectedState();
        assertEquals(disconnected.allEntries().size(), disconnected.localDefaultValues().size());

        List<Setting> experimental = disconnected.localExperimentalTargets();
        assertFalse(experimental.isEmpty());
        assertTrue(experimental.stream().noneMatch(Setting::diagnostics));
        assertTrue(experimental.stream()
                .noneMatch(s -> ConfigSettingCatalog.EXPERIMENTAL_EXCLUSIONS.contains(s.id())));

        VaultSettingsState connected = buildConnectedAuthorizedState();
        Map<String, Object> serverExp = connected.serverPresetChanges(true);
        assertFalse(serverExp.isEmpty());
        assertTrue(serverExp.values().stream().allMatch(Boolean.TRUE::equals));
        assertTrue(connected.serverPresetChanges(false).isEmpty(), "All server rows already at defaults");
    }

    @Test
    void factoryReturnsDirectScreenWhenDisconnectedAndLoadingScreenWhenConnected() {
        Object directScreen = new Object();
        Object loadingScreen = new Object();
        AtomicInteger directCalls = new AtomicInteger();
        AtomicInteger loadingCalls = new AtomicInteger();
        List<Object> owned = new ArrayList<>();

        Object offlineResult = VaultSettingsScreen.selectFactoryTarget(
                false,
                () -> {
                    directCalls.incrementAndGet();
                    return directScreen;
                },
                () -> {
                    loadingCalls.incrementAndGet();
                    return loadingScreen;
                },
                screen -> {
                    owned.add(screen);
                    return screen;
                }
        );
        assertSame(directScreen, offlineResult);
        assertEquals(List.of(directScreen), owned);
        assertEquals(1, directCalls.get());
        assertEquals(0, loadingCalls.get());

        Object onlineResult = VaultSettingsScreen.selectFactoryTarget(
                true,
                () -> {
                    directCalls.incrementAndGet();
                    return directScreen;
                },
                () -> {
                    loadingCalls.incrementAndGet();
                    return loadingScreen;
                },
                screen -> {
                    owned.add(screen);
                    return screen;
                }
        );
        assertSame(loadingScreen, onlineResult);
        assertEquals(List.of(directScreen, loadingScreen), owned);
        assertEquals(1, directCalls.get());
        assertEquals(1, loadingCalls.get());
    }

    @Test
    void serverLoadingScreenFiresRequestOnceOnFirstTickNeverOnInit() {
        AtomicInteger requests = new AtomicInteger();
        VaultDialogs.OneShotLoader loader = new VaultDialogs.OneShotLoader(requests::incrementAndGet);

        // Simulate ScreenScale resize calling init() multiple times before any tick()
        loader.onInit();
        loader.onInit();
        loader.onInit();
        assertFalse(loader.started());
        assertEquals(0, requests.get(), "init() must never fire the server settings request");

        // First tick fires exactly once; subsequent ticks and resizes never re-fire
        loader.onTick();
        assertTrue(loader.started());
        assertEquals(1, requests.get());

        loader.onInit();
        loader.onTick();
        loader.onTick();
        assertEquals(1, requests.get(), "ServerLoadingScreen must be strictly one-shot");
    }

    @Test
    void updateBadgeFormatsCriticalAndNormalNoticesAndValidatesCurseForgeUrls() {
        UpdateNotice critical = new UpdateNotice(
                "vhaccelerator",
                "VH Accelerator",
                "1.4.1",
                UpdateNotice.Severity.CRITICAL,
                "Fixes crash on Vault 3.22.4",
                "https://www.curseforge.com/minecraft/mc-mods/vh-accelerator"
        );
        UpdateNotice normal = new UpdateNotice(
                "vhaccelerator",
                "VH Accelerator",
                "1.4.1",
                UpdateNotice.Severity.NORMAL,
                "",
                "https://curseforge.com/minecraft/mc-mods/vh-accelerator"
        );

        assertEquals("Critical Update (v1.4.1) - Fixes crash on Vault 3.22.4",
                VaultSettingsScreen.formatUpdateBadgeLabel(critical, english));
        assertEquals("Update Available (v1.4.1)",
                VaultSettingsScreen.formatUpdateBadgeLabel(normal, english));

        assertTrue(UpdateNoticeService.isSafeDownloadUrl(critical.downloadUrl()));
        assertTrue(UpdateNoticeService.isSafeDownloadUrl(normal.downloadUrl()));
        assertFalse(UpdateNoticeService.isSafeDownloadUrl("http://www.curseforge.com/minecraft/mc-mods/vh-accelerator"));
        assertFalse(UpdateNoticeService.isSafeDownloadUrl("https://example.com/vh-accelerator"));
        assertFalse(UpdateNoticeService.isSafeDownloadUrl("not a uri"));
        assertFalse(UpdateNoticeService.isSafeDownloadUrl(null));
    }
}
