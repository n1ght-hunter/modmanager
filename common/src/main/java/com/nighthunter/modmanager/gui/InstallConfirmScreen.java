package com.nighthunter.modmanager.gui;

import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.api.CurseForgeClient;
import com.nighthunter.modmanager.api.ModrinthClient;
import com.nighthunter.modmanager.data.ModSource;
import com.nighthunter.modmanager.data.SearchResult;
import com.nighthunter.modmanager.manager.DependencyResolver;
import com.nighthunter.modmanager.manager.DependencyResolver.Dependency;
import com.nighthunter.modmanager.manager.DependencyResolver.DependencyTree;
import com.nighthunter.modmanager.manager.ModFileManager;
import com.nighthunter.modmanager.platform.Services;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Screen for confirming mod installation with dependency resolution.
 */
public class InstallConfirmScreen extends Screen {
    private final Screen parent;
    private final SearchResult mod;
    private final String selectedVersionId;  // null = use latest
    private final int cfModId;  // CurseForge mod ID if applicable

    private State state = State.LOADING;
    private DependencyTree dependencyTree;
    private String errorMessage;

    private Button installButton;
    private Button cancelButton;
    private final List<Checkbox> optionalCheckboxes = new ArrayList<>();

    private int downloadProgress = 0;
    private int totalDownloads = 0;
    private String currentDownload = "";
    private List<Dependency> installedMods = new ArrayList<>();

    private enum State {
        LOADING,
        READY,
        INSTALLING,
        COMPLETE,
        ERROR
    }

    public InstallConfirmScreen(Screen parent, SearchResult mod) {
        this(parent, mod, null, 0);
    }

    public InstallConfirmScreen(Screen parent, SearchResult mod, String versionId, int cfModId) {
        super(Component.literal("Install " + mod.name()));
        this.parent = parent;
        this.mod = mod;
        this.selectedVersionId = versionId;
        this.cfModId = cfModId;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int bottomY = this.height - 30;

        // Cancel button (always visible)
        this.cancelButton = Button.builder(
            Component.literal("Cancel"),
            btn -> onClose()
        ).bounds(centerX - 105, bottomY, 100, 20).build();
        this.addRenderableWidget(this.cancelButton);

        // Install button (shown when ready)
        this.installButton = Button.builder(
            Component.literal("Install"),
            btn -> startInstall()
        ).bounds(centerX + 5, bottomY, 100, 20).build();
        this.installButton.active = false;
        this.addRenderableWidget(this.installButton);

        // Start loading dependencies
        loadDependencies();
    }

    private void loadDependencies() {
        this.state = State.LOADING;
        String loader = Services.PLATFORM.getLoaderName();
        String gameVersion = Constants.MINECRAFT_VERSION;

        Constants.LOG.info("Loading dependencies for {} (source={}, versionId={}, cfModId={})",
            mod.name(), mod.source(), selectedVersionId, cfModId);

        CompletableFuture<DependencyTree> future;
        if (mod.source() == ModSource.MODRINTH) {
            if (selectedVersionId != null) {
                // Resolve dependencies for a specific version
                Constants.LOG.info("Resolving Modrinth version: {}", selectedVersionId);
                future = DependencyResolver.INSTANCE.resolveModrinthVersion(selectedVersionId, loader, gameVersion);
            } else {
                Constants.LOG.info("Resolving Modrinth project: {}", mod.projectId());
                future = DependencyResolver.INSTANCE.resolveModrinth(mod.projectId(), loader, gameVersion);
            }
        } else {
            int modId = cfModId > 0 ? cfModId : Integer.parseInt(mod.projectId());
            int loaderType = CurseForgeClient.getLoaderType(loader);
            if (selectedVersionId != null) {
                // Resolve dependencies for a specific file
                int fileId = Integer.parseInt(selectedVersionId);
                Constants.LOG.info("Resolving CurseForge file: mod={}, file={}", modId, fileId);
                future = DependencyResolver.INSTANCE.resolveCurseForgeFile(modId, fileId, gameVersion, loaderType);
            } else {
                Constants.LOG.info("Resolving CurseForge mod: {}", modId);
                future = DependencyResolver.INSTANCE.resolveCurseForge(modId, gameVersion, loaderType);
            }
        }

        future.thenAccept(tree -> {
            Constants.LOG.info("Dependencies resolved: {} required, {} optional",
                tree.required().size(), tree.optional().size());
            this.minecraft.execute(() -> {
                this.dependencyTree = tree;
                this.state = State.READY;
                this.installButton.active = true;
                rebuildOptionalCheckboxes();
            });
        }).exceptionally(ex -> {
            Constants.LOG.error("Failed to resolve dependencies", ex);
            this.minecraft.execute(() -> {
                this.errorMessage = "Failed to resolve dependencies: " + ex.getMessage();
                this.state = State.ERROR;
            });
            return null;
        });
    }

    private void rebuildOptionalCheckboxes() {
        optionalCheckboxes.clear();
        if (dependencyTree == null) return;

        // Only create checkboxes for optional dependencies that need downloading
        List<Dependency> optionalToDownload = dependencyTree.getOptionalDownloads();
        if (optionalToDownload.isEmpty()) return;

        // Position below required deps section (skip main mod + its deps)
        List<Dependency> requiredDeps = dependencyTree.required().size() > 1
            ? dependencyTree.required().subList(1, dependencyTree.required().size())
            : List.of();

        int y = 70; // Start position
        if (!requiredDeps.isEmpty()) {
            y += 14 + (requiredDeps.size() * 12); // "Required dependencies:" + deps
        }
        y += 6 + 14; // Spacing + "Optional dependencies:" header

        for (Dependency dep : optionalToDownload) {
            String versionStr = dep.version() != null ? " v" + dep.version() : "";
            Checkbox cb = Checkbox.builder(Component.literal(dep.name() + versionStr), this.font)
                .pos(this.width / 2 - 100, y)
                .build();
            optionalCheckboxes.add(cb);
            this.addRenderableWidget(cb);
            y += 20;
        }
    }

    private void startInstall() {
        this.state = State.INSTALLING;
        this.installButton.active = false;
        this.cancelButton.active = false;

        List<Dependency> toDownload = new ArrayList<>(dependencyTree.getRequiredDownloads());

        // Add selected optional dependencies
        List<Dependency> optionalDeps = dependencyTree.getOptionalDownloads();
        for (int i = 0; i < optionalCheckboxes.size() && i < optionalDeps.size(); i++) {
            if (optionalCheckboxes.get(i).selected()) {
                toDownload.add(optionalDeps.get(i));
            }
        }

        this.totalDownloads = toDownload.size();
        this.downloadProgress = 0;
        this.installedMods = new ArrayList<>(toDownload);

        downloadSequentially(toDownload, 0);
    }

    private void downloadSequentially(List<Dependency> deps, int index) {
        if (index >= deps.size()) {
            // All done
            this.minecraft.execute(() -> {
                this.state = State.COMPLETE;
                this.cancelButton.setMessage(Component.literal("Done"));
                this.cancelButton.active = true;
                // Remove optional checkboxes from the screen
                for (Checkbox cb : optionalCheckboxes) {
                    this.removeWidget(cb);
                }
                optionalCheckboxes.clear();
            });
            return;
        }

        Dependency dep = deps.get(index);
        this.currentDownload = dep.name();
        this.downloadProgress = index;

        Path modsDir = ModFileManager.INSTANCE.getModsDirectory();
        String filename = dep.slug() + "-" + dep.version() + ".jar";

        CompletableFuture<Path> downloadFuture;
        if (dep.source() == ModSource.MODRINTH) {
            downloadFuture = ModrinthClient.INSTANCE.downloadLatest(
                dep.projectId(),
                Services.PLATFORM.getLoaderName(),
                Constants.MINECRAFT_VERSION,
                modsDir,
                progress -> {}
            );
        } else {
            int modId = Integer.parseInt(dep.projectId());
            int loaderType = CurseForgeClient.getLoaderType(Services.PLATFORM.getLoaderName());
            downloadFuture = CurseForgeClient.INSTANCE.downloadLatest(
                modId,
                Constants.MINECRAFT_VERSION,
                loaderType,
                modsDir,
                progress -> {}
            );
        }

        downloadFuture.thenAccept(path -> {
            Constants.LOG.info("Downloaded: {}", path);
            this.minecraft.execute(() -> downloadSequentially(deps, index + 1));
        }).exceptionally(ex -> {
            Constants.LOG.error("Download failed for {}: {}", dep.name(), ex.getMessage());
            this.minecraft.execute(() -> {
                this.errorMessage = "Failed to download " + dep.name() + ": " + ex.getMessage();
                this.state = State.ERROR;
                this.cancelButton.active = true;
            });
            return null;
        });
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        int centerX = this.width / 2;

        // Title
        graphics.drawCenteredString(this.font, this.title, centerX, 15, 0xFFFFFF);

        // Mod info
        graphics.drawCenteredString(this.font, mod.name() + " by " + mod.author(), centerX, 35, 0xAAAAAA);
        graphics.drawCenteredString(this.font, "from " + mod.source().getDisplayName(), centerX, 47, 0x888888);

        int y = 70;

        switch (state) {
            case LOADING -> {
                graphics.drawCenteredString(this.font, "Resolving dependencies...", centerX, y, 0xFFFF55);
            }
            case READY -> {
                if (dependencyTree != null) {
                    // Show all dependencies, not just ones needing download
                    List<Dependency> allRequired = dependencyTree.required();
                    List<Dependency> allOptional = dependencyTree.optional();

                    // Skip the first item (main mod being installed) for dependency display
                    List<Dependency> requiredDeps = allRequired.size() > 1 ? allRequired.subList(1, allRequired.size()) : List.of();

                    if (requiredDeps.isEmpty() && allOptional.isEmpty()) {
                        graphics.drawCenteredString(this.font, "No additional dependencies.", centerX, y, 0x55FF55);
                    } else {
                        if (!requiredDeps.isEmpty()) {
                            graphics.drawString(this.font, "Required dependencies:", centerX - 100, y, 0xFFFFFF);
                            y += 14;
                            for (Dependency dep : requiredDeps) {
                                String status = dep.installed() ? " (installed)" : " (will install)";
                                int color = dep.installed() ? 0x888888 : 0x55FF55;
                                String versionStr = dep.version() != null ? " v" + dep.version() : "";
                                graphics.drawString(this.font, "  - " + dep.name() + versionStr + status, centerX - 100, y, color);
                                y += 12;
                            }
                        }
                        // Show optional dependencies header if there are any
                        // Checkboxes for downloadable ones are added as widgets
                        // Only show text for installed optional deps
                        List<Dependency> installedOptional = allOptional.stream()
                            .filter(Dependency::installed).toList();
                        boolean hasDownloadableOptional = allOptional.stream()
                            .anyMatch(d -> !d.installed());

                        if (!allOptional.isEmpty()) {
                            y += 6;
                            graphics.drawString(this.font, "Optional dependencies:", centerX - 100, y, 0xFFFFFF);
                            y += 14;
                            // Only render text for installed ones (checkboxes handle the downloadable ones)
                            for (Dependency dep : installedOptional) {
                                String versionStr = dep.version() != null ? " v" + dep.version() : "";
                                graphics.drawString(this.font, "  - " + dep.name() + versionStr + " (installed)", centerX - 100, y, 0x888888);
                                y += 12;
                            }
                            // Checkboxes for downloadable optional deps are rendered by the widget system
                        }
                    }
                }
            }
            case INSTALLING -> {
                graphics.drawCenteredString(this.font, "Installing...", centerX, y, 0xFFFF55);
                y += 16;
                String progress = String.format("Downloading %d/%d: %s", downloadProgress + 1, totalDownloads, currentDownload);
                graphics.drawCenteredString(this.font, progress, centerX, y, 0xAAAAAA);

                // Progress bar
                int barWidth = 200;
                int barX = centerX - barWidth / 2;
                y += 20;
                graphics.fill(barX, y, barX + barWidth, y + 10, 0xFF333333);
                if (totalDownloads > 0) {
                    int fillWidth = (int) ((double) downloadProgress / totalDownloads * barWidth);
                    graphics.fill(barX, y, barX + fillWidth, y + 10, 0xFF55FF55);
                }
            }
            case COMPLETE -> {
                graphics.drawCenteredString(this.font, "Installation complete!", centerX, y, 0x55FF55);
                y += 16;

                // Show what was installed
                if (!installedMods.isEmpty()) {
                    graphics.drawString(this.font, "Installed:", centerX - 100, y, 0xFFFFFF);
                    y += 14;
                    for (Dependency dep : installedMods) {
                        String versionStr = dep.version() != null ? " v" + dep.version() : "";
                        graphics.drawString(this.font, "  - " + dep.name() + versionStr, centerX - 100, y, 0x55FF55);
                        y += 12;
                    }
                    y += 6;
                }

                graphics.drawCenteredString(this.font, "Restart Minecraft to load new mods.", centerX, y, 0xFFFF55);
            }
            case ERROR -> {
                graphics.drawCenteredString(this.font, "Error", centerX, y, 0xFF5555);
                y += 16;
                if (errorMessage != null) {
                    String msg = errorMessage;
                    if (msg.length() > 60) msg = msg.substring(0, 57) + "...";
                    graphics.drawCenteredString(this.font, msg, centerX, y, 0xAAAAAA);
                }
            }
        }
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
