package dev.hoyin1600p.vhaccelerator.client.config.ui;

import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingCatalog;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingCatalog.Category;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingCatalog.Setting;
import dev.hoyin1600p.vhaccelerator.config.ServerSettingsService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Pure, headless-testable state model for {@link VaultSettingsScreen}.
 *
 * <p>Holds local and remote server setting rows, category tabs, live cross-tab search filtering,
 * dirty tracking, numeric/string input validation, inline description expansion, and preset
 * computation without touching any Minecraft rendering or GL state.</p>
 */
final class VaultSettingsState {
    static final int MAX_SLIDER_RANGE = 64;
    private static final Object[] NO_ARGS = new Object[0];

    enum ValueType {
        BOOLEAN,
        INT,
        DOUBLE,
        FLOAT,
        ENUM,
        STRING
    }

    static final class SettingEntry {
        private final String uid;
        private final Setting setting;
        private final Category category;
        private final boolean remote;
        private final String dottedKey;
        private final String label;
        private final String summary;
        private final String description;
        private final String categoryLabel;
        private final ValueType valueType;
        private final Object initialValue;
        private final Object defaultValue;
        private final int[] intRange;
        private final double[] doubleRange;
        private final boolean restartRequired;
        private final Enum<?>[] enumConstants;
        private final String searchableText;
        private final BiFunction<String, Object[], String> translator;

        private Object currentValue;
        private String textDraft;
        private boolean invalid;
        private String validationError;
        private boolean expanded;

        SettingEntry(
                Setting setting,
                Category category,
                boolean remote,
                String label,
                String summary,
                String description,
                String categoryLabel,
                Object initialValue,
                Object defaultValue,
                int[] intRange,
                double[] doubleRange,
                boolean restartRequired,
                BiFunction<String, Object[], String> translator
        ) {
            this.uid = (remote ? "remote:" : "local:") + setting.id();
            this.setting = setting;
            this.category = category;
            this.remote = remote;
            this.dottedKey = String.join(".", setting.path());
            this.label = label;
            this.summary = summary;
            this.description = description;
            this.categoryLabel = categoryLabel;
            this.defaultValue = defaultValue;
            this.intRange = intRange == null ? null : intRange.clone();
            this.doubleRange = doubleRange == null ? null : doubleRange.clone();
            this.restartRequired = restartRequired;
            this.translator = translator;

            if (defaultValue instanceof Boolean) {
                this.valueType = ValueType.BOOLEAN;
                this.enumConstants = null;
                this.initialValue = initialValue instanceof Boolean ? initialValue : defaultValue;
            } else if (defaultValue instanceof Integer) {
                this.valueType = ValueType.INT;
                this.enumConstants = null;
                this.initialValue = initialValue instanceof Integer ? initialValue : defaultValue;
            } else if (defaultValue instanceof Double) {
                this.valueType = ValueType.DOUBLE;
                this.enumConstants = null;
                this.initialValue = initialValue instanceof Double ? initialValue : defaultValue;
            } else if (defaultValue instanceof Float) {
                this.valueType = ValueType.FLOAT;
                this.enumConstants = null;
                this.initialValue = initialValue instanceof Float ? initialValue : defaultValue;
            } else if (defaultValue instanceof Enum<?> defaultEnum) {
                this.valueType = ValueType.ENUM;
                Class<?> enumClass = defaultEnum.getDeclaringClass();
                this.enumConstants = (Enum<?>[]) enumClass.getEnumConstants();
                this.initialValue = enumClass.isInstance(initialValue) ? initialValue : defaultEnum;
            } else if (defaultValue instanceof String) {
                this.valueType = ValueType.STRING;
                this.enumConstants = null;
                this.initialValue = initialValue instanceof String ? initialValue : defaultValue;
            } else {
                throw new IllegalStateException("Unsupported setting type for " + setting.id() + ": " + defaultValue);
            }

            this.currentValue = this.initialValue;
            this.textDraft = formatNumericOrString(this.currentValue);
            this.searchableText = (label + " " + summary + " " + description + " "
                    + setting.id() + " " + dottedKey + " " + categoryLabel).toLowerCase(Locale.ROOT);
        }

        String uid() {
            return uid;
        }

        Setting setting() {
            return setting;
        }

        Category category() {
            return category;
        }

        boolean remote() {
            return remote;
        }

        String dottedKey() {
            return dottedKey;
        }

        String label() {
            return label;
        }

        String summary() {
            return summary;
        }

        String description() {
            return description;
        }

        String categoryLabel() {
            return categoryLabel;
        }

        ValueType valueType() {
            return valueType;
        }

        Object initialValue() {
            return initialValue;
        }

        Object defaultValue() {
            return defaultValue;
        }

        Object currentValue() {
            return currentValue;
        }

        int[] intRange() {
            return intRange == null ? null : intRange.clone();
        }

        double[] doubleRange() {
            return doubleRange == null ? null : doubleRange.clone();
        }

        boolean restartRequired() {
            return restartRequired;
        }

        String textDraft() {
            return textDraft;
        }

        boolean invalid() {
            return invalid;
        }

        String validationError() {
            return validationError;
        }

        boolean expanded() {
            return expanded;
        }

        void toggleExpanded() {
            this.expanded = !this.expanded;
        }

        boolean isDirty() {
            return invalid || !Objects.equals(currentValue, initialValue);
        }

        boolean isModifiedFromDefault() {
            return invalid || !Objects.equals(currentValue, defaultValue);
        }

        boolean hasSlider() {
            if (valueType == ValueType.INT && intRange != null) {
                long span = (long) intRange[1] - (long) intRange[0];
                return span > 0 && span <= MAX_SLIDER_RANGE;
            }
            if ((valueType == ValueType.DOUBLE || valueType == ValueType.FLOAT) && doubleRange != null) {
                return Double.isFinite(doubleRange[0])
                        && Double.isFinite(doubleRange[1])
                        && doubleRange[1] > doubleRange[0];
            }
            return false;
        }

        boolean hasTextBox() {
            return valueType == ValueType.INT
                    || valueType == ValueType.DOUBLE
                    || valueType == ValueType.FLOAT
                    || valueType == ValueType.STRING;
        }

        double sliderFraction() {
            if (valueType == ValueType.INT && intRange != null && intRange[1] > intRange[0]) {
                double val = ((Integer) currentValue).doubleValue();
                return clamp01((val - intRange[0]) / (double) (intRange[1] - intRange[0]));
            }
            if ((valueType == ValueType.DOUBLE || valueType == ValueType.FLOAT)
                    && doubleRange != null && doubleRange[1] > doubleRange[0]) {
                double val = ((Number) currentValue).doubleValue();
                return clamp01((val - doubleRange[0]) / (doubleRange[1] - doubleRange[0]));
            }
            return 0.0;
        }

        void toggleBoolean() {
            if (valueType != ValueType.BOOLEAN) {
                return;
            }
            currentValue = !Boolean.TRUE.equals(currentValue);
            invalid = false;
            validationError = null;
        }

        void cycleEnum(int direction) {
            if (valueType != ValueType.ENUM || enumConstants == null || enumConstants.length == 0) {
                return;
            }
            int idx = 0;
            for (int i = 0; i < enumConstants.length; i++) {
                if (enumConstants[i] == currentValue) {
                    idx = i;
                    break;
                }
            }
            int next = Math.floorMod(idx + direction, enumConstants.length);
            currentValue = enumConstants[next];
            invalid = false;
            validationError = null;
        }

        void setFromSliderFraction(double fraction) {
            double clamped = clamp01(fraction);
            if (valueType == ValueType.INT && intRange != null && intRange[1] > intRange[0]) {
                int val = (int) Math.round(intRange[0] + clamped * (intRange[1] - intRange[0]));
                val = Math.max(intRange[0], Math.min(intRange[1], val));
                currentValue = val;
                textDraft = Integer.toString(val);
                invalid = false;
                validationError = null;
            } else if ((valueType == ValueType.DOUBLE || valueType == ValueType.FLOAT)
                    && doubleRange != null && doubleRange[1] > doubleRange[0]) {
                double span = doubleRange[1] - doubleRange[0];
                double raw = doubleRange[0] + clamped * span;
                double rounded = roundToPrecision(raw, span);
                rounded = Math.max(doubleRange[0], Math.min(doubleRange[1], rounded));
                currentValue = valueType == ValueType.FLOAT ? (float) rounded : rounded;
                textDraft = formatNumericOrString(currentValue);
                invalid = false;
                validationError = null;
            }
        }

        void setTextDraft(String text) {
            String safe = text == null ? "" : text;
            this.textDraft = safe;
            String trimmed = safe.trim();
            if (valueType == ValueType.INT) {
                try {
                    int parsed = Integer.parseInt(trimmed);
                    if (intRange != null && (parsed < intRange[0] || parsed > intRange[1])) {
                        invalid = true;
                        validationError = formatMsg("vhaccelerator.config.validation.range", intRange[0], intRange[1]);
                        return;
                    }
                    currentValue = parsed;
                    invalid = false;
                    validationError = null;
                } catch (NumberFormatException ignored) {
                    invalid = true;
                    validationError = intRange != null
                            ? formatMsg("vhaccelerator.config.validation.int_range", intRange[0], intRange[1])
                            : formatMsg("vhaccelerator.config.validation.int");
                }
            } else if (valueType == ValueType.DOUBLE) {
                try {
                    double parsed = Double.parseDouble(trimmed);
                    if (!Double.isFinite(parsed)) {
                        invalid = true;
                        validationError = formatMsg("vhaccelerator.config.validation.finite");
                        return;
                    }
                    if (doubleRange != null && (parsed < doubleRange[0] || parsed > doubleRange[1])) {
                        invalid = true;
                        validationError = formatMsg("vhaccelerator.config.validation.range",
                                formatNumber(doubleRange[0]), formatNumber(doubleRange[1]));
                        return;
                    }
                    currentValue = parsed;
                    invalid = false;
                    validationError = null;
                } catch (NumberFormatException ignored) {
                    invalid = true;
                    validationError = doubleRange != null
                            ? formatMsg("vhaccelerator.config.validation.number_range",
                                    formatNumber(doubleRange[0]), formatNumber(doubleRange[1]))
                            : formatMsg("vhaccelerator.config.validation.number");
                }
            } else if (valueType == ValueType.FLOAT) {
                try {
                    float parsed = Float.parseFloat(trimmed);
                    if (!Float.isFinite(parsed)) {
                        invalid = true;
                        validationError = formatMsg("vhaccelerator.config.validation.finite");
                        return;
                    }
                    if (doubleRange != null && (parsed < doubleRange[0] || parsed > doubleRange[1])) {
                        invalid = true;
                        validationError = formatMsg("vhaccelerator.config.validation.range",
                                formatNumber(doubleRange[0]), formatNumber(doubleRange[1]));
                        return;
                    }
                    currentValue = parsed;
                    invalid = false;
                    validationError = null;
                } catch (NumberFormatException ignored) {
                    invalid = true;
                    validationError = formatMsg("vhaccelerator.config.validation.number");
                }
            } else if (valueType == ValueType.STRING) {
                currentValue = safe;
                invalid = false;
                validationError = null;
            }
        }

        private String formatMsg(String key, Object... args) {
            return translator.apply(key, args == null ? NO_ARGS : args);
        }

        void resetToDefault() {
            currentValue = defaultValue;
            textDraft = formatNumericOrString(defaultValue);
            invalid = false;
            validationError = null;
        }

        boolean matchesTokens(String[] tokens) {
            for (String token : tokens) {
                if (!searchableText.contains(token)) {
                    return false;
                }
            }
            return true;
        }

        String formattedValue(Function<String, String> translator) {
            if (valueType == ValueType.ENUM && currentValue instanceof Enum<?> constant) {
                return translator.apply(enumKey(constant));
            }
            if (valueType == ValueType.BOOLEAN) {
                return translator.apply(Boolean.TRUE.equals(currentValue) ? "options.on" : "options.off");
            }
            return formatNumericOrString(currentValue);
        }

        String rangeHint() {
            if (valueType == ValueType.INT && intRange != null) {
                return intRange[0] + " - " + intRange[1];
            }
            if ((valueType == ValueType.DOUBLE || valueType == ValueType.FLOAT) && doubleRange != null) {
                return formatNumber(doubleRange[0]) + " - " + formatNumber(doubleRange[1]);
            }
            return "";
        }
    }

    private final boolean connected;
    private final ServerSettingsService.Result serverSnapshot;
    private final Object serverSession;
    private final List<Category> categories;
    private final List<SettingEntry> allEntries;
    private final Map<Category, List<SettingEntry>> entriesByCategory;
    private final boolean lightspeedDetected;

    private Category selectedCategory;
    private String searchQuery = "";
    private List<SettingEntry> cachedSearchMatches = List.of();
    private boolean lightspeedNoticeExpanded;

    VaultSettingsState(
            boolean connected,
            ServerSettingsService.Result serverSnapshot,
            Object serverSession,
            List<Category> categories,
            List<SettingEntry> allEntries,
            boolean lightspeedDetected
    ) {
        this.connected = connected;
        this.serverSnapshot = serverSnapshot;
        this.serverSession = serverSession;
        this.categories = List.copyOf(categories);
        this.allEntries = List.copyOf(allEntries);
        this.lightspeedDetected = lightspeedDetected;
        Map<Category, List<SettingEntry>> grouped = new EnumMap<>(Category.class);
        for (Category cat : Category.values()) {
            grouped.put(cat, new ArrayList<>());
        }
        for (SettingEntry entry : allEntries) {
            grouped.get(entry.category()).add(entry);
        }
        Map<Category, List<SettingEntry>> frozen = new EnumMap<>(Category.class);
        grouped.forEach((cat, list) -> frozen.put(cat, Collections.unmodifiableList(list)));
        this.entriesByCategory = frozen;
        this.selectedCategory = this.categories.isEmpty() ? Category.GENERAL : this.categories.get(0);
    }

    static VaultSettingsState build(
            Map<Setting, Object> localCurrent,
            Map<Setting, Object> localDefaults,
            Function<Setting, int[]> intRangeLookup,
            Function<Setting, double[]> doubleRangeLookup,
            boolean connected,
            ServerSettingsService.Result serverSnapshot,
            Object serverSession,
            BiFunction<String, Object[], String> translator
    ) {
        return build(
                localCurrent,
                localDefaults,
                intRangeLookup,
                doubleRangeLookup,
                connected,
                serverSnapshot,
                serverSession,
                translator,
                false
        );
    }

    static VaultSettingsState build(
            Map<Setting, Object> localCurrent,
            Map<Setting, Object> localDefaults,
            Function<Setting, int[]> intRangeLookup,
            Function<Setting, double[]> doubleRangeLookup,
            boolean connected,
            ServerSettingsService.Result serverSnapshot,
            Object serverSession,
            BiFunction<String, Object[], String> translator,
            boolean lightspeedDetected
    ) {
        List<Category> tabs = new ArrayList<>();
        List<SettingEntry> all = new ArrayList<>();

        for (Category category : Category.values()) {
            String catLabel = translator.apply(category.translationKey(), NO_ARGS);
            if (category == Category.REMOTE_SERVER) {
                tabs.add(category);
                if (serverSnapshot != null && serverSnapshot.status() == ServerSettingsService.Status.OK) {
                    for (Setting original : ConfigSettingCatalog.serverSettings()) {
                        String key = String.join(".", original.path());
                        ServerSettingsService.Row row = serverSnapshot.values().get(key);
                        if (row == null || !row.value().getClass().equals(row.defaultValue().getClass())) {
                            continue;
                        }
                        Setting remoteSetting = new Setting(
                                original.id(),
                                original.category(),
                                original.storage(),
                                original.path(),
                                row.restartRequired(),
                                null
                        );
                        int[] ints = row.min() != null && row.max() != null && row.defaultValue() instanceof Integer
                                ? new int[] {row.min().intValue(), row.max().intValue()}
                                : null;
                        double[] doubles = row.min() != null && row.max() != null
                                && (row.defaultValue() instanceof Double || row.defaultValue() instanceof Float)
                                ? new double[] {row.min().doubleValue(), row.max().doubleValue()}
                                : null;
                        all.add(new SettingEntry(
                                remoteSetting,
                                Category.REMOTE_SERVER,
                                true,
                                translator.apply(remoteSetting.labelKey(), NO_ARGS),
                                translator.apply(remoteSetting.summaryKey(), NO_ARGS),
                                translator.apply(remoteSetting.tooltipKey(), NO_ARGS),
                                catLabel,
                                row.value(),
                                row.defaultValue(),
                                ints,
                                doubles,
                                row.restartRequired(),
                                translator
                        ));
                    }
                }
                continue;
            }

            List<Setting> localSettings = ConfigSettingCatalog.in(category).stream()
                    .filter(setting -> ConfigSettingCatalog.localEditable(setting, connected))
                    .toList();
            if (localSettings.isEmpty() && category != Category.DIAGNOSTICS) {
                continue;
            }
            tabs.add(category);
            for (Setting setting : localSettings) {
                Object defVal = localDefaults.get(setting);
                Object curVal = localCurrent.getOrDefault(setting, defVal);
                all.add(new SettingEntry(
                        setting,
                        category,
                        false,
                        translator.apply(setting.labelKey(), NO_ARGS),
                        translator.apply(setting.summaryKey(), NO_ARGS),
                        translator.apply(setting.tooltipKey(), NO_ARGS),
                        catLabel,
                        curVal,
                        defVal,
                        intRangeLookup.apply(setting),
                        doubleRangeLookup.apply(setting),
                        setting.restartRequired(),
                        translator
                ));
            }
        }

        return new VaultSettingsState(connected, serverSnapshot, serverSession, tabs, all, lightspeedDetected);
    }

    boolean lightspeedDetected() {
        return lightspeedDetected;
    }

    boolean shouldShowLightspeedNotice() {
        return lightspeedDetected
                && !isSearching()
                && (selectedCategory == Category.GENERAL || selectedCategory == Category.COMPAT);
    }

    boolean lightspeedNoticeExpanded() {
        return lightspeedNoticeExpanded;
    }

    void toggleLightspeedNoticeExpanded() {
        this.lightspeedNoticeExpanded = !this.lightspeedNoticeExpanded;
    }

    boolean connected() {
        return connected;
    }

    ServerSettingsService.Result serverSnapshot() {
        return serverSnapshot;
    }

    Object serverSession() {
        return serverSession;
    }

    boolean isRemoteServerAuthorized() {
        return connected
                && serverSnapshot != null
                && serverSnapshot.status() == ServerSettingsService.Status.OK;
    }

    List<Category> categories() {
        return categories;
    }

    Category selectedCategory() {
        return selectedCategory;
    }

    void selectCategory(Category category) {
        if (categories.contains(category)) {
            this.selectedCategory = category;
        }
    }

    String searchQuery() {
        return searchQuery;
    }

    boolean isSearching() {
        return !searchQuery.isEmpty();
    }

    void setSearchQuery(String rawQuery) {
        String normalized = rawQuery == null ? "" : rawQuery.trim();
        if (normalized.equals(this.searchQuery)) {
            return;
        }
        this.searchQuery = normalized;
        if (normalized.isEmpty()) {
            this.cachedSearchMatches = List.of();
            return;
        }
        String[] tokens = normalized.toLowerCase(Locale.ROOT).split("\\s+");
        List<SettingEntry> matches = new ArrayList<>();
        for (SettingEntry entry : allEntries) {
            if (entry.matchesTokens(tokens)) {
                matches.add(entry);
            }
        }
        this.cachedSearchMatches = Collections.unmodifiableList(matches);
    }

    List<SettingEntry> allEntries() {
        return allEntries;
    }

    List<SettingEntry> entriesIn(Category category) {
        return entriesByCategory.getOrDefault(category, List.of());
    }

    List<SettingEntry> visibleEntries() {
        if (isSearching()) {
            return cachedSearchMatches;
        }
        return entriesIn(selectedCategory);
    }

    int searchMatchCount() {
        return isSearching() ? cachedSearchMatches.size() : 0;
    }

    boolean hasDirtyInCategory(Category category) {
        for (SettingEntry entry : entriesIn(category)) {
            if (entry.isDirty()) {
                return true;
            }
        }
        return false;
    }

    boolean isDirty() {
        for (SettingEntry entry : allEntries) {
            if (entry.isDirty()) {
                return true;
            }
        }
        return false;
    }

    int dirtyCount() {
        int count = 0;
        for (SettingEntry entry : allEntries) {
            if (entry.isDirty()) {
                count++;
            }
        }
        return count;
    }

    boolean hasInvalidEntries() {
        for (SettingEntry entry : allEntries) {
            if (entry.invalid()) {
                return true;
            }
        }
        return false;
    }

    int invalidCount() {
        int count = 0;
        for (SettingEntry entry : allEntries) {
            if (entry.invalid()) {
                count++;
            }
        }
        return count;
    }

    /** Returns only dirty local entries that differ from their initial saved values. */
    Map<Setting, Object> dirtyLocalChanges() {
        Map<Setting, Object> changes = new LinkedHashMap<>();
        for (SettingEntry entry : allEntries) {
            if (!entry.remote() && !entry.invalid() && !Objects.equals(entry.currentValue(), entry.initialValue())) {
                changes.put(entry.setting(), entry.currentValue());
            }
        }
        return changes;
    }

    /** Returns only dirty remote server entries keyed by dotted config path. */
    Map<String, Object> dirtyServerChanges() {
        Map<String, Object> changes = new LinkedHashMap<>();
        if (serverSnapshot == null || serverSnapshot.status() != ServerSettingsService.Status.OK) {
            return changes;
        }
        for (SettingEntry entry : allEntries) {
            if (entry.remote() && !entry.invalid()) {
                ServerSettingsService.Row row = serverSnapshot.values().get(entry.dottedKey());
                if (row != null && !Objects.equals(row.value(), entry.currentValue())) {
                    changes.put(entry.dottedKey(), entry.currentValue());
                }
            }
        }
        return changes;
    }

    /** All local-editable settings mapped to their shipped defaults. */
    Map<Setting, Object> localDefaultValues() {
        Map<Setting, Object> defaults = new LinkedHashMap<>();
        for (SettingEntry entry : allEntries) {
            if (!entry.remote()) {
                defaults.put(entry.setting(), entry.defaultValue());
            }
        }
        return defaults;
    }

    /** Local-editable experimental settings that are not currently enabled in the saved config. */
    List<Setting> localExperimentalTargets() {
        List<Setting> targets = new ArrayList<>();
        for (SettingEntry entry : allEntries) {
            if (!entry.remote()
                    && ConfigSettingCatalog.experimental(entry.setting(), entry.defaultValue())
                    && !Boolean.TRUE.equals(entry.initialValue())) {
                targets.add(entry.setting());
            }
        }
        return targets;
    }

    /** Computes the server defaults or server experimental change map against the live server snapshot. */
    Map<String, Object> serverPresetChanges(boolean experimental) {
        Map<String, Object> changes = new LinkedHashMap<>();
        if (serverSnapshot == null || serverSnapshot.status() != ServerSettingsService.Status.OK) {
            return changes;
        }
        for (Setting setting : ConfigSettingCatalog.serverSettings()) {
            String key = String.join(".", setting.path());
            ServerSettingsService.Row row = serverSnapshot.values().get(key);
            if (row == null) {
                continue;
            }
            if (experimental && !ConfigSettingCatalog.experimental(setting, row.defaultValue())) {
                continue;
            }
            Object target = experimental ? Boolean.TRUE : row.defaultValue();
            if (!Objects.equals(target, row.value())) {
                changes.put(key, target);
            }
        }
        return changes;
    }

    static String enumKey(Enum<?> constant) {
        return ConfigSettingCatalog.LANG_PREFIX + "enum." + constant.name().toLowerCase(Locale.ROOT);
    }

    static String formatNumericOrString(Object value) {
        if (value instanceof Double d) {
            return formatNumber(d);
        }
        if (value instanceof Float f) {
            return formatNumber(f.doubleValue());
        }
        return value == null ? "" : String.valueOf(value);
    }

    static String formatNumber(double value) {
        if (Math.rint(value) == value && Math.abs(value) < 1e12) {
            return Long.toString((long) value);
        }
        String formatted = String.format(Locale.ROOT, "%.4f", value);
        int end = formatted.length();
        while (end > 0 && formatted.charAt(end - 1) == '0') {
            end--;
        }
        if (end > 0 && formatted.charAt(end - 1) == '.') {
            end--;
        }
        return formatted.substring(0, end);
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private static double roundToPrecision(double value, double span) {
        double scale = span <= 10.0 ? 100.0 : (span <= 100.0 ? 10.0 : 1.0);
        return Math.round(value * scale) / scale;
    }
}
