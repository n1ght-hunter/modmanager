package com.nighthunter.modmanager.gui;

import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.UpdateChecker;
import com.nighthunter.modmanager.data.UpdateInfo;
import com.nighthunter.modmanager.gui.widgets.ModListWidget;
import com.nighthunter.modmanager.integration.AutomodpackIntegration;
import com.nighthunter.modmanager.platform.Services;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Main Mod Manager screen showing installed mods and available updates.
 */
public class ModManagerScreen extends Screen {
    private static final Component TITLE = Component.literal("Mod Manager");

    private final Screen parent;
    private ModListWidget modList;
    private EditBox searchBox;
    private Button updateAllButton;
    private Button searchModsButton;

    private int updateCount = 0;

    public ModManagerScreen(Screen parent) {
        super(TITLE);
        this.parent = parent;
    }

    @Override
    protected void init() {
        int listWidth = this.width - 20;
        int listTop = 48;
        int listBottom = this.height - 36;

        // Search/filter box (width based on available space)
        int searchWidth = Math.min(180, this.width - 260);
        this.searchBox = new EditBox(this.font, 10, 22, searchWidth, 18, Component.literal("Search..."));
        this.searchBox.setHint(Component.literal("Filter mods..."));
        this.searchBox.setResponder(this::onSearchChanged);
        this.addRenderableWidget(this.searchBox);

        // Mod list widget
        this.modList = new ModListWidget(this.minecraft, listWidth, listBottom - listTop, listTop, 40, this);
        this.modList.setX(10);
        this.addRenderableWidget(this.modList);

        // Update count
        List<UpdateInfo> updates = UpdateChecker.getAvailableUpdates();
        this.updateCount = updates.size();

        // Update All button (only if updates available)
        String updateText = updateCount > 0 ? "Update All (" + updateCount + ")" : "All Up to Date";
        this.updateAllButton = Button.builder(
            Component.literal(updateText),
            this::onUpdateAll
        ).bounds(this.width - 120, 22, 110, 20).build();
        this.updateAllButton.active = updateCount > 0;
        this.addRenderableWidget(this.updateAllButton);

        // Add Mod button (for downloading new mods)
        this.searchModsButton = Button.builder(
            Component.literal("Add Mod"),
            this::onSearchMods
        ).bounds(this.width - 235, 22, 80, 20).build();
        this.addRenderableWidget(this.searchModsButton);

        // Done button
        this.addRenderableWidget(Button.builder(
            Component.literal("Done"),
            btn -> this.onClose()
        ).bounds(this.width / 2 - 50, this.height - 28, 100, 20).build());

        // Populate the mod list
        this.modList.refreshList();
    }

    private void onSearchChanged(String text) {
        this.modList.setFilter(text);
    }

    private void onUpdateAll(Button button) {
        // TODO: Implement batch update
        Constants.LOG.info("Update All clicked - {} updates available", updateCount);

        List<UpdateInfo> updates = UpdateChecker.getAvailableUpdates();
        for (UpdateInfo update : updates) {
            Constants.LOG.info("Would update: {} -> {}", update.modName(), update.latestVersion());
        }
    }

    private void onSearchMods(Button button) {
        this.minecraft.setScreen(new ModSearchScreen(this));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        // Title
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 8, 0xFFFFFF);

        // Automodpack info message (if installed)
        String automodpackInfo = AutomodpackIntegration.getInfoMessage();
        if (automodpackInfo != null) {
            // Truncate if too long
            if (automodpackInfo.length() > 80) {
                automodpackInfo = automodpackInfo.substring(0, 77) + "...";
            }
            graphics.drawCenteredString(this.font, automodpackInfo, this.width / 2, this.height - 24, 0xFF9900);
        }

        // Platform info
        String platformInfo = Services.PLATFORM.getPlatformName() + " - " + Constants.MINECRAFT_VERSION;
        graphics.drawString(this.font, platformInfo, 10, this.height - 12, 0x808080);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /**
     * Called when a mod entry requests to show details.
     */
    public void showModDetails(ModListWidget.ModEntry entry) {
        this.minecraft.setScreen(new ModDetailScreen(this, entry.getModInfo(), entry.getUpdateInfo()));
    }

    /**
     * Called when a mod entry requests an update.
     */
    public void updateMod(ModListWidget.ModEntry entry) {
        // TODO: Implement single mod update
        Constants.LOG.info("Update requested for: {}", entry.getModInfo().displayName());
    }
}
