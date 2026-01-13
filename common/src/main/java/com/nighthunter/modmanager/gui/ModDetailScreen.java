package com.nighthunter.modmanager.gui;

import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.data.ModInfo;
import com.nighthunter.modmanager.data.UpdateInfo;
import com.nighthunter.modmanager.manager.ModFileManager;
import com.nighthunter.modmanager.platform.Services;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Screen showing details and actions for a specific mod.
 */
public class ModDetailScreen extends Screen {
    private final Screen parent;
    private final ModInfo modInfo;
    private final UpdateInfo updateInfo;

    private Button modrinthButton;
    private Button curseforgeButton;
    private Button changeVersionButton;
    private Button disableButton;
    private Button deleteButton;

    public ModDetailScreen(Screen parent, ModInfo modInfo, UpdateInfo updateInfo) {
        super(Component.literal(modInfo.displayName()));
        this.parent = parent;
        this.modInfo = modInfo;
        this.updateInfo = updateInfo;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int buttonWidth = 150;
        int buttonSpacing = 22;

        // Calculate vertical centering - buttons go in the middle area
        int totalButtonHeight = buttonSpacing * 4 + 20; // 5 buttons
        int buttonY = 65;

        // View on Modrinth
        this.modrinthButton = Button.builder(
            Component.literal("View on Modrinth"),
            btn -> openModrinth()
        ).bounds(centerX - buttonWidth / 2, buttonY, buttonWidth, 20).build();
        this.addRenderableWidget(this.modrinthButton);

        buttonY += buttonSpacing;

        // View on CurseForge
        this.curseforgeButton = Button.builder(
            Component.literal("View on CurseForge"),
            btn -> openCurseForge()
        ).bounds(centerX - buttonWidth / 2, buttonY, buttonWidth, 20).build();
        this.addRenderableWidget(this.curseforgeButton);

        buttonY += buttonSpacing + 6;

        // Change Version
        this.changeVersionButton = Button.builder(
            Component.literal("Change Version"),
            btn -> openVersionSelect()
        ).bounds(centerX - buttonWidth / 2, buttonY, buttonWidth, 20).build();
        this.addRenderableWidget(this.changeVersionButton);

        buttonY += buttonSpacing + 6;

        // Disable mod
        this.disableButton = Button.builder(
            Component.literal("Disable Mod"),
            btn -> disableMod()
        ).bounds(centerX - buttonWidth / 2, buttonY, buttonWidth, 20).build();
        this.addRenderableWidget(this.disableButton);

        buttonY += buttonSpacing;

        // Delete mod (dangerous)
        this.deleteButton = Button.builder(
            Component.literal("Delete Mod"),
            btn -> confirmDelete()
        ).bounds(centerX - buttonWidth / 2, buttonY, buttonWidth, 20).build();
        this.addRenderableWidget(this.deleteButton);

        // Back button at the bottom
        this.addRenderableWidget(Button.builder(
            Component.literal("Back"),
            btn -> onClose()
        ).bounds(centerX - 50, this.height - 26, 100, 20).build());
    }

    private void openModrinth() {
        String url = "https://modrinth.com/mod/" + modInfo.modId();
        Services.PLATFORM.openUrl(url);
    }

    private void openCurseForge() {
        String url = "https://www.curseforge.com/minecraft/mc-mods/" + modInfo.modId();
        Services.PLATFORM.openUrl(url);
    }

    private void openVersionSelect() {
        // Use the mod ID as the project identifier (works for most Modrinth mods)
        this.minecraft.setScreen(new VersionSelectScreen(this, modInfo, modInfo.modId()));
    }

    private void disableMod() {
        boolean success = ModFileManager.INSTANCE.disableMod(modInfo.jarPath());
        if (success) {
            Constants.LOG.info("Disabled mod: {}", modInfo.displayName());
            // Go back and refresh the list
            onClose();
        } else {
            Constants.LOG.error("Failed to disable mod: {}", modInfo.displayName());
        }
    }

    private void confirmDelete() {
        this.minecraft.setScreen(new ConfirmDeleteScreen(this, modInfo));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        int centerX = this.width / 2;

        // Title (mod name)
        graphics.drawCenteredString(this.font, this.title, centerX, 12, 0xFFFFFF);

        // Mod info
        int infoY = 28;
        graphics.drawCenteredString(this.font, "ID: " + modInfo.modId(), centerX, infoY, 0xAAAAAA);
        infoY += 11;
        graphics.drawCenteredString(this.font, "Version: " + cleanVersion(modInfo.version()), centerX, infoY, 0xAAAAAA);

        if (updateInfo != null) {
            infoY += 11;
            graphics.drawCenteredString(this.font, "Update: " + updateInfo.latestVersion(), centerX, infoY, 0x55FF55);
        }

        // Warning at bottom (above back button)
        graphics.drawCenteredString(this.font, "Changes require restart", centerX, this.height - 40, 0xFFFF55);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private String cleanVersion(String version) {
        if (version == null) return "";
        int plusIndex = version.indexOf('+');
        if (plusIndex > 0) version = version.substring(0, plusIndex);
        int mcIndex = version.toLowerCase().indexOf("-mc");
        if (mcIndex > 0) version = version.substring(0, mcIndex);
        return version;
    }

    /**
     * Confirmation screen for deleting a mod.
     */
    private static class ConfirmDeleteScreen extends Screen {
        private final Screen parent;
        private final ModInfo modInfo;

        public ConfirmDeleteScreen(Screen parent, ModInfo modInfo) {
            super(Component.literal("Confirm Delete"));
            this.parent = parent;
            this.modInfo = modInfo;
        }

        @Override
        protected void init() {
            int centerX = this.width / 2;
            int centerY = this.height / 2;

            // Delete button
            this.addRenderableWidget(Button.builder(
                Component.literal("Delete"),
                btn -> {
                    boolean success = ModFileManager.INSTANCE.deleteMod(modInfo.jarPath());
                    if (success) {
                        Constants.LOG.info("Deleted mod: {}", modInfo.displayName());
                    }
                    // Go back to mod manager
                    if (parent instanceof ModDetailScreen detailScreen) {
                        this.minecraft.setScreen(detailScreen.parent);
                    } else {
                        onClose();
                    }
                }
            ).bounds(centerX - 105, centerY + 20, 100, 20).build());

            // Cancel button
            this.addRenderableWidget(Button.builder(
                Component.literal("Cancel"),
                btn -> onClose()
            ).bounds(centerX + 5, centerY + 20, 100, 20).build());
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            super.render(graphics, mouseX, mouseY, partialTick);

            int centerX = this.width / 2;
            int centerY = this.height / 2;

            graphics.drawCenteredString(this.font, "Delete " + modInfo.displayName() + "?", centerX, centerY - 30, 0xFFFFFF);
            graphics.drawCenteredString(this.font, "This cannot be undone!", centerX, centerY - 10, 0xFF5555);
        }

        @Override
        public void onClose() {
            this.minecraft.setScreen(this.parent);
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
