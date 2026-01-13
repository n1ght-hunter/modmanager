package com.nighthunter.modmanager.gui;

import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.api.CurseForgeClient;
import com.nighthunter.modmanager.api.ModrinthClient;
import com.nighthunter.modmanager.data.ModSource;
import com.nighthunter.modmanager.data.SearchResult;
import com.nighthunter.modmanager.gui.widgets.SearchResultsWidget;
import com.nighthunter.modmanager.platform.Services;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Screen for searching and downloading new mods.
 */
public class ModSearchScreen extends Screen {
    private static final Component TITLE = Component.literal("Search Mods");

    private final Screen parent;
    private EditBox searchBox;
    private SearchResultsWidget resultsList;
    private Button modrinthButton;
    private Button curseforgeButton;
    private Button searchButton;

    private ModSource currentSource = ModSource.MODRINTH;
    private CompletableFuture<?> currentSearch;
    private String lastQuery = "";
    private boolean isSearching = false;

    public ModSearchScreen(Screen parent) {
        super(TITLE);
        this.parent = parent;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;

        // Search box
        this.searchBox = new EditBox(this.font, centerX - 150, 30, 250, 20, Component.literal("Search..."));
        this.searchBox.setHint(Component.literal("Search for mods..."));
        this.searchBox.setMaxLength(100);
        this.addRenderableWidget(this.searchBox);

        // Search button
        this.searchButton = Button.builder(
            Component.literal("Search"),
            btn -> performSearch()
        ).bounds(centerX + 105, 30, 50, 20).build();
        this.addRenderableWidget(this.searchButton);

        // Source selection buttons
        this.modrinthButton = Button.builder(
            Component.literal("Modrinth"),
            btn -> setSource(ModSource.MODRINTH)
        ).bounds(centerX - 80, 55, 75, 20).build();
        this.addRenderableWidget(this.modrinthButton);

        this.curseforgeButton = Button.builder(
            Component.literal("CurseForge"),
            btn -> setSource(ModSource.CURSEFORGE)
        ).bounds(centerX + 5, 55, 75, 20).build();
        this.addRenderableWidget(this.curseforgeButton);

        updateSourceButtons();

        // Results list
        int listTop = 80;
        int listBottom = this.height - 36;
        this.resultsList = new SearchResultsWidget(this.minecraft, this.width - 20, listBottom - listTop, listTop, 32, this);
        this.resultsList.setX(10);
        this.addRenderableWidget(this.resultsList);

        // Back button
        this.addRenderableWidget(Button.builder(
            Component.literal("Back"),
            btn -> this.onClose()
        ).bounds(this.width / 2 - 50, this.height - 28, 100, 20).build());
    }

    private void setSource(ModSource source) {
        this.currentSource = source;
        updateSourceButtons();
        if (!lastQuery.isEmpty()) {
            performSearch();
        }
    }

    private void updateSourceButtons() {
        this.modrinthButton.active = currentSource != ModSource.MODRINTH;
        this.curseforgeButton.active = currentSource != ModSource.CURSEFORGE;
    }

    private void performSearch() {
        String query = this.searchBox.getValue().trim();
        if (query.isEmpty()) {
            return;
        }

        this.lastQuery = query;
        this.isSearching = true;
        this.resultsList.clear();
        this.resultsList.setLoading(true);

        // Cancel any existing search
        if (currentSearch != null && !currentSearch.isDone()) {
            currentSearch.cancel(true);
        }

        String loader = Services.PLATFORM.getLoaderName();
        String gameVersion = Constants.MINECRAFT_VERSION;

        CompletableFuture<List<SearchResult>> searchFuture;

        if (currentSource == ModSource.MODRINTH) {
            searchFuture = ModrinthClient.INSTANCE.search(query, loader, gameVersion, 0, 20);
        } else {
            int loaderType = CurseForgeClient.getLoaderType(loader);
            searchFuture = CurseForgeClient.INSTANCE.search(query, gameVersion, loaderType, 0, 20);
        }

        currentSearch = searchFuture.thenAccept(results -> {
            // Update UI on main thread
            this.minecraft.execute(() -> {
                this.resultsList.setLoading(false);
                this.resultsList.setResults(results);
                this.isSearching = false;
            });
        }).exceptionally(ex -> {
            Constants.LOG.error("Search failed", ex);
            this.minecraft.execute(() -> {
                this.resultsList.setLoading(false);
                this.resultsList.setError("Search failed: " + ex.getMessage());
                this.isSearching = false;
            });
            return null;
        });
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Enter key triggers search
        if (keyCode == 257 && this.searchBox.isFocused()) { // 257 = Enter
            performSearch();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        // Title
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 10, 0xFFFFFF);

        // Show status messages over the list area
        if (isSearching) {
            graphics.drawCenteredString(this.font, "Searching...", this.width / 2, this.height / 2, 0xAAAAAA);
        } else if (resultsList.isEmpty()) {
            String message = resultsList.getErrorMessage() != null
                ? resultsList.getErrorMessage()
                : "No results. Try searching for a mod.";
            graphics.drawCenteredString(this.font, message, this.width / 2, this.height / 2, 0x888888);
        }
    }

    @Override
    public void onClose() {
        if (currentSearch != null && !currentSearch.isDone()) {
            currentSearch.cancel(true);
        }
        this.minecraft.setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /**
     * Called when user wants to install a mod.
     * Opens version selection screen to choose which version to install.
     */
    public void installMod(SearchResult result) {
        Constants.LOG.info("Install requested for: {} from {}", result.name(), result.source());
        this.minecraft.setScreen(new InstallVersionSelectScreen(this, result));
    }

    /**
     * Called when user wants to view mod details.
     */
    public void showModDetails(SearchResult result) {
        Services.PLATFORM.openUrl(result.getProjectUrl());
    }
}
