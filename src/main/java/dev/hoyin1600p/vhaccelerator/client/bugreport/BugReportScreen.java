package dev.hoyin1600p.vhaccelerator.client.bugreport;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.hoyin1600p.vhaccelerator.client.config.ui.VaultUiTheme;
import dev.hoyin1600p.vhaccelerator.client.gui.GuiLayout;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextComponent;
import net.minecraft.network.chat.TranslatableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

/**
 * Shows exactly what a bug report will contain, the issue text and the scrubbed crash report, and
 * does nothing until the player clicks. Nothing is uploaded: the crash report only goes to the
 * clipboard, and the issue opens in the browser for the player to review and submit.
 */
public final class BugReportScreen extends Screen {
    private static final int LINE_HEIGHT = 10;
    private static final int SCROLLBAR_WIDTH = 7;

    private final Screen parent;
    private final BugReportCollector.Collected collected;
    private final String bodyWithCrash;
    private final String bodyWithoutCrash;
    private final List<Line> lines = new ArrayList<>();
    private final List<ActionButton> actionButtons = new ArrayList<>();
    private double scroll;
    private List<FormattedCharSequence> hintLines = List.of();

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int boxX;
    private int boxY;
    private int boxW;
    private int boxH;
    private int scrollbarX;
    private boolean draggingScrollbar;
    private double dragStartY;
    private double dragStartScroll;

    private record Line(FormattedCharSequence text, boolean heading) {
    }

    private record ActionButton(int x, int y, int w, int h, String label, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    public BugReportScreen(Screen parent) {
        super(new TranslatableComponent("vhaccelerator.bugreport.title"));
        this.parent = parent;
        this.collected = BugReportCollector.collect();
        this.bodyWithoutCrash = GitHubIssue.fittedBody(collected.report(), null);
        this.bodyWithCrash = collected.crash()
                .map(crash -> GitHubIssue.fittedBody(collected.report(), new GitHubIssue.Crash(crash.exceptionLine())))
                .orElse(bodyWithoutCrash);
    }

    @Override
    protected void init() {
        // Re-run on every resize, so all text re-wraps to the current screen width.
        lines.clear();
        actionButtons.clear();

        int margin = width >= 600 ? 12 : 6;
        panelX = margin;
        panelY = margin;
        panelW = Math.max(320, width - margin * 2);
        panelH = Math.max(220, height - margin * 2);

        boxX = panelX + 10;
        boxY = panelY + 30;
        boxW = panelW - 20;
        int footerReserve = 60;
        boxH = Math.max(60, panelH - 30 - footerReserve);
        scrollbarX = boxX + boxW - SCROLLBAR_WIDTH - 4;
        int textWrapW = Math.max(120, scrollbarX - (boxX + 8) - 6);

        hintLines = font.split(new TranslatableComponent("vhaccelerator.bugreport.status.hint"), Math.max(120, panelW - 24));
        heading(new TranslatableComponent("vhaccelerator.bugreport.issue_heading"), textWrapW);
        text(bodyWithCrash, textWrapW);
        lines.add(new Line(FormattedCharSequence.EMPTY, false));
        if (collected.crash().isPresent()) {
            BugReportCollector.CrashFile crash = collected.crash().get();
            heading(new TranslatableComponent("vhaccelerator.bugreport.crash_heading", crash.fileName()), textWrapW);
            text(crash.text(), textWrapW);
        } else {
            heading(new TranslatableComponent("vhaccelerator.bugreport.no_crash"), textWrapW);
        }
        scroll = Mth.clamp(scroll, 0, maxScroll());

        int btnY = panelY + panelH - 28;
        int gap = GuiLayout.BUTTON_GAP;
        Component copyAndOpen = new TranslatableComponent("vhaccelerator.bugreport.button.copy_and_open");
        Component withoutCrash = new TranslatableComponent("vhaccelerator.bugreport.button.open_without_crash");
        Component openOnly = new TranslatableComponent("vhaccelerator.bugreport.button.open");
        Component cancel = new TranslatableComponent("gui.cancel");
        if (collected.crash().isPresent()) {
            int buttonWidth = buttonWidth(3, gap, copyAndOpen, withoutCrash, cancel);
            int[] x = GuiLayout.buttonRow(this.width, 3, buttonWidth, gap);
            actionButtons.add(new ActionButton(x[0], btnY, buttonWidth, GuiLayout.BUTTON_HEIGHT,
                    copyAndOpen.getString(), this::copyAndOpen));
            actionButtons.add(new ActionButton(x[1], btnY, buttonWidth, GuiLayout.BUTTON_HEIGHT,
                    withoutCrash.getString(), () -> open(bodyWithoutCrash, collected.report().title())));
            actionButtons.add(new ActionButton(x[2], btnY, buttonWidth, GuiLayout.BUTTON_HEIGHT,
                    cancel.getString(), this::onClose));
        } else {
            int buttonWidth = buttonWidth(2, gap, openOnly, cancel);
            int[] x = GuiLayout.buttonRow(this.width, 2, buttonWidth, gap);
            actionButtons.add(new ActionButton(x[0], btnY, buttonWidth, GuiLayout.BUTTON_HEIGHT,
                    openOnly.getString(), () -> open(bodyWithoutCrash, collected.report().title())));
            actionButtons.add(new ActionButton(x[1], btnY, buttonWidth, GuiLayout.BUTTON_HEIGHT,
                    cancel.getString(), this::onClose));
        }
    }

    /** Equal widths wide enough for the longest label (with padding), within the screen's width. */
    private int buttonWidth(int count, int gap, Component... labels) {
        int widest = 0;
        for (Component label : labels) {
            widest = Math.max(widest, font.width(label) + 20);
        }
        return Math.min(Math.max(100, widest), (GuiLayout.contentWidth(this.width) - gap * (count - 1)) / count);
    }

    private void heading(Component text, int wrapWidth) {
        for (FormattedCharSequence line : font.split(text.copy().withStyle(ChatFormatting.BOLD), wrapWidth)) {
            lines.add(new Line(line, true));
        }
    }

    private void text(String text, int wrapWidth) {
        for (String raw : text.split("\\R", -1)) {
            if (raw.isEmpty()) {
                lines.add(new Line(FormattedCharSequence.EMPTY, false));
                continue;
            }
            for (FormattedCharSequence line : font.split(new TextComponent(raw), wrapWidth)) {
                lines.add(new Line(line, false));
            }
        }
    }

    private void copyAndOpen() {
        BugReportCollector.CrashFile crash = collected.crash().orElse(null);
        if (crash == null) {
            return;
        }
        minecraft.keyboardHandler.setClipboard(crash.text());
        open(bodyWithCrash, title(crash));
    }

    private String title(BugReportCollector.CrashFile crash) {
        String exception = crash.exceptionLine();
        int colon = exception.indexOf(':');
        String type = colon > 0 ? exception.substring(0, colon) : exception;
        String simple = type.substring(type.lastIndexOf('.') + 1).strip();
        return simple.isEmpty() || simple.contains(" ") ? collected.report().title() : "Crash: " + simple;
    }

    private void open(String body, String title) {
        Util.getPlatform().openUri(GitHubIssue.url(title, body));
        minecraft.setScreen(parent);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        scroll = Mth.clamp(scroll - delta * LINE_HEIGHT * 3, 0, maxScroll());
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (ActionButton actionBtn : actionButtons) {
                if (actionBtn.contains(mouseX, mouseY)) {
                    playClick();
                    actionBtn.action.run();
                    return true;
                }
            }
            if (maxScroll() > 0
                    && mouseX >= scrollbarX - 2 && mouseX < scrollbarX + SCROLLBAR_WIDTH + 2
                    && mouseY >= boxY + 3 && mouseY < boxY + boxH - 3) {
                draggingScrollbar = true;
                dragStartY = mouseY;
                double trackH = Math.max(1, boxH - 6);
                double frac = Mth.clamp((mouseY - (boxY + 3)) / trackH, 0.0, 1.0);
                scroll = Mth.clamp(frac * maxScroll(), 0.0, maxScroll());
                dragStartScroll = scroll;
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && draggingScrollbar && maxScroll() > 0) {
            int trackH = Math.max(1, boxH - 6);
            int contentH = Math.max(1, lines.size() * LINE_HEIGHT + 12);
            int thumbH = Math.max(20, (int) Math.round(trackH * (boxH / (double) contentH)));
            int travel = Math.max(1, trackH - thumbH);
            double ratio = (mouseY - dragStartY) / (double) travel;
            scroll = Mth.clamp(dragStartScroll + ratio * maxScroll(), 0.0, maxScroll());
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingScrollbar = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private double maxScroll() {
        int viewportH = Math.max(LINE_HEIGHT, boxH - 12);
        return Math.max(0, lines.size() * LINE_HEIGHT - viewportH);
    }

    @Override
    public void render(PoseStack poseStack, int mouseX, int mouseY, float partialTick) {
        VaultUiTheme.drawWithOwnColours(() -> renderVaultContent(poseStack, mouseX, mouseY));
    }

    private void renderVaultContent(PoseStack pose, int mouseX, int mouseY) {
        VaultUiTheme.Palette p = VaultUiTheme.currentPalette();
        // Opaque backdrop so HUD overlays never show through the report text.
        fill(pose, 0, 0, width, height, p.light() ? 0xFF28282C : 0xFF101014);
        VaultUiTheme.drawBeveledPanel(pose, panelX, panelY, panelW, panelH, p);

        String titleStr = title.getString();
        int titleX = panelX + (panelW - font.width(titleStr)) / 2;
        if (p.light()) {
            font.draw(pose, titleStr, titleX, panelY + 11, p.titleTextRgb());
        } else {
            font.drawShadow(pose, titleStr, titleX, panelY + 11, p.sectionAccentRgb());
        }

        VaultUiTheme.drawInsetPanel(pose, boxX, boxY, boxW, boxH, p);

        int top = boxY + 6;
        int bottom = boxY + boxH - 6;
        int first = (int) (scroll / LINE_HEIGHT);
        int y = top - (int) (scroll % LINE_HEIGHT);
        for (int i = first; i < lines.size() && y + LINE_HEIGHT <= bottom; i++, y += LINE_HEIGHT) {
            if (y >= top) {
                Line line = lines.get(i);
                int color = line.heading() ? p.sectionAccentRgb() : p.labelRgb();
                if (p.light()) {
                    font.draw(pose, line.text(), boxX + 8, y, color);
                } else {
                    font.drawShadow(pose, line.text(), boxX + 8, y, color);
                }
            }
        }

        int contentH = Math.max(1, lines.size() * LINE_HEIGHT + 12);
        boolean overScrollbar = draggingScrollbar
                || (mouseX >= scrollbarX - 1 && mouseX < scrollbarX + SCROLLBAR_WIDTH + 1
                && mouseY >= boxY + 3 && mouseY < boxY + boxH - 3);
        VaultUiTheme.drawSlimScrollbar(
                pose, scrollbarX, boxY + 3, boxH - 6,
                scroll, maxScroll(), boxH, contentH, overScrollbar, p
        );

        int hintY = panelY + panelH - (hintLines.size() > 1 ? 52 : 46);
        for (int i = 0; i < Math.min(2, hintLines.size()); i++, hintY += LINE_HEIGHT) {
            FormattedCharSequence hint = hintLines.get(i);
            int hx = panelX + (panelW - font.width(hint)) / 2;
            if (p.light()) {
                font.draw(pose, hint, hx, hintY, p.summaryRgb());
            } else {
                font.drawShadow(pose, hint, hx, hintY, p.summaryRgb());
            }
        }

        for (ActionButton actionBtn : actionButtons) {
            VaultUiTheme.drawVaultButton(
                    pose, font,
                    actionBtn.x, actionBtn.y, actionBtn.w, actionBtn.h,
                    actionBtn.label, actionBtn.contains(mouseX, mouseY), false, p
            );
        }
    }

    private static void playClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
