package com.nighthunter.modmanager.gui.widgets;

import com.nighthunter.modmanager.data.SearchResult;
import com.nighthunter.modmanager.gui.ModSearchScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Widget displaying search results from Modrinth/CurseForge.
 */
public class SearchResultsWidget extends ObjectSelectionList<SearchResultsWidget.SearchEntry> {
    private final ModSearchScreen parent;
    private boolean loading = false;
    private String errorMessage = null;

    public SearchResultsWidget(Minecraft minecraft, int width, int height, int y, int itemHeight, ModSearchScreen parent) {
        super(minecraft, width, height, y, itemHeight);
        this.parent = parent;
    }

    public void clear() {
        this.clearEntries();
    }

    public void setResults(List<SearchResult> results) {
        this.clearEntries();
        this.errorMessage = null;
        for (SearchResult result : results) {
            this.addEntry(new SearchEntry(result));
        }
    }

    public void setLoading(boolean loading) {
        this.loading = loading;
        if (loading) {
            this.errorMessage = null;
        }
    }

    public void setError(String message) {
        this.errorMessage = message;
        this.clearEntries();
    }

    public boolean isEmpty() {
        return this.children().isEmpty();
    }

    public boolean isLoading() {
        return loading;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    @Override
    public int getRowWidth() {
        return this.width - 20;
    }

    @Override
    protected int getScrollbarPosition() {
        return this.getX() + this.width - 6;
    }

    @Override
    protected void renderListBackground(GuiGraphics graphics) {
        // Skip default background for cleaner look
    }

    /**
     * Entry representing a search result.
     */
    public class SearchEntry extends ObjectSelectionList.Entry<SearchEntry> {
        private final SearchResult result;
        private final Button installButton;
        private final Button viewButton;

        public SearchEntry(SearchResult result) {
            this.result = result;

            // Install button
            String installText = result.isInstalled() ? "Installed" : "Install";
            this.installButton = Button.builder(
                Component.literal(installText),
                btn -> parent.installMod(result)
            ).bounds(0, 0, 55, 16).build();
            this.installButton.active = !result.isInstalled();

            // View on web button
            this.viewButton = Button.builder(
                Component.literal("View"),
                btn -> parent.showModDetails(result)
            ).bounds(0, 0, 35, 16).build();
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                          int mouseX, int mouseY, boolean hovered, float partialTick) {

            Minecraft mc = Minecraft.getInstance();

            // Mod name
            graphics.drawString(mc.font, result.name(), left + 4, top + 2, 0xFFFFFF);

            // Author and downloads
            String authorText = "by " + result.author() + " - " + result.getFormattedDownloads() + " downloads";
            graphics.drawString(mc.font, authorText, left + 4, top + 13, 0xAAAAAA);

            // Description (truncated)
            String desc = result.description();
            if (desc.length() > 60) {
                desc = desc.substring(0, 57) + "...";
            }
            graphics.drawString(mc.font, desc, left + 4, top + 24, 0x888888);

            // Source badge
            String sourceBadge = "[" + result.source().getDisplayName() + "]";
            int badgeWidth = mc.font.width(sourceBadge);
            graphics.drawString(mc.font, sourceBadge, left + width - badgeWidth - 100, top + 2, 0x55AAFF);

            // Buttons on the right
            int buttonY = top + (height - 16) / 2;

            viewButton.setX(left + width - 40);
            viewButton.setY(buttonY);
            viewButton.render(graphics, mouseX, mouseY, partialTick);

            installButton.setX(left + width - 100);
            installButton.setY(buttonY);
            installButton.render(graphics, mouseX, mouseY, partialTick);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (installButton.isMouseOver(mouseX, mouseY) && !result.isInstalled()) {
                installButton.onPress();
                return true;
            }
            if (viewButton.isMouseOver(mouseX, mouseY)) {
                viewButton.onPress();
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public Component getNarration() {
            return Component.literal(result.name());
        }
    }
}
