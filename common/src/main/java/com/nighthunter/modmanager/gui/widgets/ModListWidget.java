package com.nighthunter.modmanager.gui.widgets;

import com.nighthunter.modmanager.UpdateChecker;
import com.nighthunter.modmanager.data.ModInfo;
import com.nighthunter.modmanager.data.UpdateInfo;
import com.nighthunter.modmanager.gui.ModManagerScreen;
import com.nighthunter.modmanager.platform.Services;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.network.chat.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Scrollable list widget displaying installed mods.
 */
public class ModListWidget extends ObjectSelectionList<ModListWidget.ModEntry> {
    private final ModManagerScreen parent;
    private String filter = "";
    private final Map<String, UpdateInfo> updateMap = new HashMap<>();

    public ModListWidget(Minecraft minecraft, int width, int height, int y, int itemHeight, ModManagerScreen parent) {
        super(minecraft, width, height, y, itemHeight);
        this.parent = parent;

        // Build update lookup map
        for (UpdateInfo update : UpdateChecker.getAvailableUpdates()) {
            updateMap.put(update.modId(), update);
        }
    }

    public void setFilter(String filter) {
        this.filter = filter.toLowerCase();
        this.refreshList();
    }

    public void refreshList() {
        this.clearEntries();

        List<ModInfo> mods = Services.PLATFORM.discoverMods();

        for (ModInfo mod : mods) {
            if (filter.isEmpty() ||
                mod.displayName().toLowerCase().contains(filter) ||
                mod.modId().toLowerCase().contains(filter)) {

                UpdateInfo update = updateMap.get(mod.modId());
                this.addEntry(new ModEntry(mod, update));
            }
        }
    }

    @Override
    public int getRowWidth() {
        return this.width - 20;
    }

    @Override
    protected int getScrollbarPosition() {
        return this.getX() + this.width - 6;
    }

    /**
     * Entry representing a single mod in the list.
     */
    public class ModEntry extends ObjectSelectionList.Entry<ModEntry> {
        private final ModInfo modInfo;
        private final UpdateInfo updateInfo;
        private final Button updateButton;
        private final Button detailsButton;

        public ModEntry(ModInfo modInfo, UpdateInfo updateInfo) {
            this.modInfo = modInfo;
            this.updateInfo = updateInfo;

            // Update button (only if update available)
            this.updateButton = Button.builder(
                Component.literal("Update"),
                btn -> parent.updateMod(this)
            ).bounds(0, 0, 50, 16).build();
            this.updateButton.active = updateInfo != null;

            // Details button
            this.detailsButton = Button.builder(
                Component.literal("..."),
                btn -> parent.showModDetails(this)
            ).bounds(0, 0, 20, 16).build();
        }

        public ModInfo getModInfo() {
            return modInfo;
        }

        public UpdateInfo getUpdateInfo() {
            return updateInfo;
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                          int mouseX, int mouseY, boolean hovered, float partialTick) {

            Minecraft mc = Minecraft.getInstance();
            int textColor = 0xFFFFFF;
            int versionColor = 0xAAAAAA;

            // Mod name
            graphics.drawString(mc.font, modInfo.displayName(), left + 4, top + 4, textColor);

            // Version info
            String currentVersion = cleanVersion(modInfo.version());
            String versionText = currentVersion;
            if (updateInfo != null) {
                versionText += " -> " + updateInfo.latestVersion();
                versionColor = 0x55FF55; // Green for update available
            }
            graphics.drawString(mc.font, versionText, left + 4, top + 16, versionColor);

            // Source badge if update available
            if (updateInfo != null) {
                String source = "(" + updateInfo.source() + ")";
                graphics.drawString(mc.font, source, left + 4 + mc.font.width(versionText) + 5, top + 16, 0x888888);
            }

            // Mod ID
            graphics.drawString(mc.font, modInfo.modId(), left + 4, top + 28, 0x666666);

            // Position and render buttons on the right
            int buttonY = top + (height - 16) / 2;

            // Details button
            detailsButton.setX(left + width - 25);
            detailsButton.setY(buttonY);
            detailsButton.render(graphics, mouseX, mouseY, partialTick);

            // Update button (if update available)
            if (updateInfo != null) {
                updateButton.setX(left + width - 80);
                updateButton.setY(buttonY);
                updateButton.render(graphics, mouseX, mouseY, partialTick);
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (updateButton.isMouseOver(mouseX, mouseY) && updateInfo != null) {
                updateButton.onPress();
                return true;
            }
            if (detailsButton.isMouseOver(mouseX, mouseY)) {
                detailsButton.onPress();
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public Component getNarration() {
            return Component.literal(modInfo.displayName());
        }

        /**
         * Strips Minecraft version suffixes from mod versions.
         * "3.0.5+mc1.21" -> "3.0.5"
         * "1.2.3-mc1.21" -> "1.2.3"
         */
        private String cleanVersion(String version) {
            if (version == null) return "";
            // Strip +mcX.XX suffix
            int plusIndex = version.indexOf('+');
            if (plusIndex > 0) {
                version = version.substring(0, plusIndex);
            }
            // Strip -mcX.XX suffix (but not other dashes)
            int mcIndex = version.toLowerCase().indexOf("-mc");
            if (mcIndex > 0) {
                version = version.substring(0, mcIndex);
            }
            return version;
        }
    }
}
