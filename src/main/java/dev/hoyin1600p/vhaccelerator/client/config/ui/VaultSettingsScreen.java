package dev.hoyin1600p.vhaccelerator.client.config.ui;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.hoyin1600p.vhaccelerator.VHAccelerator;
import dev.hoyin1600p.vhaccelerator.client.bugreport.BugReportScreen;
import dev.hoyin1600p.vhaccelerator.client.config.ScreenScale;
import dev.hoyin1600p.vhaccelerator.client.config.ServerSettingsClient;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingCatalog;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingCatalog.Category;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingCatalog.Setting;
import dev.hoyin1600p.vhaccelerator.client.config.catalog.ConfigSettingStore;
import dev.hoyin1600p.vhaccelerator.client.config.ui.VaultSettingsState.SettingEntry;
import dev.hoyin1600p.vhaccelerator.client.config.ui.VaultSettingsState.ValueType;
import dev.hoyin1600p.vhaccelerator.client.update.UpdateNotice;
import dev.hoyin1600p.vhaccelerator.client.update.UpdateNoticeService;
import dev.hoyin1600p.vhaccelerator.config.ServerSettingsService;
import dev.hoyin1600p.vhaccelerator.config.VHAcceleratorConfig;
import dev.hoyin1600p.vhaccelerator.mixin.plugin.ForeignOverlapCoordinator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextComponent;
import net.minecraft.network.chat.TranslatableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraftforge.fml.ModList;

/**
 * Native Vault Hunters-styled settings screen for VH Accelerator (zero Cloth Config dependency).
 *
 * <p>Laid out inside {@link ScreenScale}'s 960x540 virtual canvas, styled via {@link VaultUiTheme}
 * with {@link VaultUiTheme#drawWithOwnColours(Runnable)} so Vault's global colour hooks never
 * double-tint text or panel fills.</p>
 */
public final class VaultSettingsScreen extends Screen {
    private static final int MAX_LISTED = 8;
    private static final int CARD_GAP = 5;
    private static final int LINE_HEIGHT = 10;
    private static final int SCROLLBAR_WIDTH = 7;
    private static final int CONTROL_HEIGHT = 18;
    private static final int RESET_BTN_WIDTH = 38;
    private static final int WIDGET_WIDTH = 154;
    private static final int CONTROL_COLUMN_WIDTH = WIDGET_WIDTH + 6 + RESET_BTN_WIDTH;
    private static final int SLIDER_WIDTH = 102;
    private static final int SLIDER_BOX_GAP = 4;
    private static final int SLIDER_BOX_WIDTH = WIDGET_WIDTH - SLIDER_WIDTH - SLIDER_BOX_GAP;

    private final Screen parent;
    private final VaultSettingsState state;
    private final String versionBadge;

    // Layout geometry
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int headerY;
    private int searchX;
    private int searchY;
    private int searchW;
    private int searchH;
    private int clearBtnX;
    private int clearBtnY;
    private int listX;
    private int listY;
    private int listW;
    private int listH;
    private int contentX;
    private int contentW;
    private int scrollbarX;
    private int footerY;

    // Footer button geometry
    private Rect btnDefaults;
    private Rect btnExperimental;
    private Rect btnBugReport;
    private Rect btnCancel;
    private Rect btnSave;
    private Rect updateBadgeRect;
    private UpdateNotice hoveredUpdateNotice;

    private final List<TabRect> tabRects = new ArrayList<>();
    private final List<RowItem> rows = new ArrayList<>();
    private int totalContentHeight;
    private double scrollOffset;
    private double maxScroll;

    // Interactive widgets & drag state
    private EditBox searchBox;
    private EditBox activeFieldBox;
    private SettingEntry activeFieldEntry;
    private boolean updatingFieldBox;

    private boolean serverInfoExpanded;
    private boolean bugReportExpanded;

    private boolean draggingScrollbar;
    private double scrollbarDragStartY;
    private double scrollbarDragStartOffset;

    private SettingEntry draggingSliderEntry;
    private int draggingSliderX;
    private int draggingSliderW;

    private record Rect(int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record TabRect(Category category, String label, int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private enum RowKind {
        SECTION_HEADER,
        LIGHTSPEED_NOTICE,
        SERVER_INFO,
        SERVER_ACTIONS,
        BUG_REPORT,
        SETTING,
        EMPTY_MESSAGE
    }

    record NoticeHeaderLayout(int availTitleWidth, boolean showBadge, int badgeGap) {}

    static NoticeHeaderLayout layoutNoticeHeader(int contentW, int badgeTextWidth) {
        int innerW = Math.max(40, contentW - 18);
        int badgePillW = badgeTextWidth > 0 ? badgeTextWidth + 8 : 0;
        int gap = 6;
        boolean showBadge = badgePillW > 0 && innerW >= badgePillW + gap + 48;
        int availTitleW = showBadge ? (innerW - badgePillW - gap) : innerW;
        return new NoticeHeaderLayout(availTitleW, showBadge, gap);
    }

    static int noticeSummaryWrapWidth(int contentW) {
        return Math.max(80, contentW - 18);
    }

    static int noticeDrawerTextWrapWidth(int contentW) {
        return Math.max(80, contentW - 28);
    }

    static int computeNoticeCardHeight(int summaryLineCount, int detailLineCount) {
        int s = Math.max(1, summaryLineCount);
        if (detailLineCount <= 0) {
            return Math.max(36, 26 + s * LINE_HEIGHT);
        }
        return Math.max(36, 36 + (s + detailLineCount) * LINE_HEIGHT);
    }

    static boolean isNoticeCardHit(double mouseX, double mouseY, int contentX, int contentW, int ry, int height) {
        return mouseX >= contentX && mouseX < contentX + contentW
                && mouseY >= ry && mouseY < ry + height;
    }

    private static final class RowItem {
        final RowKind kind;
        final String text;
        final SettingEntry entry;
        final int y;
        final int height;
        final List<FormattedCharSequence> summaryLines;
        final List<FormattedCharSequence> detailLines;

        RowItem(
                RowKind kind,
                String text,
                SettingEntry entry,
                int y,
                int height,
                List<FormattedCharSequence> summaryLines,
                List<FormattedCharSequence> detailLines
        ) {
            this.kind = kind;
            this.text = text;
            this.entry = entry;
            this.y = y;
            this.height = height;
            this.summaryLines = summaryLines;
            this.detailLines = detailLines;
        }
    }

    private VaultSettingsScreen(Screen parent, VaultSettingsState state) {
        super(new TranslatableComponent("vhaccelerator.config.title"));
        this.parent = parent;
        this.state = state;
        this.versionBadge = resolveModVersion();
    }

    /**
     * Opens the settings screen from a keybind or Vault Options button.
     *
     * <p>When disconnected, opens {@link VaultSettingsScreen} immediately. When connected to a
     * world/server, opens the one-shot {@link VaultDialogs.ServerLoadingScreen} so the OP-4 remote
     * snapshot is fetched safely on its first {@code tick()} before building the screen.</p>
     */
    public static void open(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(createForFactory(parent));
    }

    /**
     * Entry point for Forge's {@code ConfigGuiHandler.ConfigGuiFactory}.
     *
     * <p>Returns {@link ScreenScale#own} wrapping either {@link #create(Screen)} directly when
     * disconnected (always true from the title-screen Mods list) or the one-shot
     * {@link VaultDialogs.ServerLoadingScreen} when connected.</p>
     */
    public static Screen createForFactory(Screen parent) {
        return selectFactoryTarget(
                ServerSettingsClient.connected(),
                () -> create(parent),
                () -> VaultDialogs.ServerLoadingScreen.forOpening(parent),
                ScreenScale::own
        );
    }

    static <T> T selectFactoryTarget(
            boolean connected,
            Supplier<T> directFactory,
            Supplier<T> loadingFactory,
            UnaryOperator<T> owner
    ) {
        T screen = connected ? loadingFactory.get() : directFactory.get();
        return owner.apply(screen);
    }

    /** Builds a fresh settings screen reading the current saved local and server snapshots. */
    public static VaultSettingsScreen create(Screen parent) {
        VaultSettingsState built = VaultSettingsState.build(
                ConfigSettingStore.currentValues(),
                ConfigSettingStore.defaults(),
                ConfigSettingStore::intRange,
                ConfigSettingStore::doubleRange,
                ServerSettingsClient.connected(),
                ServerSettingsClient.snapshot(),
                ServerSettingsClient.session(),
                I18n::get,
                ForeignOverlapCoordinator.isLightspeedDetected()
        );
        return new VaultSettingsScreen(parent, built);
    }

    private static String stripOuterParens(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("(") && trimmed.endsWith(")")) {
            return trimmed.substring(1, trimmed.length() - 1).trim();
        }
        return trimmed;
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    protected void init() {
        int margin = width >= 600 ? 12 : 6;
        panelX = margin;
        panelY = margin;
        panelW = Math.max(320, width - margin * 2);
        panelH = Math.max(220, height - margin * 2);

        headerY = panelY + 8;
        searchW = Math.min(220, Math.max(120, panelW / 3 - 24));
        searchH = 18;
        searchX = panelX + panelW - 10 - searchW;
        searchY = headerY + 2;
        clearBtnX = searchX + searchW - 16;
        clearBtnY = searchY + 1;

        String existingQuery = searchBox != null ? searchBox.getValue() : state.searchQuery();
        boolean wasSearchFocused = searchBox != null && searchBox.isFocused();
        searchBox = new EditBox(
                font,
                searchX + 5,
                searchY + 5,
                Math.max(40, searchW - 24),
                12,
                new TranslatableComponent("vhaccelerator.config.search.placeholder")
        );
        searchBox.setBordered(false);
        searchBox.setCanLoseFocus(false);
        searchBox.setMaxLength(80);
        searchBox.setValue(existingQuery);
        searchBox.setFocus(wasSearchFocused);
        searchBox.setResponder(this::onSearchChanged);
        updateSearchSuggestion();

        if (activeFieldBox == null) {
            activeFieldBox = new EditBox(font, 0, 0, 60, 12, new TextComponent(""));
            activeFieldBox.setBordered(false);
            activeFieldBox.setCanLoseFocus(false);
            activeFieldBox.setMaxLength(64);
            activeFieldBox.setVisible(false);
            activeFieldBox.setResponder(this::onActiveFieldChanged);
        } else {
            // Re-sync focus cleanly across resize
            activeFieldBox.setFocus(activeFieldEntry != null);
        }

        layoutTabs();
        layoutFooter();

        int tabsBottom = tabRects.isEmpty()
                ? headerY + 26
                : tabRects.get(tabRects.size() - 1).y + tabRects.get(tabRects.size() - 1).h;
        listX = panelX + 10;
        listY = tabsBottom + 6;
        listW = panelW - 20;
        listH = Math.max(60, footerY - listY - 8);
        contentX = listX + 6;
        scrollbarX = listX + listW - SCROLLBAR_WIDTH - 4;
        contentW = Math.max(180, scrollbarX - contentX - 6);

        rebuildRows();
        syncActiveFieldBounds();
    }

    private void layoutTabs() {
        tabRects.clear();
        int startX = panelX + 10;
        int maxX = panelX + panelW - 10;
        int x = startX;
        int y = headerY + 26;
        int tabH = 18;
        int gapX = 3;
        int gapY = 3;

        for (Category category : state.categories()) {
            String label = tabLabel(category);
            int w = font.width(label) + 14;
            if (x > startX && x + w > maxX) {
                x = startX;
                y += tabH + gapY;
            }
            tabRects.add(new TabRect(category, label, x, y, w, tabH));
            x += w + gapX;
        }
    }

    private String tabLabel(Category category) {
        String base = I18n.get(category.translationKey());
        if (category == Category.REMOTE_SERVER && state.isRemoteServerAuthorized()) {
            return base + " (OP-4)";
        }
        return base;
    }

    private void layoutFooter() {
        footerY = panelY + panelH - 28;
        int gap = 5;
        int leftX = panelX + 10;
        String defText = I18n.get(state.connected()
                ? "vhaccelerator.config.button.local_default"
                : "vhaccelerator.config.button.default");
        String expText = I18n.get(state.connected()
                ? "vhaccelerator.config.button.local_experimental"
                : "vhaccelerator.config.button.experimental");
        String bugText = I18n.get("vhaccelerator.config.button.report_bug");
        String cancelText = I18n.get("gui.cancel");
        String saveText = I18n.get("vhaccelerator.config.button.save_close");

        int defW = Math.max(76, font.width(defText) + 16);
        int expW = Math.max(88, font.width(expText) + 16);
        int bugW = Math.max(84, font.width(bugText) + 16);
        int saveW = Math.max(96, font.width(saveText) + 18);
        int cancelW = Math.max(68, font.width(cancelText) + 18);

        // Shrink gently on unusually small windows so footer buttons never collide.
        int totalNeeded = defW + expW + bugW + cancelW + saveW + gap * 4 + 24;
        int available = panelW - 20;
        if (totalNeeded > available && available > 0) {
            double ratio = available / (double) totalNeeded;
            defW = Math.max(54, (int) (defW * ratio));
            expW = Math.max(64, (int) (expW * ratio));
            bugW = Math.max(60, (int) (bugW * ratio));
            cancelW = Math.max(52, (int) (cancelW * ratio));
            saveW = Math.max(70, (int) (saveW * ratio));
        }

        btnDefaults = new Rect(leftX, footerY, defW, 20);
        btnExperimental = new Rect(leftX + defW + gap, footerY, expW, 20);
        btnBugReport = new Rect(leftX + defW + gap + expW + gap, footerY, bugW, 20);

        int rightEdge = panelX + panelW - 10;
        btnSave = new Rect(rightEdge - saveW, footerY, saveW, 20);
        btnCancel = new Rect(btnSave.x - gap - cancelW, footerY, cancelW, 20);
    }

    private void rebuildRows() {
        rows.clear();
        int y = 6;
        int textWrapWidth = Math.max(100, contentW - CONTROL_COLUMN_WIDTH - 24);
        int detailWrapWidth = Math.max(120, contentW - 24);

        if (state.isSearching()) {
            List<SettingEntry> matches = state.visibleEntries();
            if (matches.isEmpty()) {
                List<FormattedCharSequence> empty = font.split(
                        new TranslatableComponent("vhaccelerator.config.search.no_matches", state.searchQuery()),
                        detailWrapWidth
                );
                int h = Math.max(36, empty.size() * LINE_HEIGHT + 20);
                rows.add(new RowItem(RowKind.EMPTY_MESSAGE, "", null, y, h, empty, List.of()));
                y += h + CARD_GAP;
            } else {
                Category lastCat = null;
                for (SettingEntry entry : matches) {
                    if (entry.category() != lastCat) {
                        lastCat = entry.category();
                        int headerH = 16;
                        rows.add(new RowItem(RowKind.SECTION_HEADER, tabLabel(lastCat), null, y, headerH, List.of(), List.of()));
                        y += headerH + 3;
                    }
                    RowItem item = buildSettingRow(entry, y, textWrapWidth, detailWrapWidth);
                    rows.add(item);
                    y += item.height + CARD_GAP;
                }
            }
        } else {
            if (state.shouldShowLightspeedNotice()) {
                y = appendLightspeedNoticeCard(y);
            }
            Category cat = state.selectedCategory();
            if (cat == Category.REMOTE_SERVER) {
                y = appendServerHeaderRows(y, detailWrapWidth);
            } else if (cat == Category.DIAGNOSTICS) {
                y = appendBugReportCard(y, textWrapWidth, detailWrapWidth);
            }
            for (SettingEntry entry : state.visibleEntries()) {
                RowItem item = buildSettingRow(entry, y, textWrapWidth, detailWrapWidth);
                rows.add(item);
                y += item.height + CARD_GAP;
            }
        }

        totalContentHeight = y + 4;
        maxScroll = Math.max(0.0, totalContentHeight - listH);
        scrollOffset = Mth.clamp(scrollOffset, 0.0, maxScroll);
    }

    private int appendLightspeedNoticeCard(int y) {
        String prefix = state.lightspeedNoticeExpanded() ? "▼ " : "▶ ";
        List<FormattedCharSequence> summary = font.split(
                new TextComponent(prefix + I18n.get("vhaccelerator.config.lightspeed.summary")),
                noticeSummaryWrapWidth(contentW)
        );
        List<FormattedCharSequence> details = state.lightspeedNoticeExpanded()
                ? font.split(
                        new TranslatableComponent("vhaccelerator.config.lightspeed.tooltip"),
                        noticeDrawerTextWrapWidth(contentW)
                )
                : List.of();
        int h = computeNoticeCardHeight(summary.size(), details.size());
        rows.add(new RowItem(
                RowKind.LIGHTSPEED_NOTICE,
                I18n.get("vhaccelerator.config.lightspeed.title"),
                null,
                y,
                h,
                summary,
                details
        ));
        return y + h + CARD_GAP;
    }

    private int appendServerHeaderRows(int y, int detailWrapWidth) {
        String header = I18n.get("vhaccelerator.config.server.header");
        List<FormattedCharSequence> summary = font.split(
                new TextComponent((serverInfoExpanded ? "▼ " : "▶ ") + header),
                detailWrapWidth
        );
        List<FormattedCharSequence> details = serverInfoExpanded
                ? font.split(new TranslatableComponent("vhaccelerator.config.server.explanation"), detailWrapWidth - 10)
                : List.of();

        ServerSettingsService.Result snapshot = state.serverSnapshot();
        String statusText = null;
        if (!state.connected()) {
            statusText = I18n.get("vhaccelerator.config.server.join");
        } else if (snapshot == null || snapshot.status() != ServerSettingsService.Status.OK) {
            String key = snapshot == null ? "unavailable" : snapshot.status().name().toLowerCase(Locale.ROOT);
            statusText = I18n.get("vhaccelerator.config.server." + key);
        }

        int h = 12 + summary.size() * LINE_HEIGHT;
        if (!details.isEmpty()) {
            h += 8 + details.size() * LINE_HEIGHT + 6;
        }
        List<FormattedCharSequence> statusLines = statusText == null
                ? List.of()
                : font.split(new TextComponent(statusText), detailWrapWidth - 8);
        if (!statusLines.isEmpty()) {
            h += 8 + statusLines.size() * LINE_HEIGHT + 4;
        }
        rows.add(new RowItem(RowKind.SERVER_INFO, statusText == null ? "" : statusText, null, y, h, summary, details));
        y += h + CARD_GAP;

        if (state.isRemoteServerAuthorized()) {
            int actionH = 30;
            rows.add(new RowItem(RowKind.SERVER_ACTIONS, "", null, y, actionH, List.of(), List.of()));
            y += actionH + CARD_GAP;
        }
        return y;
    }

    private int appendBugReportCard(int y, int textWrapWidth, int detailWrapWidth) {
        String summaryStr = (bugReportExpanded ? "▼ " : "▶ ") + I18n.get("vhaccelerator.config.button.report_bug.summary");
        List<FormattedCharSequence> summary = font.split(new TextComponent(summaryStr), textWrapWidth);
        List<FormattedCharSequence> details = bugReportExpanded
                ? font.split(new TranslatableComponent("vhaccelerator.config.button.report_bug.tooltip"), detailWrapWidth - 10)
                : List.of();
        int h = 22 + summary.size() * LINE_HEIGHT + 6;
        if (!details.isEmpty()) {
            h += 6 + details.size() * LINE_HEIGHT + 8;
        }
        rows.add(new RowItem(RowKind.BUG_REPORT, I18n.get("vhaccelerator.config.button.report_bug"), null, y, h, summary, details));
        return y + h + CARD_GAP;
    }

    private RowItem buildSettingRow(SettingEntry entry, int y, int textWrapWidth, int detailWrapWidth) {
        String prefix = entry.expanded() ? "▼ " : "▶ ";
        List<FormattedCharSequence> summaryLines = font.split(
                new TextComponent(prefix + entry.summary()),
                textWrapWidth
        );
        List<FormattedCharSequence> detailLines = entry.expanded()
                ? font.split(new TextComponent(entry.description()), detailWrapWidth - 10)
                : List.of();

        int h = 20 + Math.max(1, summaryLines.size()) * LINE_HEIGHT + 6;
        if (entry.invalid()) {
            h += LINE_HEIGHT + 2;
        }
        if (entry.expanded()) {
            // Description lines + key/default metadata line + drawer padding
            h += 6 + detailLines.size() * LINE_HEIGHT + LINE_HEIGHT + 10;
        }
        h = Math.max(36, h);
        return new RowItem(RowKind.SETTING, entry.label(), entry, y, h, summaryLines, detailLines);
    }

    private void onSearchChanged(String newValue) {
        state.setSearchQuery(newValue);
        updateSearchSuggestion();
        clearActiveField();
        scrollOffset = 0.0;
        rebuildRows();
    }

    private void updateSearchSuggestion() {
        if (searchBox != null) {
            searchBox.setSuggestion(searchBox.getValue().isEmpty()
                    ? I18n.get("vhaccelerator.config.search.placeholder")
                    : "");
        }
    }

    private void onActiveFieldChanged(String text) {
        if (updatingFieldBox || activeFieldEntry == null) {
            return;
        }
        boolean wasInvalid = activeFieldEntry.invalid();
        activeFieldEntry.setTextDraft(text);
        if (wasInvalid != activeFieldEntry.invalid()) {
            rebuildRows();
            syncActiveFieldBounds();
        }
    }

    private void focusField(SettingEntry entry) {
        if (entry == null || !entry.hasTextBox()) {
            clearActiveField();
            return;
        }
        if (searchBox != null) {
            searchBox.setFocus(false);
        }
        activeFieldEntry = entry;
        updatingFieldBox = true;
        try {
            activeFieldBox.setValue(entry.textDraft());
            activeFieldBox.moveCursorToEnd();
        } finally {
            updatingFieldBox = false;
        }
        activeFieldBox.setFocus(true);
        activeFieldBox.setVisible(true);
        syncActiveFieldBounds();
    }

    private void clearActiveField() {
        activeFieldEntry = null;
        if (activeFieldBox != null) {
            activeFieldBox.setFocus(false);
            activeFieldBox.setVisible(false);
        }
    }

    private void syncActiveFieldBounds() {
        if (activeFieldEntry == null || activeFieldBox == null) {
            return;
        }
        for (RowItem row : rows) {
            if (row.kind == RowKind.SETTING && row.entry == activeFieldEntry) {
                int screenY = listY + row.y - (int) Math.round(scrollOffset);
                Rect box = textBoxRect(contentX, screenY);
                if (box.y + box.h < listY + 2 || box.y > listY + listH - 2) {
                    activeFieldBox.setVisible(false);
                } else {
                    activeFieldBox.x = box.x + 4;
                    activeFieldBox.y = box.y + 5;
                    activeFieldBox.setWidth(Math.max(20, box.w - 8));
                    activeFieldBox.setHeight(12);
                    activeFieldBox.setVisible(true);
                }
                return;
            }
        }
        activeFieldBox.setVisible(false);
    }

    private Rect resetButtonRect(int cardX, int cardY) {
        int resetX = cardX + contentW - RESET_BTN_WIDTH - 6;
        return new Rect(resetX, cardY + 7, RESET_BTN_WIDTH, CONTROL_HEIGHT);
    }

    private Rect widgetAreaRect(int cardX, int cardY) {
        int resetX = cardX + contentW - RESET_BTN_WIDTH - 6;
        int widgetX = resetX - 6 - WIDGET_WIDTH;
        return new Rect(widgetX, cardY + 7, WIDGET_WIDTH, CONTROL_HEIGHT);
    }

    private Rect sliderRect(int cardX, int cardY) {
        Rect area = widgetAreaRect(cardX, cardY);
        return new Rect(area.x, area.y, SLIDER_WIDTH, CONTROL_HEIGHT);
    }

    private Rect textBoxRect(int cardX, int cardY) {
        Rect area = widgetAreaRect(cardX, cardY);
        if (activeFieldEntry != null && activeFieldEntry.hasSlider()) {
            return new Rect(area.x + SLIDER_WIDTH + SLIDER_BOX_GAP, area.y, SLIDER_BOX_WIDTH, CONTROL_HEIGHT);
        }
        return area;
    }

    private Rect textBoxRectFor(SettingEntry entry, int cardX, int cardY) {
        Rect area = widgetAreaRect(cardX, cardY);
        if (entry.hasSlider()) {
            return new Rect(area.x + SLIDER_WIDTH + SLIDER_BOX_GAP, area.y, SLIDER_BOX_WIDTH, CONTROL_HEIGHT);
        }
        return area;
    }

    @Override
    public void tick() {
        if (searchBox != null) {
            searchBox.tick();
        }
        if (activeFieldBox != null && activeFieldBox.isVisible()) {
            activeFieldBox.tick();
        }
    }

    @Override
    public void render(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        VaultUiTheme.drawWithOwnColours(() -> renderVaultContent(pose, mouseX, mouseY, partialTick));
    }

    private void renderVaultContent(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        VaultUiTheme.Palette p = VaultUiTheme.currentPalette();

        // Opaque full-screen backdrop so HUD overlays never bleed through.
        fill(pose, 0, 0, width, height, p.light() ? 0xFF28282C : 0xFF101014);
        VaultUiTheme.drawBeveledPanel(pose, panelX, panelY, panelW, panelH, p);

        renderHeader(pose, mouseX, mouseY, partialTick, p);
        renderTabs(pose, mouseX, mouseY, p);
        renderList(pose, mouseX, mouseY, partialTick, p);
        renderFooter(pose, mouseX, mouseY, p);
        renderUpdateTooltip(pose, mouseX, mouseY, p);
    }

    private void renderHeader(PoseStack pose, int mouseX, int mouseY, float partialTick, VaultUiTheme.Palette p) {
        updateBadgeRect = null;
        hoveredUpdateNotice = null;
        int tx = panelX + 12;
        int ty = headerY + 5;
        String titleStr = title.getString();
        drawText(pose, titleStr, tx, ty, p.light() ? p.titleTextRgb() : p.sectionAccentRgb(), p);

        int badgeX = tx + font.width(titleStr) + 8;
        if (!versionBadge.isEmpty()) {
            int bw = VaultUiTheme.drawPillBadge(pose, font, badgeX, headerY + 4, "v" + versionBadge,
                    p.light() ? 0x3A5A8C : 0x7FB3FF, p);
            badgeX += bw + 5;
        }
        if (VHAcceleratorConfig.compareModeEnabled()) {
            int cw = VaultUiTheme.drawPillBadge(pose, font, badgeX, headerY + 4,
                    I18n.get("vhaccelerator.config.badge.compare"), p.restartBadgeRgb(), p);
            badgeX += cw + 5;
        }

        // Match count badge to the left of the search box
        int headerRightLimit = searchX - 6;
        if (state.isSearching()) {
            int count = state.searchMatchCount();
            String matchStr = count == 1
                    ? I18n.get("vhaccelerator.config.search.match_one")
                    : I18n.get("vhaccelerator.config.search.match_many", count);
            int badgeW = font.width(matchStr) + 8;
            int mx = searchX - badgeW - 6;
            if (mx > badgeX + 4) {
                int accent = count > 0 ? p.sectionAccentRgb() : p.invalidRgb();
                VaultUiTheme.drawPillBadge(pose, font, mx, headerY + 5, matchStr, accent, p);
                headerRightLimit = mx - 6;
            }
        }

        // Clickable Update Available pill right beside the mod version number
        UpdateNotice updateNotice = UpdateNoticeService.currentNotice();
        if (updateNotice != null) {
            int availW = headerRightLimit - badgeX;
            if (availW >= 48) {
                boolean critical = updateNotice.severity() == UpdateNotice.Severity.CRITICAL;
                int accent = VaultUiTheme.updateAccentRgb(critical, p);
                String fullLabel = formatUpdateBadgeLabel(updateNotice, I18n::get);
                String fitted = fitPillText(fullLabel, availW - 8);
                int pillW = font.width(fitted) + 8;
                int pillY = headerY + 4;
                Rect rect = new Rect(badgeX, pillY, pillW, 11);
                boolean hovered = rect.contains(mouseX, mouseY);
                VaultUiTheme.drawInteractivePillBadge(pose, font, badgeX, pillY, fitted, accent, hovered, p);
                updateBadgeRect = rect;
                if (hovered) {
                    hoveredUpdateNotice = updateNotice;
                }
            }
        }

        // Search input box
        VaultUiTheme.drawInsetPanel(pose, searchX, searchY, searchW, searchH, p);
        if (searchBox.isFocused()) {
            drawBorderOutline(pose, searchX, searchY, searchW, searchH, VaultUiTheme.opaque(p.sectionAccentRgb()));
        }
        searchBox.setTextColor(p.labelRgb());
        searchBox.render(pose, mouseX, mouseY, partialTick);

        if (state.isSearching()) {
            boolean overClear = VaultDialogs.hit(mouseX, mouseY, clearBtnX, clearBtnY, 15, 16);
            VaultUiTheme.drawVaultButton(pose, font, clearBtnX, clearBtnY, 15, 16, "x", overClear, false, p);
        }
    }

    private void renderTabs(PoseStack pose, int mouseX, int mouseY, VaultUiTheme.Palette p) {
        for (TabRect tab : tabRects) {
            boolean active = !state.isSearching() && state.selectedCategory() == tab.category;
            boolean hovered = tab.contains(mouseX, mouseY);
            int bg = active ? p.panelArgb() : (hovered ? p.tabHoverArgb() : p.tabInactiveArgb());

            fill(pose, tab.x, tab.y, tab.x + tab.w, tab.y + tab.h, p.outlineArgb());
            fill(pose, tab.x + 1, tab.y + 1, tab.x + tab.w - 1, tab.y + tab.h - 1, bg);
            if (active) {
                fill(pose, tab.x + 1, tab.y + 1, tab.x + tab.w - 1, tab.y + 3, VaultUiTheme.opaque(p.sectionAccentRgb()));
            } else {
                fill(pose, tab.x + 1, tab.y + tab.h - 2, tab.x + tab.w - 1, tab.y + tab.h - 1, p.shadowArgb());
            }

            int textColor = active
                    ? (p.light() ? p.titleTextRgb() : 0xFFFFFF)
                    : (hovered ? p.labelRgb() : p.summaryRgb());
            int textX = tab.x + (tab.w - font.width(tab.label)) / 2;
            int textY = tab.y + (tab.h - 8) / 2 + 1;
            drawText(pose, tab.label, textX, textY, textColor, p);

            if (state.hasDirtyInCategory(tab.category)) {
                fill(pose, tab.x + tab.w - 5, tab.y + 3, tab.x + tab.w - 2, tab.y + 6,
                        VaultUiTheme.opaque(p.changedAccentRgb()));
            }
        }
    }

    private void renderList(PoseStack pose, int mouseX, int mouseY, float partialTick, VaultUiTheme.Palette p) {
        VaultUiTheme.drawInsetPanel(pose, listX, listY, listW, listH, p);

        syncActiveFieldBounds();

        enableListScissor();
        try {
            int scrollPx = (int) Math.round(scrollOffset);
            boolean mouseInList = VaultDialogs.hit(mouseX, mouseY, listX + 1, listY + 1, listW - 2, listH - 2);
            int effMouseX = mouseInList ? mouseX : -10000;
            int effMouseY = mouseInList ? mouseY : -10000;

            for (RowItem row : rows) {
                int ry = listY + row.y - scrollPx;
                if (ry + row.height < listY - 4) {
                    continue;
                }
                if (ry > listY + listH + 4) {
                    break;
                }
                switch (row.kind) {
                    case SECTION_HEADER -> VaultUiTheme.drawSectionHeader(
                            pose, font, contentX + 2, ry + 4, contentW - 4, row.text, p);
                    case LIGHTSPEED_NOTICE -> renderLightspeedNoticeRow(pose, row, ry, effMouseX, effMouseY, p);
                    case SERVER_INFO -> renderServerInfoRow(pose, row, ry, effMouseX, effMouseY, p);
                    case SERVER_ACTIONS -> renderServerActionsRow(pose, ry, effMouseX, effMouseY, p);
                    case BUG_REPORT -> renderBugReportRow(pose, row, ry, effMouseX, effMouseY, p);
                    case EMPTY_MESSAGE -> renderEmptyRow(pose, row, ry, p);
                    case SETTING -> renderSettingRow(pose, row, ry, effMouseX, effMouseY, partialTick, p);
                }
            }
        } finally {
            RenderSystem.disableScissor();
        }

        boolean overScrollbar = VaultDialogs.hit(mouseX, mouseY, scrollbarX - 1, listY + 3, SCROLLBAR_WIDTH + 2, listH - 6)
                || draggingScrollbar;
        VaultUiTheme.drawSlimScrollbar(
                pose,
                scrollbarX,
                listY + 3,
                listH - 6,
                scrollOffset,
                maxScroll,
                listH,
                totalContentHeight,
                overScrollbar,
                p
        );
    }

    private void renderLightspeedNoticeRow(PoseStack pose, RowItem row, int ry, int mouseX, int mouseY, VaultUiTheme.Palette p) {
        boolean cardHover = isNoticeCardHit(mouseX, mouseY, contentX, contentW, ry, row.height);
        drawCardFrame(pose, contentX, ry, contentW, row.height, cardHover, false, p);

        // 3px amber left accent bar (opaque ARGB so alpha is preserved on fill).
        fill(pose, contentX + 1, ry + 1, contentX + 4, ry + row.height - 1, VaultUiTheme.opaque(p.restartBadgeRgb()));

        String badgeText = I18n.get("vhaccelerator.config.lightspeed.badge");
        int badgeTextW = badgeText.isEmpty() ? 0 : font.width(badgeText);
        NoticeHeaderLayout headerLayout = layoutNoticeHeader(contentW, badgeTextW);

        int leftX = contentX + 10;
        String trimmedTitle = fitPillText(row.text, headerLayout.availTitleWidth());
        drawText(pose, trimmedTitle, leftX, ry + 7, p.sectionAccentRgb(), p);

        if (headerLayout.showBadge()) {
            int badgeW = badgeTextW + 8;
            int bx = leftX + font.width(trimmedTitle) + headerLayout.badgeGap();
            if (bx + badgeW <= contentX + contentW - 8) {
                VaultUiTheme.drawPillBadge(pose, font, bx, ry + 5, badgeText, p.restartBadgeRgb(), p);
            }
        }

        int sy = ry + 19;
        int summaryColor = cardHover ? p.labelRgb() : p.summaryRgb();
        for (FormattedCharSequence line : row.summaryLines) {
            drawSeq(pose, line, leftX, sy, summaryColor, p);
            sy += LINE_HEIGHT;
        }

        if (!row.detailLines.isEmpty()) {
            int drawerY = sy + 3;
            int drawerH = row.detailLines.size() * LINE_HEIGHT + 8;
            fill(pose, contentX + 8, drawerY, contentX + contentW - 8, drawerY + drawerH, p.expandedBgArgb());
            fill(pose, contentX + 8, drawerY, contentX + 10, drawerY + drawerH, VaultUiTheme.opaque(p.restartBadgeRgb()));
            int dy = drawerY + 4;
            for (FormattedCharSequence line : row.detailLines) {
                drawSeq(pose, line, contentX + 15, dy, p.tooltipTextRgb(), p);
                dy += LINE_HEIGHT;
            }
        }
    }

    private void renderServerInfoRow(PoseStack pose, RowItem row, int ry, int mouseX, int mouseY, VaultUiTheme.Palette p) {
        drawCardFrame(pose, contentX, ry, contentW, row.height, false, false, p);
        boolean hovered = VaultDialogs.hit(mouseX, mouseY, contentX, ry, contentW, row.height);
        int textY = ry + 6;
        for (FormattedCharSequence line : row.summaryLines) {
            drawSeq(pose, line, contentX + 8, textY, hovered ? p.sectionAccentRgb() : p.labelRgb(), p);
            textY += LINE_HEIGHT;
        }
        if (!row.detailLines.isEmpty()) {
            int boxY = textY + 3;
            int boxH = row.detailLines.size() * LINE_HEIGHT + 8;
            fill(pose, contentX + 8, boxY, contentX + contentW - 8, boxY + boxH, p.expandedBgArgb());
            int dy = boxY + 4;
            for (FormattedCharSequence line : row.detailLines) {
                drawSeq(pose, line, contentX + 13, dy, p.tooltipTextRgb(), p);
                dy += LINE_HEIGHT;
            }
            textY = boxY + boxH + 4;
        }
        if (!row.text.isEmpty()) {
            List<FormattedCharSequence> statusLines = font.split(new TextComponent(row.text), Math.max(120, contentW - 32));
            int sy = textY + 4;
            int statusColor = state.connected() ? p.restartBadgeRgb() : p.summaryRgb();
            for (FormattedCharSequence line : statusLines) {
                drawSeq(pose, line, contentX + 8, sy, statusColor, p);
                sy += LINE_HEIGHT;
            }
        }
    }

    private void renderServerActionsRow(PoseStack pose, int ry, int mouseX, int mouseY, VaultUiTheme.Palette p) {
        drawCardFrame(pose, contentX, ry, contentW, 30, false, false, p);
        Rect[] btns = serverActionButtonRects(ry);
        String defLabel = I18n.get("vhaccelerator.config.server.defaults");
        String expLabel = I18n.get("vhaccelerator.config.server.experimental");
        VaultUiTheme.drawVaultButton(pose, font, btns[0].x, btns[0].y, btns[0].w, btns[0].h,
                defLabel, btns[0].contains(mouseX, mouseY), false, p);
        VaultUiTheme.drawVaultButton(pose, font, btns[1].x, btns[1].y, btns[1].w, btns[1].h,
                expLabel, btns[1].contains(mouseX, mouseY), false, p);
    }

    private Rect[] serverActionButtonRects(int ry) {
        int btnW = Math.min(180, (contentW - 24) / 2);
        int gap = 8;
        int startX = contentX + (contentW - (btnW * 2 + gap)) / 2;
        return new Rect[] {
                new Rect(startX, ry + 5, btnW, 20),
                new Rect(startX + btnW + gap, ry + 5, btnW, 20)
        };
    }

    private void renderBugReportRow(PoseStack pose, RowItem row, int ry, int mouseX, int mouseY, VaultUiTheme.Palette p) {
        boolean cardHover = VaultDialogs.hit(mouseX, mouseY, contentX, ry, contentW, row.height);
        drawCardFrame(pose, contentX, ry, contentW, row.height, cardHover, false, p);

        drawText(pose, row.text, contentX + 10, ry + 7, p.labelRgb(), p);
        int sy = ry + 19;
        for (FormattedCharSequence line : row.summaryLines) {
            drawSeq(pose, line, contentX + 10, sy, p.summaryRgb(), p);
            sy += LINE_HEIGHT;
        }
        if (!row.detailLines.isEmpty()) {
            int boxY = sy + 3;
            int boxH = row.detailLines.size() * LINE_HEIGHT + 8;
            fill(pose, contentX + 8, boxY, contentX + contentW - 8, boxY + boxH, p.expandedBgArgb());
            int dy = boxY + 4;
            for (FormattedCharSequence line : row.detailLines) {
                drawSeq(pose, line, contentX + 13, dy, p.tooltipTextRgb(), p);
                dy += LINE_HEIGHT;
            }
        }
        Rect openBtn = bugReportCardButtonRect(ry);
        VaultUiTheme.drawVaultButton(pose, font, openBtn.x, openBtn.y, openBtn.w, openBtn.h,
                row.text, openBtn.contains(mouseX, mouseY), false, p);
    }

    private Rect bugReportCardButtonRect(int ry) {
        int w = 130;
        return new Rect(contentX + contentW - w - 8, ry + 7, w, 20);
    }

    private void renderEmptyRow(PoseStack pose, RowItem row, int ry, VaultUiTheme.Palette p) {
        drawCardFrame(pose, contentX, ry, contentW, row.height, false, false, p);
        int ty = ry + 10;
        for (FormattedCharSequence line : row.summaryLines) {
            int lw = font.width(line);
            drawSeq(pose, line, contentX + (contentW - lw) / 2, ty, p.summaryRgb(), p);
            ty += LINE_HEIGHT;
        }
    }

    private void renderSettingRow(
            PoseStack pose,
            RowItem row,
            int ry,
            int mouseX,
            int mouseY,
            float partialTick,
            VaultUiTheme.Palette p
    ) {
        SettingEntry entry = row.entry;
        boolean cardHovered = VaultDialogs.hit(mouseX, mouseY, contentX, ry, contentW, row.height);
        drawCardFrame(pose, contentX, ry, contentW, row.height, cardHovered, entry.invalid(), p);

        int leftX = contentX + 10;
        int maxTitleRight = widgetAreaRect(contentX, ry).x - 8;

        // Modified / dirty indicator dot
        if (entry.isDirty()) {
            fill(pose, contentX + 3, ry + 8, contentX + 7, ry + 12, VaultUiTheme.opaque(p.changedAccentRgb()));
        } else if (entry.isModifiedFromDefault()) {
            fill(pose, contentX + 3, ry + 8, contentX + 7, ry + 12, p.light() ? 0xFF4A78A8 : 0xFF66AAEE);
        }

        // Title + Restart badge pill (reusing localized restart/server_restart badges without redundant outer parens)
        String badgeText = entry.restartRequired()
                ? stripOuterParens(I18n.get(entry.remote()
                        ? "vhaccelerator.config.badge.server_restart"
                        : "vhaccelerator.config.badge.restart"))
                : null;
        int badgeReserve = badgeText == null ? 0 : font.width(badgeText) + 14;
        int availTitleW = Math.max(40, maxTitleRight - leftX - badgeReserve);
        String trimmedTitle = font.plainSubstrByWidth(entry.label(), availTitleW);
        int titleColor = entry.invalid() ? p.invalidRgb() : p.labelRgb();
        drawText(pose, trimmedTitle, leftX, ry + 7, titleColor, p);

        if (badgeText != null) {
            int bx = leftX + font.width(trimmedTitle) + 6;
            if (bx + badgeReserve - 6 <= maxTitleRight) {
                VaultUiTheme.drawPillBadge(pose, font, bx, ry + 5, badgeText, p.restartBadgeRgb(), p);
            }
        }

        // Expandable summary lines
        int sy = ry + 19;
        boolean overLeftText = VaultDialogs.hit(mouseX, mouseY, contentX, ry, maxTitleRight - contentX, row.height);
        int summaryColor = overLeftText ? p.labelRgb() : p.summaryRgb();
        for (FormattedCharSequence line : row.summaryLines) {
            drawSeq(pose, line, leftX, sy, summaryColor, p);
            sy += LINE_HEIGHT;
        }

        // Validation error line
        if (entry.invalid() && entry.validationError() != null) {
            drawText(pose, entry.validationError(), leftX, sy + 1, p.invalidRgb(), p);
            sy += LINE_HEIGHT + 2;
        }

        // Expanded inline explanation drawer
        if (entry.expanded()) {
            int drawerY = sy + 3;
            int drawerH = row.detailLines.size() * LINE_HEIGHT + LINE_HEIGHT + 10;
            fill(pose, contentX + 8, drawerY, contentX + contentW - 8, drawerY + drawerH, p.expandedBgArgb());
            fill(pose, contentX + 8, drawerY, contentX + 10, drawerY + drawerH, VaultUiTheme.opaque(p.sectionAccentRgb()));
            int dy = drawerY + 4;
            for (FormattedCharSequence line : row.detailLines) {
                drawSeq(pose, line, contentX + 15, dy, p.tooltipTextRgb(), p);
                dy += LINE_HEIGHT;
            }
            String meta = entry.dottedKey()
                    + "  |  " + I18n.get("vhaccelerator.config.meta.default", formatDefault(entry))
                    + (entry.rangeHint().isEmpty()
                            ? ""
                            : "  |  " + I18n.get("vhaccelerator.config.meta.range", entry.rangeHint()));
            String trimmedMeta = font.plainSubstrByWidth(meta, Math.max(40, contentW - 28));
            drawText(pose, trimmedMeta, contentX + 15, dy + 2, p.summaryRgb(), p);
        }

        // Control widget on the right
        renderSettingControl(pose, entry, ry, mouseX, mouseY, partialTick, p);

        // Per-row Reset button when value differs from default or is invalid
        if (entry.isModifiedFromDefault()) {
            Rect reset = resetButtonRect(contentX, ry);
            VaultUiTheme.drawVaultButton(pose, font, reset.x, reset.y, reset.w, reset.h,
                    I18n.get("vhaccelerator.config.button.reset_row"),
                    reset.contains(mouseX, mouseY), false, p);
        }
    }

    private void renderSettingControl(
            PoseStack pose,
            SettingEntry entry,
            int ry,
            int mouseX,
            int mouseY,
            float partialTick,
            VaultUiTheme.Palette p
    ) {
        Rect area = widgetAreaRect(contentX, ry);
        ValueType type = entry.valueType();
        if (type == ValueType.BOOLEAN) {
            int toggleW = 58;
            int toggleX = area.x + area.w - toggleW;
            boolean hovered = area.contains(mouseX, mouseY);
            VaultUiTheme.drawPillToggle(
                    pose, font, toggleX, area.y, toggleW, area.h,
                    Boolean.TRUE.equals(entry.currentValue()), hovered, p
            );
            return;
        }
        if (type == ValueType.ENUM) {
            boolean hovered = area.contains(mouseX, mouseY);
            VaultUiTheme.drawVaultButton(
                    pose, font, area.x, area.y, area.w, area.h,
                    entry.formattedValue(I18n::get), hovered, false, p
            );
            return;
        }
        if (entry.hasSlider()) {
            Rect slider = sliderRect(contentX, ry);
            boolean sliderHover = slider.contains(mouseX, mouseY) || draggingSliderEntry == entry;
            VaultUiTheme.drawSlider(
                    pose, font, slider.x, slider.y, slider.w, slider.h,
                    entry.sliderFraction(), entry.formattedValue(I18n::get), sliderHover, p
            );
        }
        if (entry.hasTextBox()) {
            Rect box = textBoxRectFor(entry, contentX, ry);
            VaultUiTheme.drawInsetPanel(pose, box.x, box.y, box.w, box.h, p);
            boolean focused = activeFieldEntry == entry && activeFieldBox != null && activeFieldBox.isVisible();
            if (entry.invalid()) {
                drawBorderOutline(pose, box.x, box.y, box.w, box.h, VaultUiTheme.opaque(p.invalidRgb()));
            } else if (focused) {
                drawBorderOutline(pose, box.x, box.y, box.w, box.h, VaultUiTheme.opaque(p.sectionAccentRgb()));
            }
            if (focused) {
                activeFieldBox.setTextColor(entry.invalid() ? p.invalidRgb() : p.labelRgb());
                activeFieldBox.render(pose, mouseX, mouseY, partialTick);
            } else {
                String draft = font.plainSubstrByWidth(entry.textDraft(), Math.max(12, box.w - 8));
                int color = entry.invalid() ? p.invalidRgb() : p.labelRgb();
                drawText(pose, draft, box.x + 4, box.y + 5, color, p);
            }
        }
    }

    private void renderFooter(PoseStack pose, int mouseX, int mouseY, VaultUiTheme.Palette p) {
        String defText = I18n.get(state.connected()
                ? "vhaccelerator.config.button.local_default"
                : "vhaccelerator.config.button.default");
        String expText = I18n.get(state.connected()
                ? "vhaccelerator.config.button.local_experimental"
                : "vhaccelerator.config.button.experimental");
        String bugText = I18n.get("vhaccelerator.config.button.report_bug");
        String cancelText = I18n.get("gui.cancel");
        String saveText = I18n.get("vhaccelerator.config.button.save_close");

        boolean invalid = state.hasInvalidEntries();

        VaultUiTheme.drawVaultButton(pose, font, btnDefaults.x, btnDefaults.y, btnDefaults.w, btnDefaults.h,
                defText, btnDefaults.contains(mouseX, mouseY), false, p);
        VaultUiTheme.drawVaultButton(pose, font, btnExperimental.x, btnExperimental.y, btnExperimental.w, btnExperimental.h,
                expText, btnExperimental.contains(mouseX, mouseY), false, p);
        VaultUiTheme.drawVaultButton(pose, font, btnBugReport.x, btnBugReport.y, btnBugReport.w, btnBugReport.h,
                bugText, btnBugReport.contains(mouseX, mouseY), false, p);
        VaultUiTheme.drawVaultButton(pose, font, btnCancel.x, btnCancel.y, btnCancel.w, btnCancel.h,
                cancelText, btnCancel.contains(mouseX, mouseY), false, p);
        VaultUiTheme.drawVaultButton(pose, font, btnSave.x, btnSave.y, btnSave.w, btnSave.h,
                saveText, !invalid && btnSave.contains(mouseX, mouseY), invalid, p);

        // Status hint in the middle gap between left and right button groups
        int statusLeft = btnBugReport.x + btnBugReport.w + 8;
        int statusRight = btnCancel.x - 8;
        int availStatus = statusRight - statusLeft;
        if (availStatus >= 48) {
            String status = null;
            int statusColor = p.summaryRgb();
            if (invalid) {
                status = I18n.get("vhaccelerator.config.status.invalid", state.invalidCount());
                statusColor = p.invalidRgb();
            } else if (state.isDirty()) {
                int dirty = state.dirtyCount();
                status = dirty == 1
                        ? I18n.get("vhaccelerator.config.status.unsaved_one")
                        : I18n.get("vhaccelerator.config.status.unsaved_many", dirty);
                statusColor = p.changedAccentRgb();
            }
            if (status != null) {
                String trimmed = font.plainSubstrByWidth(status, availStatus);
                int sx = statusLeft + (availStatus - font.width(trimmed)) / 2;
                drawText(pose, trimmed, sx, footerY + 6, statusColor, p);
            }
        }
    }

    private void drawCardFrame(
            PoseStack pose,
            int x,
            int y,
            int w,
            int h,
            boolean hovered,
            boolean invalid,
            VaultUiTheme.Palette p
    ) {
        int border = invalid ? VaultUiTheme.opaque(p.invalidRgb()) : p.outlineArgb();
        fill(pose, x, y, x + w, y + h, border);
        fill(pose, x + 1, y + 1, x + w - 1, y + h - 1, p.panelArgb());
        if (!invalid) {
            fill(pose, x + 1, y + 1, x + w - 2, y + 2, p.lightEdgeArgb());
            fill(pose, x + 2, y + h - 2, x + w - 1, y + h - 1, p.shadowArgb());
        }
        if (hovered) {
            fill(pose, x + 1, y + 1, x + w - 1, y + h - 1, p.rowHoverArgb());
        }
    }

    private void drawBorderOutline(PoseStack pose, int x, int y, int w, int h, int argb) {
        fill(pose, x, y, x + w, y + 1, argb);
        fill(pose, x, y + h - 1, x + w, y + h, argb);
        fill(pose, x, y, x + 1, y + h, argb);
        fill(pose, x + w - 1, y, x + w, y + h, argb);
    }

    private void drawText(PoseStack pose, String text, int x, int y, int rgb, VaultUiTheme.Palette p) {
        if (p.light()) {
            font.draw(pose, text, x, y, rgb);
        } else {
            font.drawShadow(pose, text, x, y, rgb);
        }
    }

    private void drawSeq(PoseStack pose, FormattedCharSequence seq, int x, int y, int rgb, VaultUiTheme.Palette p) {
        if (p.light()) {
            font.draw(pose, seq, x, y, rgb);
        } else {
            font.drawShadow(pose, seq, x, y, rgb);
        }
    }

    private String formatDefault(SettingEntry entry) {
        Object def = entry.defaultValue();
        if (def instanceof Boolean b) {
            return I18n.get(b ? "options.on" : "options.off");
        }
        if (def instanceof Enum<?> constant) {
            return I18n.get(VaultSettingsState.enumKey(constant));
        }
        return VaultSettingsState.formatNumericOrString(def);
    }

    private static boolean forwardClickClamped(EditBox box, double mouseX, double mouseY, int button) {
        double cx = Mth.clamp(mouseX, box.x, box.x + Math.max(1, box.getWidth()) - 1);
        double cy = Mth.clamp(mouseY, box.y, box.y + Math.max(1, box.getHeight()) - 1);
        return box.mouseClicked(cx, cy, button);
    }

    private void enableListScissor() {
        Window window = minecraft.getWindow();
        double scale = window.getGuiScale();
        int sx = Math.max(0, (int) Math.floor((listX + 1) * scale));
        int sy = Math.max(0, (int) Math.floor(window.getHeight() - (listY + listH - 1) * scale));
        int sw = Math.max(0, (int) Math.ceil((listW - 2) * scale));
        int sh = Math.max(0, (int) Math.ceil((listH - 2) * scale));
        RenderSystem.enableScissor(sx, sy, sw, sh);
    }

    private void renderUpdateTooltip(PoseStack pose, int mouseX, int mouseY, VaultUiTheme.Palette p) {
        UpdateNotice notice = hoveredUpdateNotice;
        if (notice == null) {
            return;
        }
        boolean critical = notice.severity() == UpdateNotice.Severity.CRITICAL;
        int headerRgb = VaultUiTheme.updateAccentRgb(critical, p);
        String header = I18n.get(
                critical ? "vhaccelerator.config.update.tooltip.critical" : "vhaccelerator.config.update.tooltip.normal",
                notice.targetVersion()
        );
        List<FormattedCharSequence> body = notice.message().isBlank()
                ? List.of()
                : font.split(new TextComponent(notice.message()), 260);
        String hint = UpdateNoticeService.isSafeDownloadUrl(notice.downloadUrl())
                ? I18n.get("vhaccelerator.config.update.tooltip.click")
                : null;
        int hintRgb = p.light() ? 0x1A6B8A : 0x55FFFF;
        VaultUiTheme.drawTooltipBox(
                pose, font, mouseX, mouseY, panelX, panelY, panelW, panelH,
                header, headerRgb, body, hint, hintRgb, p
        );
    }

    private String fitPillText(String text, int maxTextWidth) {
        if (maxTextWidth <= 0) {
            return "";
        }
        if (font.width(text) <= maxTextWidth) {
            return text;
        }
        String ellipsis = "...";
        int ellipsisW = font.width(ellipsis);
        if (maxTextWidth <= ellipsisW) {
            return font.plainSubstrByWidth(text, maxTextWidth);
        }
        return font.plainSubstrByWidth(text, maxTextWidth - ellipsisW) + ellipsis;
    }

    static String formatUpdateBadgeLabel(
            UpdateNotice notice,
            java.util.function.BiFunction<String, Object[], String> translator
    ) {
        String key = notice.severity() == UpdateNotice.Severity.CRITICAL
                ? "vhaccelerator.config.update.badge.critical"
                : "vhaccelerator.config.update.badge.normal";
        String base = translator.apply(key, new Object[] {notice.targetVersion()});
        if (notice.message() != null && !notice.message().isBlank()) {
            return base + " - " + notice.message().trim();
        }
        return base;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Clickable title-bar update badge -> confirm & open CurseForge download page
        if (button == 0 && updateBadgeRect != null && updateBadgeRect.contains(mouseX, mouseY)) {
            UpdateNotice notice = UpdateNoticeService.currentNotice();
            if (notice != null && UpdateNoticeService.isSafeDownloadUrl(notice.downloadUrl())) {
                VaultDialogs.playClick();
                clearActiveField();
                if (searchBox != null && searchBox.isFocused()) {
                    searchBox.setFocus(false);
                }
                String url = notice.downloadUrl();
                minecraft.setScreen(new ConfirmLinkScreen(confirmed -> {
                    if (confirmed) {
                        Util.getPlatform().openUri(url);
                    }
                    minecraft.setScreen(this);
                }, url, true));
                return true;
            }
        }

        // Clear search 'x' button
        if (button == 0 && state.isSearching() && VaultDialogs.hit(mouseX, mouseY, clearBtnX, clearBtnY, 15, 16)) {
            VaultDialogs.playClick();
            searchBox.setValue("");
            searchBox.setFocus(false);
            return true;
        }

        // Search box click (clamp into inner EditBox bounds so padding clicks never un-focus)
        if (VaultDialogs.hit(mouseX, mouseY, searchX, searchY, searchW, searchH)) {
            clearActiveField();
            searchBox.setFocus(true);
            forwardClickClamped(searchBox, mouseX, mouseY, button);
            return true;
        } else if (searchBox != null && searchBox.isFocused()) {
            searchBox.setFocus(false);
        }

        // Category tabs
        if (button == 0) {
            for (TabRect tab : tabRects) {
                if (tab.contains(mouseX, mouseY)) {
                    VaultDialogs.playClick();
                    clearActiveField();
                    if (state.isSearching()) {
                        searchBox.setValue("");
                    }
                    state.selectCategory(tab.category);
                    scrollOffset = 0.0;
                    rebuildRows();
                    return true;
                }
            }
        }

        // Footer buttons
        if (button == 0) {
            if (btnDefaults.contains(mouseX, mouseY)) {
                VaultDialogs.playClick();
                confirmDefaults();
                return true;
            }
            if (btnExperimental.contains(mouseX, mouseY)) {
                VaultDialogs.playClick();
                confirmExperimental();
                return true;
            }
            if (btnBugReport.contains(mouseX, mouseY)) {
                VaultDialogs.playClick();
                showOwned(new BugReportScreen(this));
                return true;
            }
            if (btnCancel.contains(mouseX, mouseY)) {
                VaultDialogs.playClick();
                handleCancel();
                return true;
            }
            if (btnSave.contains(mouseX, mouseY) && !state.hasInvalidEntries()) {
                VaultDialogs.playClick();
                saveAndClose();
                return true;
            }
        }

        // Scrollbar drag or track jump
        if (button == 0 && maxScroll > 0
                && VaultDialogs.hit(mouseX, mouseY, scrollbarX - 2, listY + 3, SCROLLBAR_WIDTH + 4, listH - 6)) {
            draggingScrollbar = true;
            scrollbarDragStartY = mouseY;
            scrollbarDragStartOffset = scrollOffset;
            double trackH = Math.max(1, listH - 6);
            double fraction = Mth.clamp((mouseY - (listY + 3)) / trackH, 0.0, 1.0);
            scrollOffset = Mth.clamp(fraction * maxScroll, 0.0, maxScroll);
            scrollbarDragStartOffset = scrollOffset;
            syncActiveFieldBounds();
            return true;
        }

        // Rows inside the scrollable viewport
        if (VaultDialogs.hit(mouseX, mouseY, listX + 1, listY + 1, listW - 2, listH - 2)) {
            int scrollPx = (int) Math.round(scrollOffset);
            for (RowItem row : rows) {
                int ry = listY + row.y - scrollPx;
                if (mouseY < ry || mouseY >= ry + row.height) {
                    continue;
                }
                if (row.kind == RowKind.LIGHTSPEED_NOTICE && button == 0) {
                    if (isNoticeCardHit(mouseX, mouseY, contentX, contentW, ry, row.height)) {
                        clearActiveField();
                        VaultDialogs.playClick();
                        state.toggleLightspeedNoticeExpanded();
                        rebuildRows();
                        return true;
                    }
                    continue;
                }
                if (row.kind == RowKind.SERVER_INFO && button == 0) {
                    VaultDialogs.playClick();
                    serverInfoExpanded = !serverInfoExpanded;
                    rebuildRows();
                    return true;
                }
                if (row.kind == RowKind.SERVER_ACTIONS && button == 0) {
                    Rect[] btns = serverActionButtonRects(ry);
                    if (btns[0].contains(mouseX, mouseY)) {
                        VaultDialogs.playClick();
                        confirmServerPreset(false);
                        return true;
                    }
                    if (btns[1].contains(mouseX, mouseY)) {
                        VaultDialogs.playClick();
                        confirmServerPreset(true);
                        return true;
                    }
                    return true;
                }
                if (row.kind == RowKind.BUG_REPORT && button == 0) {
                    if (bugReportCardButtonRect(ry).contains(mouseX, mouseY)) {
                        VaultDialogs.playClick();
                        showOwned(new BugReportScreen(this));
                        return true;
                    }
                    VaultDialogs.playClick();
                    bugReportExpanded = !bugReportExpanded;
                    rebuildRows();
                    return true;
                }
                if (row.kind == RowKind.SETTING) {
                    return handleSettingRowClick(row.entry, ry, mouseX, mouseY, button);
                }
            }
        }

        clearActiveField();
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean handleSettingRowClick(SettingEntry entry, int ry, double mouseX, double mouseY, int button) {
        // Per-row Reset button
        if (button == 0 && entry.isModifiedFromDefault() && resetButtonRect(contentX, ry).contains(mouseX, mouseY)) {
            VaultDialogs.playClick();
            boolean wasInvalid = entry.invalid();
            entry.resetToDefault();
            if (activeFieldEntry == entry) {
                updatingFieldBox = true;
                try {
                    activeFieldBox.setValue(entry.textDraft());
                } finally {
                    updatingFieldBox = false;
                }
            }
            if (wasInvalid) {
                rebuildRows();
                syncActiveFieldBounds();
            }
            return true;
        }

        Rect widgetArea = widgetAreaRect(contentX, ry);
        if (entry.valueType() == ValueType.BOOLEAN && button == 0 && widgetArea.contains(mouseX, mouseY)) {
            clearActiveField();
            VaultDialogs.playClick();
            entry.toggleBoolean();
            return true;
        }
        if (entry.valueType() == ValueType.ENUM && (button == 0 || button == 1) && widgetArea.contains(mouseX, mouseY)) {
            clearActiveField();
            VaultDialogs.playClick();
            int dir = (button == 1 || hasShiftDown()) ? -1 : 1;
            entry.cycleEnum(dir);
            return true;
        }
        if (entry.hasSlider() && button == 0) {
            Rect slider = sliderRect(contentX, ry);
            if (slider.contains(mouseX, mouseY)) {
                VaultDialogs.playClick();
                draggingSliderEntry = entry;
                draggingSliderX = slider.x;
                draggingSliderW = slider.w;
                updateDraggedSlider(mouseX);
                return true;
            }
        }
        if (entry.hasTextBox() && button == 0) {
            Rect box = textBoxRectFor(entry, contentX, ry);
            if (box.contains(mouseX, mouseY)) {
                if (activeFieldEntry != entry) {
                    focusField(entry);
                }
                forwardClickClamped(activeFieldBox, mouseX, mouseY, button);
                return true;
            }
        }

        // Clicking anywhere else on the card toggles its inline description drawer
        if (button == 0) {
            clearActiveField();
            VaultDialogs.playClick();
            entry.toggleExpanded();
            rebuildRows();
            return true;
        }
        return false;
    }

    private void updateDraggedSlider(double mouseX) {
        if (draggingSliderEntry == null || draggingSliderW <= 2) {
            return;
        }
        double fraction = (mouseX - (draggingSliderX + 1)) / (double) (draggingSliderW - 2);
        boolean wasInvalid = draggingSliderEntry.invalid();
        draggingSliderEntry.setFromSliderFraction(fraction);
        if (activeFieldEntry == draggingSliderEntry && activeFieldBox != null) {
            updatingFieldBox = true;
            try {
                activeFieldBox.setValue(draggingSliderEntry.textDraft());
            } finally {
                updatingFieldBox = false;
            }
        }
        if (wasInvalid) {
            rebuildRows();
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && draggingSliderEntry != null) {
            updateDraggedSlider(mouseX);
            return true;
        }
        if (button == 0 && draggingScrollbar && maxScroll > 0) {
            int trackH = Math.max(1, listH - 6);
            int thumbH = Math.max(20, (int) Math.round(trackH * (listH / (double) Math.max(1, totalContentHeight))));
            int travel = Math.max(1, trackH - thumbH);
            double deltaRatio = (mouseY - scrollbarDragStartY) / (double) travel;
            scrollOffset = Mth.clamp(scrollbarDragStartOffset + deltaRatio * maxScroll, 0.0, maxScroll);
            syncActiveFieldBounds();
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingScrollbar = false;
        draggingSliderEntry = null;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (maxScroll > 0 && VaultDialogs.hit(mouseX, mouseY, listX, listY, listW, listH)) {
            scrollOffset = Mth.clamp(scrollOffset - delta * 28.0, 0.0, maxScroll);
            syncActiveFieldBounds();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Ctrl+F focuses search bar
        if (keyCode == 70 && hasControlDown()) {
            clearActiveField();
            searchBox.setFocus(true);
            return true;
        }
        if (keyCode == 256) { // ESC
            if (activeFieldEntry != null) {
                clearActiveField();
                return true;
            }
            if (searchBox != null && searchBox.isFocused() && state.isSearching()) {
                searchBox.setValue("");
                searchBox.setFocus(false);
                return true;
            }
            handleCancel();
            return true;
        }
        if ((keyCode == 257 || keyCode == 335) && activeFieldEntry != null) {
            clearActiveField();
            return true;
        }
        if (activeFieldEntry != null && activeFieldBox != null && activeFieldBox.isVisible()) {
            if (activeFieldBox.keyPressed(keyCode, scanCode, modifiers) || activeFieldBox.canConsumeInput()) {
                return true;
            }
        }
        if (searchBox != null && searchBox.isFocused()) {
            if (searchBox.keyPressed(keyCode, scanCode, modifiers) || searchBox.canConsumeInput()) {
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (activeFieldEntry != null && activeFieldBox != null && activeFieldBox.isVisible()) {
            if (activeFieldBox.charTyped(codePoint, modifiers)) {
                return true;
            }
        }
        if (searchBox != null && searchBox.isFocused()) {
            if (searchBox.charTyped(codePoint, modifiers)) {
                return true;
            }
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public void onClose() {
        handleCancel();
    }

    private void handleCancel() {
        if (!state.isDirty()) {
            minecraft.setScreen(parent);
            return;
        }
        showOwned(new VaultDialogs.ConfirmDialog(
                new TranslatableComponent("vhaccelerator.config.dialog.discard.title"),
                new TranslatableComponent("vhaccelerator.config.dialog.discard.message"),
                I18n.get("vhaccelerator.config.dialog.discard.confirm"),
                I18n.get("gui.cancel"),
                confirmed -> {
                    if (confirmed) {
                        minecraft.setScreen(parent);
                    } else {
                        minecraft.setScreen(this);
                    }
                }
        ));
    }

    private void saveAndClose() {
        if (state.hasInvalidEntries()) {
            return;
        }
        Map<Setting, Object> localChanges = state.dirtyLocalChanges();
        List<Setting> localRestarts = localChanges.isEmpty() ? List.of() : ConfigSettingStore.apply(localChanges);
        Map<String, Object> serverChanges = state.dirtyServerChanges();
        if (!serverChanges.isEmpty()) {
            saveServer(serverChanges, parent, localRestarts, state.serverSession(), false);
        } else if (!localRestarts.isEmpty()) {
            showRestartNotice(localRestarts, parent);
        } else {
            minecraft.setScreen(parent);
        }
    }

    private Component withDirtyWarning(Component baseMessage) {
        if (!state.isDirty()) {
            return baseMessage;
        }
        return baseMessage.copy()
                .append("\n\n")
                .append(new TranslatableComponent("vhaccelerator.config.dialog.unsaved_overwrite_warning"));
    }

    private void confirmDefaults() {
        showOwned(new VaultDialogs.ConfirmDialog(
                new TranslatableComponent("vhaccelerator.config.dialog.default.title"),
                withDirtyWarning(new TranslatableComponent(state.connected()
                        ? "vhaccelerator.config.server.local_defaults"
                        : "vhaccelerator.config.dialog.default.message")),
                confirmed -> {
                    if (!confirmed) {
                        minecraft.setScreen(this);
                        return;
                    }
                    applyAndReopen(state.localDefaultValues());
                }
        ));
    }

    private void confirmExperimental() {
        List<Setting> changes = state.localExperimentalTargets();
        if (changes.isEmpty()) {
            showOwned(new VaultDialogs.AlertDialog(
                    new TranslatableComponent("vhaccelerator.config.dialog.experimental.title"),
                    new TranslatableComponent("vhaccelerator.config.dialog.experimental.none"),
                    () -> minecraft.setScreen(this)
            ));
            return;
        }
        Map<Setting, Object> values = new LinkedHashMap<>();
        changes.forEach(setting -> values.put(setting, Boolean.TRUE));
        showOwned(new VaultDialogs.ConfirmDialog(
                new TranslatableComponent("vhaccelerator.config.dialog.experimental.title"),
                withDirtyWarning(new TranslatableComponent(
                        "vhaccelerator.config.dialog.experimental.message", formatSettingList(changes))),
                confirmed -> {
                    if (!confirmed) {
                        minecraft.setScreen(this);
                        return;
                    }
                    applyAndReopen(values);
                }
        ));
    }

    private void confirmServerPreset(boolean experimental) {
        Map<String, Object> changes = state.serverPresetChanges(experimental);
        List<Setting> affected = ConfigSettingCatalog.serverSettings().stream()
                .filter(setting -> changes.containsKey(String.join(".", setting.path())))
                .toList();
        showOwned(new VaultDialogs.ConfirmDialog(
                new TranslatableComponent("vhaccelerator.config.server." + (experimental ? "experimental" : "defaults")),
                withDirtyWarning(new TranslatableComponent(
                        "vhaccelerator.config.server." + (experimental ? "confirm_experimental" : "confirm_defaults"),
                        changes.size(),
                        formatSettingList(affected)
                )),
                confirmed -> {
                    if (confirmed) {
                        saveServer(changes, parent, List.of(), state.serverSession(), true);
                    } else {
                        minecraft.setScreen(this);
                    }
                }
        ));
    }

    private void applyAndReopen(Map<Setting, Object> values) {
        List<Setting> restart = ConfigSettingStore.apply(values);
        Screen fresh = ScreenScale.own(create(parent));
        if (restart.isEmpty()) {
            minecraft.setScreen(fresh);
        } else {
            showRestartNotice(restart, fresh);
        }
    }

    private void saveServer(
            Map<String, Object> changes,
            Screen returnTarget,
            List<Setting> localRestarts,
            Object session,
            boolean reopenSettingsAfter
    ) {
        final VaultDialogs.ServerLoadingScreen[] waitingHolder = new VaultDialogs.ServerLoadingScreen[1];
        waitingHolder[0] = new VaultDialogs.ServerLoadingScreen(
                returnTarget,
                new TranslatableComponent(Category.REMOTE_SERVER.translationKey()),
                new TranslatableComponent("vhaccelerator.config.server.saving"),
                () -> ServerSettingsClient.requestFor(session, changes, result -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.screen != waitingHolder[0]) {
                        return;
                    }
                    String statusKey = result.status() == ServerSettingsService.Status.OK
                            ? (result.restartKeys().isEmpty() ? "saved" : "saved_restart")
                            : result.status() == ServerSettingsService.Status.UNAVAILABLE
                                    ? "unconfirmed"
                                    : result.status().name().toLowerCase(Locale.ROOT);
                    List<Setting> serverRestarts = ConfigSettingCatalog.serverSettings().stream()
                            .filter(setting -> result.restartKeys().contains(String.join(".", setting.path())))
                            .toList();
                    showOwned(new VaultDialogs.AlertDialog(
                            new TranslatableComponent(Category.REMOTE_SERVER.translationKey()),
                            new TranslatableComponent(
                                    "vhaccelerator.config.server." + statusKey,
                                    result.restartKeys().size(),
                                    formatSettingList(serverRestarts)
                            ),
                            () -> {
                                Screen next = reopenSettingsAfter
                                        ? ScreenScale.own(create(returnTarget))
                                        : returnTarget;
                                if (localRestarts.isEmpty()) {
                                    mc.setScreen(next);
                                } else {
                                    showRestartNotice(localRestarts, next);
                                }
                            }
                    ));
                }),
                false
        );
        showOwned(waitingHolder[0]);
    }

    private void showRestartNotice(List<Setting> restart, Screen next) {
        showOwned(new VaultDialogs.AlertDialog(
                new TranslatableComponent("vhaccelerator.config.dialog.restart.title"),
                new TranslatableComponent("vhaccelerator.config.dialog.restart.message", formatSettingList(restart)),
                () -> Minecraft.getInstance().setScreen(next)
        ));
    }

    private static void showOwned(Screen screen) {
        Minecraft.getInstance().setScreen(ScreenScale.own(screen));
    }

    private static Component formatSettingList(List<Setting> settings) {
        MutableComponent text = new TextComponent("");
        int shown = settings.size() > MAX_LISTED ? MAX_LISTED - 1 : settings.size();
        for (int i = 0; i < shown; i++) {
            if (i > 0) {
                text.append("\n");
            }
            text.append(new TextComponent("- "))
                    .append(new TranslatableComponent(settings.get(i).labelKey()));
        }
        if (shown < settings.size()) {
            text.append("\n").append(new TranslatableComponent("vhaccelerator.config.dialog.more", settings.size() - shown));
        }
        return text;
    }

    private static String resolveModVersion() {
        try {
            return ModList.get().getModContainerById(VHAccelerator.MOD_ID)
                    .map(c -> c.getModInfo().getVersion().toString())
                    .orElse("");
        } catch (Throwable ignored) {
            return "";
        }
    }
}
