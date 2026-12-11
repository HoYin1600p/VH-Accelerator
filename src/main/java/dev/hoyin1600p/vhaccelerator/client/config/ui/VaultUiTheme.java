package dev.hoyin1600p.vhaccelerator.client.config.ui;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.resources.language.I18n;

/**
 * Vault Hunters-aligned visual theme and drawing helpers with zero compile-time dependency on
 * {@code the_vault}.
 *
 * <p>When Vault Hunters 3.22+ is installed, reflectively reads the player's active
 * {@code ModOptions.GUI_STYLE} palette (Normal, Dark, Slate, Warm, Deep, Soft, Rose, Blossom) and
 * wraps screen rendering in {@code GuiStyleColours.drawWithOwnColours(Runnable)} so Vault's global
 * screen-recolouring hooks never tint our colours a second time. Falls back cleanly to Vault's
 * Dark/Slate palette when Vault is absent or older than 3.22.</p>
 */
public final class VaultUiTheme {
    /** Vanilla light palette used when Vault's {@code GuiStyle.NORMAL} is active ({@code palette == null}). */
    public static final Palette VANILLA_LIGHT = new Palette(
            0xC6C6C6, 0x8B8B8B, 0xFFFFFF, 0x555555, 0x373737, 0x000000,
            0x3F3F3F, 0x555555, true
    );

    /** Fallback Vault Dark/Slate palette used when {@code the_vault} is absent or older than 3.22. */
    public static final Palette FALLBACK_DARK = new Palette(
            0x3C3C3C, 0x262626, 0x5A5A5A, 0x1C1C1C, 0x141414, 0x000000,
            0xE0E0E0, 0xA8A8A8, false
    );

    private static final Hooks HOOKS = resolveHooks();

    private VaultUiTheme() {
    }

    public record Palette(
            int panel,
            int slot,
            int lightEdge,
            int shadow,
            int slotShadow,
            int outline,
            int titleText,
            int mutedText,
            boolean light
    ) {
        public int panelArgb() {
            return opaque(panel);
        }

        public int slotArgb() {
            return opaque(slot);
        }

        public int lightEdgeArgb() {
            return opaque(lightEdge);
        }

        public int shadowArgb() {
            return opaque(shadow);
        }

        public int slotShadowArgb() {
            return opaque(slotShadow);
        }

        public int outlineArgb() {
            return opaque(outline);
        }

        public int titleTextRgb() {
            return titleText & 0xFFFFFF;
        }

        public int labelRgb() {
            return light ? 0x1F1F1F : 0xFFFFFF;
        }

        public int summaryRgb() {
            return light ? 0x4A4A4A : (mutedText & 0xFFFFFF);
        }

        public int tooltipTextRgb() {
            return light ? 0x2B2B2B : 0xD8D8D8;
        }

        public int sectionAccentRgb() {
            return light ? 0x8C5300 : 0xFFAA00;
        }

        public int changedAccentRgb() {
            return light ? 0x7A5600 : 0xFFFF55;
        }

        public int restartBadgeRgb() {
            return light ? 0x9C5700 : 0xFFAA00;
        }

        public int invalidRgb() {
            return light ? 0xB82020 : 0xFF5555;
        }

        public int rowHoverArgb() {
            return light ? 0x1F000000 : 0x22FFFFFF;
        }

        public int expandedBgArgb() {
            return light ? blend(slot, panel, 0.45f) : blend(slotShadow, slot, 0.45f);
        }

        public int tabInactiveArgb() {
            return blend(shadow, panel, 0.35f);
        }

        public int tabHoverArgb() {
            return blend(panel, lightEdge, 0.25f);
        }

        public int buttonFillArgb(boolean hovered, boolean disabled) {
            if (disabled) {
                return blend(shadow, slot, 0.5f);
            }
            return hovered ? blend(panel, lightEdge, 0.32f) : blend(panel, slot, 0.22f);
        }

        public int toggleTrackArgb(boolean on, boolean hovered) {
            if (on) {
                return hovered ? 0xFF4FB858 : 0xFF3DA346;
            }
            return hovered ? blend(slot, lightEdge, 0.25f) : opaque(slotShadow);
        }

        public int sliderFillArgb(boolean hovered) {
            return hovered ? 0xFFE6A82E : 0xFFCC8E1E;
        }

        public int ruleArgb() {
            return light ? 0x55555555 : 0x55AAAAAA;
        }
    }

    /** Resolves the live Vault Hunters palette if available, otherwise falls back cleanly. */
    public static Palette currentPalette() {
        return HOOKS.readCurrentPalette();
    }

    /**
     * Runs {@code drawAction} inside Vault's {@code GuiStyleColours.drawWithOwnColours(Runnable)}
     * when present so Vault's global screen hooks never double-recolour text or fills.
     *
     * <p>Exceptions thrown by {@code drawAction} itself always propagate without re-running
     * {@code drawAction}. Only failures in the reflective hook invocation before {@code drawAction}
     * starts fall back to direct execution (and disable the broken hook for future frames).</p>
     */
    public static void drawWithOwnColours(Runnable drawAction) {
        invokeDrawWithOwnColours(HOOKS, drawAction);
    }

    static void invokeDrawWithOwnColours(Hooks hooks, Runnable drawAction) {
        if (hooks != null && hooks.drawWithOwnColours() != null && !hooks.isDrawHookFailed()) {
            boolean[] ran = new boolean[1];
            Runnable guarded = () -> {
                ran[0] = true;
                drawAction.run();
            };
            try {
                hooks.drawWithOwnColours().invokeExact(guarded);
                return;
            } catch (Throwable failure) {
                if (ran[0]) {
                    if (failure instanceof RuntimeException re) {
                        throw re;
                    }
                    if (failure instanceof Error err) {
                        throw err;
                    }
                    throw new RuntimeException(failure);
                }
                hooks.markDrawHookFailed();
            }
        }
        drawAction.run();
    }

    static boolean hasDrawWithOwnColoursHook() {
        return HOOKS.drawWithOwnColours() != null;
    }

    public static void drawBeveledPanel(PoseStack pose, int x, int y, int w, int h, Palette p) {
        GuiComponent.fill(pose, x, y, x + w, y + h, p.outlineArgb());
        GuiComponent.fill(pose, x + 1, y + 1, x + w - 1, y + h - 1, p.panelArgb());
        GuiComponent.fill(pose, x + 1, y + 1, x + w - 2, y + 2, p.lightEdgeArgb());
        GuiComponent.fill(pose, x + 1, y + 1, x + 2, y + h - 2, p.lightEdgeArgb());
        GuiComponent.fill(pose, x + 2, y + h - 2, x + w - 1, y + h - 1, p.shadowArgb());
        GuiComponent.fill(pose, x + w - 2, y + 2, x + w - 1, y + h - 1, p.shadowArgb());
    }

    public static void drawInsetPanel(PoseStack pose, int x, int y, int w, int h, Palette p) {
        GuiComponent.fill(pose, x, y, x + w, y + h, p.slotShadowArgb());
        GuiComponent.fill(pose, x + 1, y + 1, x + w - 1, y + h - 1, p.slotArgb());
        GuiComponent.fill(pose, x + 1, y + h - 1, x + w, y + h, p.lightEdgeArgb());
        GuiComponent.fill(pose, x + w - 1, y + 1, x + w, y + h, p.lightEdgeArgb());
    }

    public static void drawVaultButton(
            PoseStack pose,
            Font font,
            int x,
            int y,
            int w,
            int h,
            String text,
            boolean hovered,
            boolean disabled,
            Palette p
    ) {
        GuiComponent.fill(pose, x, y, x + w, y + h, p.outlineArgb());
        GuiComponent.fill(pose, x + 1, y + 1, x + w - 1, y + h - 1, p.buttonFillArgb(hovered, disabled));
        if (!disabled) {
            GuiComponent.fill(pose, x + 1, y + 1, x + w - 2, y + 2, hovered ? 0x55FFFFFF : p.lightEdgeArgb());
            GuiComponent.fill(pose, x + 1, y + 1, x + 2, y + h - 2, hovered ? 0x44FFFFFF : p.lightEdgeArgb());
            GuiComponent.fill(pose, x + 2, y + h - 2, x + w - 1, y + h - 1, p.shadowArgb());
            GuiComponent.fill(pose, x + w - 2, y + 2, x + w - 1, y + h - 1, p.shadowArgb());
        }
        String trimmed = font.plainSubstrByWidth(text, Math.max(8, w - 8));
        int textWidth = font.width(trimmed);
        int tx = x + (w - textWidth) / 2;
        int ty = y + (h - 8) / 2;
        int color = disabled ? p.summaryRgb() : (hovered && !p.light() ? 0xFFFFA0 : p.labelRgb());
        if (p.light()) {
            font.draw(pose, trimmed, tx, ty, color);
        } else {
            font.drawShadow(pose, trimmed, tx, ty, color);
        }
    }

    public static void drawPillToggle(
            PoseStack pose,
            Font font,
            int x,
            int y,
            int w,
            int h,
            boolean value,
            boolean hovered,
            Palette p
    ) {
        // Vault-style pill toggle (18x9 track + 8px knob) accompanied by ON/OFF label on the right.
        int trackW = 24;
        int trackH = 11;
        int tx = x + 4;
        int ty = y + (h - trackH) / 2;
        GuiComponent.fill(pose, tx, ty, tx + trackW, ty + trackH, p.outlineArgb());
        GuiComponent.fill(pose, tx + 1, ty + 1, tx + trackW - 1, ty + trackH - 1, p.toggleTrackArgb(value, hovered));
        int knobW = 9;
        int knobX = value ? tx + trackW - knobW - 1 : tx + 1;
        GuiComponent.fill(pose, knobX, ty + 1, knobX + knobW, ty + trackH - 1, 0xFFF2F2F2);
        GuiComponent.fill(pose, knobX, ty + trackH - 2, knobX + knobW, ty + trackH - 1, 0xFFA0A0A0);

        String stateText = I18n.get(value ? "options.on" : "options.off");
        int stateColor = value ? (p.light() ? 0x1E7826 : 0x55FF55) : p.summaryRgb();
        int lx = tx + trackW + 6;
        int ly = y + (h - 8) / 2;
        if (p.light()) {
            font.draw(pose, stateText, lx, ly, stateColor);
        } else {
            font.drawShadow(pose, stateText, lx, ly, stateColor);
        }
    }

    public static void drawSlider(
            PoseStack pose,
            Font font,
            int x,
            int y,
            int w,
            int h,
            double fraction,
            String valueLabel,
            boolean hovered,
            Palette p
    ) {
        double clamped = Math.max(0.0, Math.min(1.0, fraction));
        GuiComponent.fill(pose, x, y, x + w, y + h, p.outlineArgb());
        GuiComponent.fill(pose, x + 1, y + 1, x + w - 1, y + h - 1, p.slotArgb());
        int fillW = (int) Math.round((w - 2) * clamped);
        if (fillW > 0) {
            GuiComponent.fill(pose, x + 1, y + 1, x + 1 + fillW, y + h - 1, p.sliderFillArgb(hovered));
        }
        int knobW = 6;
        int knobX = x + 1 + (int) Math.round((w - 2 - knobW) * clamped);
        GuiComponent.fill(pose, knobX, y + 1, knobX + knobW, y + h - 1, 0xFFEFEFEF);
        GuiComponent.fill(pose, knobX + knobW - 1, y + 1, knobX + knobW, y + h - 1, p.shadowArgb());

        int tw = font.width(valueLabel);
        int tx = x + (w - tw) / 2;
        int ty = y + (h - 8) / 2;
        font.drawShadow(pose, valueLabel, tx, ty, 0xFFFFFF);
    }

    public static void drawSlimScrollbar(
            PoseStack pose,
            int x,
            int y,
            int h,
            double scrollOffset,
            double maxScroll,
            int viewportHeight,
            int contentHeight,
            boolean hovered,
            Palette p
    ) {
        int barW = 7;
        GuiComponent.fill(pose, x, y, x + barW, y + h, p.slotShadowArgb());
        if (maxScroll <= 0 || contentHeight <= viewportHeight) {
            return;
        }
        int thumbH = Math.max(20, (int) Math.round(h * (viewportHeight / (double) contentHeight)));
        thumbH = Math.min(h, thumbH);
        int travel = Math.max(1, h - thumbH);
        int thumbY = y + (int) Math.round(travel * (scrollOffset / maxScroll));
        int thumbColor = hovered ? p.lightEdgeArgb() : blend(p.panel(), p.lightEdge(), 0.45f);
        GuiComponent.fill(pose, x + 1, thumbY, x + barW - 1, thumbY + thumbH, thumbColor);
    }

    public static void drawSectionHeader(PoseStack pose, Font font, int x, int y, int w, String title, Palette p) {
        int color = p.sectionAccentRgb();
        if (p.light()) {
            font.draw(pose, title, x, y, color);
        } else {
            font.drawShadow(pose, title, x, y, color);
        }
        int lineX = x + font.width(title) + 6;
        if (lineX < x + w) {
            GuiComponent.fill(pose, lineX, y + 4, x + w, y + 5, p.ruleArgb());
        }
    }

    public static int drawPillBadge(
            PoseStack pose,
            Font font,
            int x,
            int y,
            String text,
            int accentRgb,
            Palette p
    ) {
        return drawInteractivePillBadge(pose, font, x, y, text, accentRgb, false, p);
    }

    public static int drawInteractivePillBadge(
            PoseStack pose,
            Font font,
            int x,
            int y,
            String text,
            int accentRgb,
            boolean hovered,
            Palette p
    ) {
        int tw = font.width(text);
        int w = tw + 8;
        int h = 11;
        int border = hovered
                ? (p.light() ? opaque(accentRgb) : blend(accentRgb, 0xFFFFFF, 0.35f))
                : opaque(accentRgb);
        int bg = p.light()
                ? blend(p.panel(), accentRgb, hovered ? 0.28f : 0.16f)
                : blend(p.slotShadow(), accentRgb, hovered ? 0.38f : 0.24f);
        GuiComponent.fill(pose, x, y, x + w, y + h, border);
        GuiComponent.fill(pose, x + 1, y + 1, x + w - 1, y + h - 1, bg);
        int textRgb = hovered && !p.light()
                ? (blend(accentRgb, 0xFFFFFF, 0.20f) & 0xFFFFFF)
                : (accentRgb & 0xFFFFFF);
        if (p.light()) {
            font.draw(pose, text, x + 4, y + 2, textRgb);
        } else {
            font.drawShadow(pose, text, x + 4, y + 2, textRgb);
        }
        return w;
    }

    public static int updateAccentRgb(boolean critical, Palette p) {
        if (critical) {
            return p.light() ? 0xB82424 : 0xFF5555;
        }
        return p.light() ? 0x9E5800 : 0xFFAA00;
    }

    public static void drawTooltipBox(
            PoseStack pose,
            Font font,
            int mouseX,
            int mouseY,
            int boundsX,
            int boundsY,
            int boundsW,
            int boundsH,
            String header,
            int headerRgb,
            java.util.List<net.minecraft.util.FormattedCharSequence> bodyLines,
            String hint,
            int hintRgb,
            Palette p
    ) {
        int padX = 7;
        int padY = 6;
        int lineH = 10;
        int maxW = font.width(header);
        for (net.minecraft.util.FormattedCharSequence line : bodyLines) {
            maxW = Math.max(maxW, font.width(line));
        }
        if (hint != null && !hint.isEmpty()) {
            maxW = Math.max(maxW, font.width(hint));
        }
        int boxW = maxW + padX * 2;
        int lineCount = 1 + bodyLines.size() + (hint != null && !hint.isEmpty() ? 1 : 0);
        int gapExtras = (!bodyLines.isEmpty() ? 3 : 0) + (hint != null && !hint.isEmpty() ? 3 : 0);
        int boxH = padY * 2 + lineCount * lineH + gapExtras - 2;

        int bx = mouseX + 8;
        int by = mouseY + 12;
        if (bx + boxW > boundsX + boundsW - 4) {
            bx = boundsX + boundsW - 4 - boxW;
        }
        if (bx < boundsX + 4) {
            bx = boundsX + 4;
        }
        if (by + boxH > boundsY + boundsH - 4) {
            by = mouseY - boxH - 8;
        }
        if (by < boundsY + 4) {
            by = boundsY + 4;
        }

        int bg = p.light() ? 0xF5EFECE4 : 0xF514141A;
        int border = opaque(headerRgb);
        GuiComponent.fill(pose, bx - 1, by - 1, bx + boxW + 1, by + boxH + 1, p.outlineArgb());
        GuiComponent.fill(pose, bx, by, bx + boxW, by + boxH, border);
        GuiComponent.fill(pose, bx + 1, by + 1, bx + boxW - 1, by + boxH - 1, bg);

        int y = by + padY;
        if (p.light()) {
            font.draw(pose, header, bx + padX, y, headerRgb & 0xFFFFFF);
        } else {
            font.drawShadow(pose, header, bx + padX, y, headerRgb & 0xFFFFFF);
        }
        y += lineH;
        if (!bodyLines.isEmpty()) {
            y += 3;
            for (net.minecraft.util.FormattedCharSequence line : bodyLines) {
                if (p.light()) {
                    font.draw(pose, line, bx + padX, y, p.labelRgb());
                } else {
                    font.drawShadow(pose, line, bx + padX, y, p.labelRgb());
                }
                y += lineH;
            }
        }
        if (hint != null && !hint.isEmpty()) {
            y += 3;
            if (p.light()) {
                font.draw(pose, hint, bx + padX, y, hintRgb & 0xFFFFFF);
            } else {
                font.drawShadow(pose, hint, bx + padX, y, hintRgb & 0xFFFFFF);
            }
        }
    }

    static int opaque(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    static int blend(int rgbA, int rgbB, float t) {
        int ra = (rgbA >> 16) & 0xFF;
        int ga = (rgbA >> 8) & 0xFF;
        int ba = rgbA & 0xFF;
        int rb = (rgbB >> 16) & 0xFF;
        int gb = (rgbB >> 8) & 0xFF;
        int bb = rgbB & 0xFF;
        int r = Math.round(ra + (rb - ra) * t);
        int g = Math.round(ga + (gb - ga) * t);
        int b = Math.round(ba + (bb - ba) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static Hooks resolveHooks() {
        return resolveHooks(VaultUiTheme.class.getClassLoader());
    }

    static Hooks resolveHooks(ClassLoader loader) {
        MethodHandle drawOwn = null;
        try {
            Class<?> colours = Class.forName("iskallia.vault.client.gui.style.GuiStyleColours", false, loader);
            drawOwn = MethodHandles.publicLookup().findStatic(
                    colours,
                    "drawWithOwnColours",
                    MethodType.methodType(void.class, Runnable.class)
            );
        } catch (Throwable ignored) {
            // Vault < 3.22 or not installed.
        }

        Object guiStyleOption = null;
        Method vaultOptionGetValue = null;
        Method guiStyleGetPalette = null;
        Object darkStyleConstant = null;
        Method pPanel = null;
        Method pSlot = null;
        Method pLightEdge = null;
        Method pShadow = null;
        Method pSlotShadow = null;
        Method pOutline = null;
        Method pTitleText = null;
        Method pDarkGreyText = null;
        Method pIsLight = null;
        try {
            Class<?> modOptions = Class.forName("iskallia.vault.init.ModOptions", true, loader);
            Field guiStyleField = modOptions.getField("GUI_STYLE");
            guiStyleOption = guiStyleField.get(null);
            Class<?> vaultOption = Class.forName("iskallia.vault.options.VaultOption", true, loader);
            vaultOptionGetValue = vaultOption.getMethod("getValue");
            Class<?> guiStyle = Class.forName("iskallia.vault.client.gui.style.GuiStyle", true, loader);
            guiStyleGetPalette = guiStyle.getMethod("getPalette");
            try {
                darkStyleConstant = guiStyle.getField("DARK").get(null);
            } catch (Throwable ignored) {
            }
            Class<?> paletteCls = Class.forName("iskallia.vault.client.gui.style.GuiStylePalette", true, loader);
            pPanel = paletteCls.getMethod("panel");
            pSlot = paletteCls.getMethod("slot");
            pLightEdge = paletteCls.getMethod("lightEdge");
            pShadow = paletteCls.getMethod("shadow");
            pSlotShadow = paletteCls.getMethod("slotShadow");
            pOutline = paletteCls.getMethod("outline");
            pTitleText = paletteCls.getMethod("titleText");
            pDarkGreyText = paletteCls.getMethod("darkGreyText");
            pIsLight = paletteCls.getMethod("isLight");
        } catch (Throwable ignored) {
            guiStyleOption = null;
        }
        return new Hooks(
                drawOwn, guiStyleOption, vaultOptionGetValue, guiStyleGetPalette, darkStyleConstant,
                pPanel, pSlot, pLightEdge, pShadow, pSlotShadow, pOutline, pTitleText, pDarkGreyText, pIsLight
        );
    }

    static final class Hooks {
        private final MethodHandle drawWithOwnColours;
        private final Object guiStyleOption;
        private final Method vaultOptionGetValue;
        private final Method guiStyleGetPalette;
        private final Object darkStyleConstant;
        private final Method pPanel;
        private final Method pSlot;
        private final Method pLightEdge;
        private final Method pShadow;
        private final Method pSlotShadow;
        private final Method pOutline;
        private final Method pTitleText;
        private final Method pDarkGreyText;
        private final Method pIsLight;
        private volatile boolean drawHookFailed;

        Hooks(
                MethodHandle drawWithOwnColours,
                Object guiStyleOption,
                Method vaultOptionGetValue,
                Method guiStyleGetPalette,
                Object darkStyleConstant,
                Method pPanel,
                Method pSlot,
                Method pLightEdge,
                Method pShadow,
                Method pSlotShadow,
                Method pOutline,
                Method pTitleText,
                Method pDarkGreyText,
                Method pIsLight
        ) {
            this.drawWithOwnColours = drawWithOwnColours;
            this.guiStyleOption = guiStyleOption;
            this.vaultOptionGetValue = vaultOptionGetValue;
            this.guiStyleGetPalette = guiStyleGetPalette;
            this.darkStyleConstant = darkStyleConstant;
            this.pPanel = pPanel;
            this.pSlot = pSlot;
            this.pLightEdge = pLightEdge;
            this.pShadow = pShadow;
            this.pSlotShadow = pSlotShadow;
            this.pOutline = pOutline;
            this.pTitleText = pTitleText;
            this.pDarkGreyText = pDarkGreyText;
            this.pIsLight = pIsLight;
        }

        MethodHandle drawWithOwnColours() {
            return drawWithOwnColours;
        }

        boolean isDrawHookFailed() {
            return drawHookFailed;
        }

        void markDrawHookFailed() {
            drawHookFailed = true;
        }

        Palette readCurrentPalette() {
            if (guiStyleOption == null || vaultOptionGetValue == null || guiStyleGetPalette == null) {
                return FALLBACK_DARK;
            }
            try {
                Object style = vaultOptionGetValue.invoke(guiStyleOption);
                if (style == null) {
                    return darkFallback();
                }
                Object palette = guiStyleGetPalette.invoke(style);
                if (palette == null) {
                    // GuiStyle.NORMAL has a null GuiStylePalette in the_vault -> vanilla light look.
                    return VANILLA_LIGHT;
                }
                return extractPalette(palette);
            } catch (Throwable ignored) {
                return darkFallback();
            }
        }

        private Palette darkFallback() {
            if (darkStyleConstant != null && guiStyleGetPalette != null) {
                try {
                    Object palette = guiStyleGetPalette.invoke(darkStyleConstant);
                    if (palette != null) {
                        return extractPalette(palette);
                    }
                } catch (Throwable ignored) {
                }
            }
            return FALLBACK_DARK;
        }

        private Palette extractPalette(Object palette) throws Exception {
            return new Palette(
                    (Integer) pPanel.invoke(palette),
                    (Integer) pSlot.invoke(palette),
                    (Integer) pLightEdge.invoke(palette),
                    (Integer) pShadow.invoke(palette),
                    (Integer) pSlotShadow.invoke(palette),
                    (Integer) pOutline.invoke(palette),
                    (Integer) pTitleText.invoke(palette),
                    (Integer) pDarkGreyText.invoke(palette),
                    (Boolean) pIsLight.invoke(palette)
            );
        }
    }
}
