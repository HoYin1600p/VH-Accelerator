package dev.hoyin1600p.vhaccelerator.client.config.ui;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.hoyin1600p.vhaccelerator.client.config.ScreenScale;
import dev.hoyin1600p.vhaccelerator.client.config.ServerSettingsClient;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TranslatableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;

/**
 * Vault-styled modal dialogs (Confirm, Alert, and one-shot Server Loading) wrapped in
 * {@link VaultUiTheme#drawWithOwnColours(Runnable)} so Vault's global font/fill tinting never
 * double-recolours them.
 */
final class VaultDialogs {
    private VaultDialogs() {
    }

    static void playClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    static final class ConfirmDialog extends Screen {
        private final Component message;
        private final String confirmLabel;
        private final String cancelLabel;
        private final Consumer<Boolean> callback;
        private int boxX;
        private int boxY;
        private int boxW;
        private int boxH;
        private int btnY;
        private int btnW;
        private int confirmX;
        private int cancelX;

        ConfirmDialog(Component title, Component message, Consumer<Boolean> callback) {
            this(
                    title,
                    message,
                    I18n.get("vhaccelerator.config.dialog.confirm"),
                    I18n.get("gui.cancel"),
                    callback
            );
        }

        ConfirmDialog(
                Component title,
                Component message,
                String confirmLabel,
                String cancelLabel,
                Consumer<Boolean> callback
        ) {
            super(title);
            this.message = message;
            this.confirmLabel = confirmLabel;
            this.cancelLabel = cancelLabel;
            this.callback = callback;
        }

        @Override
        protected void init() {
            boxW = Math.min(480, Math.max(260, width - 48));
            List<FormattedCharSequence> lines = font.split(message, boxW - 34);
            int textH = Math.min(Math.max(80, height - 110), lines.size() * 11 + 16);
            boxH = Math.min(height - 32, 34 + textH + 38);
            boxX = (width - boxW) / 2;
            boxY = (height - boxH) / 2;
            btnW = 116;
            btnY = boxY + boxH - 28;
            confirmX = boxX + boxW / 2 - btnW - 8;
            cancelX = boxX + boxW / 2 + 8;
        }

        @Override
        public void render(PoseStack pose, int mouseX, int mouseY, float partialTick) {
            VaultUiTheme.drawWithOwnColours(() -> {
                VaultUiTheme.Palette p = VaultUiTheme.currentPalette();
                fill(pose, 0, 0, width, height, p.light() ? 0xFF28282C : 0xFF101014);
                VaultUiTheme.drawBeveledPanel(pose, boxX, boxY, boxW, boxH, p);
                String titleStr = title.getString();
                if (p.light()) {
                    font.draw(pose, titleStr, boxX + 12, boxY + 10, p.titleTextRgb());
                } else {
                    font.drawShadow(pose, titleStr, boxX + 12, boxY + 10, p.sectionAccentRgb());
                }
                int innerX = boxX + 10;
                int innerY = boxY + 26;
                int innerW = boxW - 20;
                int innerH = boxH - 62;
                VaultUiTheme.drawInsetPanel(pose, innerX, innerY, innerW, innerH, p);

                List<FormattedCharSequence> lines = font.split(message, innerW - 14);
                int y = innerY + 8;
                int maxY = innerY + innerH - 10;
                for (FormattedCharSequence line : lines) {
                    if (y > maxY) {
                        break;
                    }
                    if (p.light()) {
                        font.draw(pose, line, innerX + 8, y, p.labelRgb());
                    } else {
                        font.drawShadow(pose, line, innerX + 8, y, p.labelRgb());
                    }
                    y += 11;
                }

                boolean overConfirm = hit(mouseX, mouseY, confirmX, btnY, btnW, 20);
                boolean overCancel = hit(mouseX, mouseY, cancelX, btnY, btnW, 20);
                VaultUiTheme.drawVaultButton(pose, font, confirmX, btnY, btnW, 20, confirmLabel, overConfirm, false, p);
                VaultUiTheme.drawVaultButton(pose, font, cancelX, btnY, btnW, 20, cancelLabel, overCancel, false, p);
            });
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button == 0) {
                if (hit(mouseX, mouseY, confirmX, btnY, btnW, 20)) {
                    playClick();
                    callback.accept(true);
                    return true;
                }
                if (hit(mouseX, mouseY, cancelX, btnY, btnW, 20)) {
                    playClick();
                    callback.accept(false);
                    return true;
                }
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == 256) { // ESC
                callback.accept(false);
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
    }

    static final class AlertDialog extends Screen {
        private final Component message;
        private final Runnable onClose;
        private final boolean pause;
        private int boxX;
        private int boxY;
        private int boxW;
        private int boxH;
        private int btnX;
        private int btnY;
        private int btnW;

        AlertDialog(Component title, Component message, Runnable onClose) {
            this(title, message, onClose, true);
        }

        AlertDialog(Component title, Component message, Runnable onClose, boolean pause) {
            super(title);
            this.message = message;
            this.onClose = onClose;
            this.pause = pause;
        }

        @Override
        public boolean isPauseScreen() {
            return pause;
        }

        @Override
        protected void init() {
            boxW = Math.min(480, Math.max(260, width - 48));
            List<FormattedCharSequence> lines = font.split(message, boxW - 34);
            int textH = Math.min(Math.max(80, height - 110), lines.size() * 11 + 16);
            boxH = Math.min(height - 32, 34 + textH + 38);
            boxX = (width - boxW) / 2;
            boxY = (height - boxH) / 2;
            btnW = 120;
            btnX = boxX + (boxW - btnW) / 2;
            btnY = boxY + boxH - 28;
        }

        @Override
        public void render(PoseStack pose, int mouseX, int mouseY, float partialTick) {
            VaultUiTheme.drawWithOwnColours(() -> {
                VaultUiTheme.Palette p = VaultUiTheme.currentPalette();
                fill(pose, 0, 0, width, height, p.light() ? 0xFF28282C : 0xFF101014);
                VaultUiTheme.drawBeveledPanel(pose, boxX, boxY, boxW, boxH, p);
                String titleStr = title.getString();
                if (p.light()) {
                    font.draw(pose, titleStr, boxX + 12, boxY + 10, p.titleTextRgb());
                } else {
                    font.drawShadow(pose, titleStr, boxX + 12, boxY + 10, p.sectionAccentRgb());
                }
                int innerX = boxX + 10;
                int innerY = boxY + 26;
                int innerW = boxW - 20;
                int innerH = boxH - 62;
                VaultUiTheme.drawInsetPanel(pose, innerX, innerY, innerW, innerH, p);

                List<FormattedCharSequence> lines = font.split(message, innerW - 14);
                int y = innerY + 8;
                int maxY = innerY + innerH - 10;
                for (FormattedCharSequence line : lines) {
                    if (y > maxY) {
                        break;
                    }
                    if (p.light()) {
                        font.draw(pose, line, innerX + 8, y, p.labelRgb());
                    } else {
                        font.drawShadow(pose, line, innerX + 8, y, p.labelRgb());
                    }
                    y += 11;
                }

                boolean overOk = hit(mouseX, mouseY, btnX, btnY, btnW, 20);
                VaultUiTheme.drawVaultButton(
                        pose, font, btnX, btnY, btnW, 20,
                        I18n.get("vhaccelerator.config.dialog.ok"), overOk, false, p
                );
            });
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button == 0 && hit(mouseX, mouseY, btnX, btnY, btnW, 20)) {
                playClick();
                onClose.run();
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == 256 || keyCode == 257 || keyCode == 335) {
                onClose.run();
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
    }

    /**
     * Pure one-shot tick gate used by {@link ServerLoadingScreen}: {@link #onInit()} is a no-op so
     * {@link ScreenScale} double-resize passes never trigger duplicate requests, and {@link #onTick()}
     * fires {@code requestAction} at most once.
     */
    static final class OneShotLoader {
        private final Runnable requestAction;
        private boolean started;

        OneShotLoader(Runnable requestAction) {
            this.requestAction = requestAction;
        }

        boolean started() {
            return started;
        }

        void onInit() {
            // Deliberately empty: requests must never start from init().
        }

        void onTick() {
            if (!started) {
                started = true;
                requestAction.run();
            }
        }
    }

    /**
     * One-shot async loader for the OP-4 remote server snapshot.
     *
     * <p>Starts {@link ServerSettingsClient#request} from the first {@link #tick()} (guarded by a
     * one-shot flag) rather than {@link #init()}, so {@link ScreenScale} resize passes cannot
     * double-fire requests and synchronous callbacks never nest {@code setScreen} inside
     * {@code init()}.</p>
     */
    static final class ServerLoadingScreen extends Screen {
        private final Screen parent;
        private final Component message;
        private final OneShotLoader loader;
        private final boolean allowCancel;
        private int boxX;
        private int boxY;
        private int boxW;
        private int boxH;
        private int cancelX;
        private int cancelY;
        private int cancelW;

        ServerLoadingScreen(Screen parent, Component title, Component message, Runnable requestAction) {
            this(parent, title, message, requestAction, true);
        }

        ServerLoadingScreen(
                Screen parent,
                Component title,
                Component message,
                Runnable requestAction,
                boolean allowCancel
        ) {
            super(title);
            this.parent = parent;
            this.message = message;
            this.loader = new OneShotLoader(requestAction);
            this.allowCancel = allowCancel;
        }

        static ServerLoadingScreen forOpening(Screen parent) {
            final ServerLoadingScreen[] holder = new ServerLoadingScreen[1];
            holder[0] = new ServerLoadingScreen(
                    parent,
                    new TranslatableComponent("vhaccelerator.config.category.remote_server"),
                    new TranslatableComponent("vhaccelerator.config.server.loading"),
                    () -> ServerSettingsClient.request(Map.of(), result -> {
                        Minecraft mc = Minecraft.getInstance();
                        if (mc.screen == holder[0]) {
                            mc.setScreen(ScreenScale.own(VaultSettingsScreen.create(parent)));
                        }
                    }),
                    true
            );
            return holder[0];
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        protected void init() {
            boxW = 340;
            boxH = 110;
            boxX = (width - boxW) / 2;
            boxY = (height - boxH) / 2;
            cancelW = 100;
            cancelX = boxX + (boxW - cancelW) / 2;
            cancelY = boxY + boxH - 28;
            loader.onInit();
        }

        boolean started() {
            return loader.started();
        }

        @Override
        public void tick() {
            loader.onTick();
        }

        @Override
        public void render(PoseStack pose, int mouseX, int mouseY, float partialTick) {
            VaultUiTheme.drawWithOwnColours(() -> {
                VaultUiTheme.Palette p = VaultUiTheme.currentPalette();
                fill(pose, 0, 0, width, height, p.light() ? 0xFF28282C : 0xFF101014);
                VaultUiTheme.drawBeveledPanel(pose, boxX, boxY, boxW, boxH, p);
                String titleStr = title.getString();
                if (p.light()) {
                    font.draw(pose, titleStr, boxX + 12, boxY + 10, p.titleTextRgb());
                } else {
                    font.drawShadow(pose, titleStr, boxX + 12, boxY + 10, p.sectionAccentRgb());
                }
                VaultUiTheme.drawInsetPanel(pose, boxX + 10, boxY + 26, boxW - 20, boxH - 62, p);
                String msgStr = message.getString();
                int tx = boxX + (boxW - font.width(msgStr)) / 2;
                int ty = boxY + 46;
                if (p.light()) {
                    font.draw(pose, msgStr, tx, ty, p.labelRgb());
                } else {
                    font.drawShadow(pose, msgStr, tx, ty, p.labelRgb());
                }
                boolean overCancel = allowCancel && hit(mouseX, mouseY, cancelX, cancelY, cancelW, 20);
                VaultUiTheme.drawVaultButton(
                        pose, font, cancelX, cancelY, cancelW, 20,
                        I18n.get("gui.cancel"), overCancel, !allowCancel, p
                );
            });
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (allowCancel && button == 0 && hit(mouseX, mouseY, cancelX, cancelY, cancelW, 20)) {
                playClick();
                Minecraft.getInstance().setScreen(parent);
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == 256) {
                if (allowCancel) {
                    Minecraft.getInstance().setScreen(parent);
                }
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
    }

    static boolean hit(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
