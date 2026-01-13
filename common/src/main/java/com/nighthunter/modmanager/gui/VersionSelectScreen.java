package com.nighthunter.modmanager.gui;

import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.api.CurseForgeClient;
import com.nighthunter.modmanager.api.ModrinthClient;
import com.nighthunter.modmanager.api.response.CurseForgeFile;
import com.nighthunter.modmanager.api.response.ModrinthVersion;
import com.nighthunter.modmanager.data.ModInfo;
import com.nighthunter.modmanager.manager.ModFileManager;
import com.nighthunter.modmanager.platform.Services;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Screen for selecting a specific version of a mod to install.
 */
public class VersionSelectScreen extends Screen {
    private final Screen parent;
    private final ModInfo modInfo;

    private VersionListWidget versionList;
    private Button modrinthTab;
    private Button curseforgeTab;
    private Button showAllButton;

    private Source currentSource = Source.MODRINTH;
    private State state = State.READY; // Start as READY, loadVersions() will set to LOADING
    private String errorMessage;
    private String downloadingVersion;
    private boolean showAllVersions = false;

    // Cached IDs from hash/fingerprint lookup
    private String cachedModrinthProjectId = null;
    private int cachedCfModId = -1;

    // Cached versions for filtering
    private List<VersionEntry> allVersions = new ArrayList<>();

    // Request counter to ignore stale async results
    private int loadRequestId = 0;

    private enum Source {
        MODRINTH, CURSEFORGE
    }

    private enum State {
        LOADING,
        READY,
        DOWNLOADING,
        COMPLETE,
        ERROR
    }

    public VersionSelectScreen(Screen parent, ModInfo modInfo, String projectId) {
        super(Component.literal("Select Version"));
        this.parent = parent;
        this.modInfo = modInfo;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int listTop = 70;
        int listBottom = this.height - 50;

        // Source tabs (centered)
        this.modrinthTab = Button.builder(
            Component.literal("Modrinth"),
            btn -> switchSource(Source.MODRINTH)
        ).bounds(centerX - 105, 45, 100, 20).build();
        this.addRenderableWidget(this.modrinthTab);

        this.curseforgeTab = Button.builder(
            Component.literal("CurseForge"),
            btn -> switchSource(Source.CURSEFORGE)
        ).bounds(centerX + 5, 45, 100, 20).build();
        this.addRenderableWidget(this.curseforgeTab);

        updateTabButtons();

        // Show All toggle (alpha/beta) - on the left
        this.showAllButton = Button.builder(
            Component.literal(showAllVersions ? "Stable Only" : "Show All"),
            btn -> toggleShowAll()
        ).bounds(20, 45, 70, 20).build();
        this.addRenderableWidget(this.showAllButton);

        // Version list
        this.versionList = new VersionListWidget(this.minecraft, this.width - 40, listBottom - listTop, listTop, 28);
        this.versionList.setX(20);
        this.addRenderableWidget(this.versionList);

        // Back button
        this.addRenderableWidget(Button.builder(
            Component.literal("Back"),
            btn -> onClose()
        ).bounds(centerX - 50, this.height - 30, 100, 20).build());

        // Only load versions if we don't already have them (avoid reload on resize)
        if (allVersions.isEmpty() && state != State.LOADING) {
            loadVersions();
        } else if (!allVersions.isEmpty()) {
            // Just reapply filter to the new list widget
            applyFilter();
        }
    }

    private void toggleShowAll() {
        this.showAllVersions = !this.showAllVersions;
        this.showAllButton.setMessage(Component.literal(showAllVersions ? "Stable Only" : "Show All"));
        applyFilter();
    }

    private void applyFilter() {
        this.versionList.clearEntries();
        int shownCount = 0;
        for (VersionEntry v : allVersions) {
            // Always require compatibility (same MC version)
            if (!v.isCompatible()) continue;

            if (showAllVersions) {
                // Show all compatible versions (including alpha/beta)
                this.versionList.addEntry(v);
                shownCount++;
            } else {
                // Default: only show compatible release versions
                if ("release".equals(v.type())) {
                    this.versionList.addEntry(v);
                    shownCount++;
                }
            }
        }
        Constants.LOG.info("Filter applied: {} total, {} shown (showAll={})",
            allVersions.size(), shownCount, showAllVersions);
    }

    private void switchSource(Source source) {
        if (this.currentSource == source) return;
        this.currentSource = source;
        updateTabButtons();
        loadVersions();
    }

    private void updateTabButtons() {
        this.modrinthTab.active = currentSource != Source.MODRINTH;
        this.curseforgeTab.active = currentSource != Source.CURSEFORGE;
    }

    private void loadVersions() {
        this.state = State.LOADING;
        this.errorMessage = null;
        this.allVersions.clear();
        this.versionList.clearEntries();
        this.loadRequestId++; // Increment to invalidate any pending async results

        if (currentSource == Source.MODRINTH) {
            loadModrinthVersions();
        } else {
            loadCurseForgeVersions();
        }
    }

    private void loadModrinthVersions() {
        String loader = Services.PLATFORM.getLoaderName();
        String gameVersion = Constants.MINECRAFT_VERSION;
        final int requestId = this.loadRequestId;

        // If we already have the project ID cached, use it
        if (cachedModrinthProjectId != null) {
            loadModrinthVersionsForProject(cachedModrinthProjectId, loader, gameVersion);
            return;
        }

        // First identify by SHA-1 hash to get the actual project ID
        Constants.LOG.info("Looking up Modrinth mod via SHA-1 hash: {}", modInfo.sha1Hash());

        ModrinthClient.INSTANCE.identifyByHash(modInfo.sha1Hash())
            .thenAccept(versionOpt -> {
                // Ignore stale results
                if (requestId != this.loadRequestId) return;

                if (versionOpt.isEmpty()) {
                    Constants.LOG.info("Modrinth hash lookup returned no match");
                    this.minecraft.execute(() -> {
                        if (requestId != this.loadRequestId) return;
                        this.errorMessage = "Mod not found on Modrinth";
                        this.state = State.ERROR;
                    });
                    return;
                }

                cachedModrinthProjectId = versionOpt.get().project_id();
                Constants.LOG.info("Modrinth project ID: {}", cachedModrinthProjectId);
                loadModrinthVersionsForProject(cachedModrinthProjectId, loader, gameVersion);
            })
            .exceptionally(ex -> {
                Constants.LOG.info("Modrinth lookup failed: {}", ex.getMessage());
                this.minecraft.execute(() -> {
                    if (requestId != this.loadRequestId) return;
                    this.errorMessage = "Failed to lookup mod on Modrinth";
                    this.state = State.ERROR;
                });
                return null;
            });
    }

    private void loadModrinthVersionsForProject(String projectId, String loader, String gameVersion) {
        Constants.LOG.info("Loading all Modrinth versions for {} (loader: {})", projectId, loader);
        final int requestId = this.loadRequestId;

        ModrinthClient.INSTANCE.getAllVersions(projectId, loader)
            .thenAccept(versions -> {
                Constants.LOG.info("Modrinth returned {} versions", versions.size());
                this.minecraft.execute(() -> {
                    // Ignore stale results from old requests
                    if (requestId != this.loadRequestId) return;

                    if (!versions.isEmpty()) {
                        for (ModrinthVersion v : versions) {
                            boolean isCurrent = v.version_number().equals(modInfo.version());
                            boolean isCompatible = isVersionCompatible(v.game_versions(), gameVersion);
                            allVersions.add(new VersionEntry(
                                v.version_number(),
                                v.name(),
                                v.version_type(),
                                formatDate(v.date_published()),
                                "Modrinth",
                                v.id(),
                                0,
                                isCurrent,
                                isCompatible
                            ));
                        }
                        applyFilter();
                        this.state = State.READY;
                    } else {
                        this.errorMessage = "No versions found on Modrinth";
                        this.state = State.ERROR;
                    }
                });
            })
            .exceptionally(ex -> {
                Constants.LOG.info("Modrinth version fetch failed: {}", ex.getMessage());
                this.minecraft.execute(() -> {
                    if (requestId != this.loadRequestId) return;
                    this.errorMessage = "Failed to load Modrinth versions";
                    this.state = State.ERROR;
                });
                return null;
            });
    }

    private void loadCurseForgeVersions() {
        String loader = Services.PLATFORM.getLoaderName();
        int loaderType = CurseForgeClient.getLoaderType(loader);
        final int requestId = this.loadRequestId;

        // If we already have the CF mod ID cached, use it
        if (cachedCfModId > 0) {
            loadCurseForgeFiles(cachedCfModId, loaderType);
            return;
        }

        Constants.LOG.info("Looking up CurseForge mod via fingerprint (hash: {})", modInfo.murmurHash());

        CurseForgeClient.INSTANCE.identifyByFingerprint(modInfo.murmurHash())
            .thenAccept(matchOpt -> {
                // Ignore stale results
                if (requestId != this.loadRequestId) return;

                if (matchOpt.isEmpty()) {
                    Constants.LOG.info("CurseForge fingerprint lookup returned no match");
                    this.minecraft.execute(() -> {
                        if (requestId != this.loadRequestId) return;
                        this.errorMessage = "Mod not found on CurseForge";
                        this.state = State.ERROR;
                    });
                    return;
                }

                cachedCfModId = matchOpt.get().modId();
                Constants.LOG.info("CurseForge mod ID: {}", cachedCfModId);
                loadCurseForgeFiles(cachedCfModId, loaderType);
            })
            .exceptionally(ex -> {
                Constants.LOG.info("CurseForge lookup failed: {}", ex.getMessage());
                this.minecraft.execute(() -> {
                    if (requestId != this.loadRequestId) return;
                    this.errorMessage = "Failed to lookup mod on CurseForge";
                    this.state = State.ERROR;
                });
                return null;
            });
    }

    private void loadCurseForgeFiles(int cfModId, int loaderType) {
        String gameVersion = Constants.MINECRAFT_VERSION;
        final int requestId = this.loadRequestId;

        CurseForgeClient.INSTANCE.getAllFiles(cfModId, loaderType)
            .thenAccept(files -> {
                Constants.LOG.info("CurseForge returned {} files", files.size());
                this.minecraft.execute(() -> {
                    // Ignore stale results from old requests
                    if (requestId != this.loadRequestId) return;

                    if (!files.isEmpty()) {
                        for (CurseForgeFile f : files) {
                            String versionType = switch (f.releaseType()) {
                                case 1 -> "release";
                                case 2 -> "beta";
                                case 3 -> "alpha";
                                default -> "unknown";
                            };
                            String versionNumber = f.getVersionNumber();
                            boolean isCurrent = versionNumber.equals(cleanVersion(modInfo.version()));
                            boolean isCompatible = isVersionCompatible(f.gameVersions(), gameVersion);
                            allVersions.add(new VersionEntry(
                                versionNumber,
                                f.fileName(),
                                versionType,
                                formatDate(f.fileDate()),
                                "CurseForge",
                                String.valueOf(f.id()),
                                cfModId,
                                isCurrent,
                                isCompatible
                            ));
                        }
                        applyFilter();
                        this.state = State.READY;
                    } else {
                        this.errorMessage = "No versions found on CurseForge";
                        this.state = State.ERROR;
                    }
                });
            })
            .exceptionally(ex -> {
                this.minecraft.execute(() -> {
                    if (requestId != this.loadRequestId) return;
                    this.errorMessage = "Failed to load CurseForge versions";
                    this.state = State.ERROR;
                });
                return null;
            });
    }

    private String formatDate(String isoDate) {
        if (isoDate == null) return "";
        // Extract just the date part (YYYY-MM-DD)
        if (isoDate.length() >= 10) {
            return isoDate.substring(0, 10);
        }
        return isoDate;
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
     * Check if a mod version is compatible with the current Minecraft version.
     * Compatible if our version falls within the range of supported versions.
     * E.g., if mod supports ["1.21", "1.21.2"] and we're on 1.21.1, that's in range.
     */
    private boolean isVersionCompatible(List<String> gameVersions, String targetVersion) {
        if (gameVersions == null || gameVersions.isEmpty()) return false;

        // Exact match check first
        if (gameVersions.contains(targetVersion)) return true;

        // Extract major.minor prefix (e.g., "1.21" from "1.21.1")
        String majorMinor = getMajorMinorVersion(targetVersion);
        int targetPatch = getPatchVersion(targetVersion);

        // Check if major.minor only is listed (wildcard for all patches)
        if (gameVersions.contains(majorMinor)) return true;

        // Find min and max patch versions in the same major.minor family
        int minPatch = Integer.MAX_VALUE;
        int maxPatch = Integer.MIN_VALUE;
        boolean foundSameFamily = false;

        for (String v : gameVersions) {
            if (v.startsWith(majorMinor + ".") || v.equals(majorMinor)) {
                foundSameFamily = true;
                int patch = getPatchVersion(v);
                minPatch = Math.min(minPatch, patch);
                maxPatch = Math.max(maxPatch, patch);
            }
        }

        // If we found versions in the same family, check if target is in range
        if (foundSameFamily && targetPatch >= minPatch && targetPatch <= maxPatch) {
            return true;
        }

        return false;
    }

    /**
     * Extract major.minor version (e.g., "1.21" from "1.21.1")
     */
    private String getMajorMinorVersion(String version) {
        if (version == null) return "";
        String[] parts = version.split("\\.");
        if (parts.length >= 2) {
            return parts[0] + "." + parts[1];
        }
        return version;
    }

    /**
     * Extract patch version number (e.g., 1 from "1.21.1", 0 from "1.21")
     */
    private int getPatchVersion(String version) {
        if (version == null) return 0;
        String[] parts = version.split("\\.");
        if (parts.length >= 3) {
            try {
                return Integer.parseInt(parts[2]);
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        return 0; // "1.21" has patch 0
    }

    private void installVersion(VersionEntry entry) {
        this.state = State.DOWNLOADING;
        this.downloadingVersion = entry.version;

        Path modsDir = ModFileManager.INSTANCE.getModsDirectory();
        CompletableFuture<Path> downloadFuture;

        if ("Modrinth".equals(entry.source)) {
            downloadFuture = ModrinthClient.INSTANCE.downloadVersionById(
                entry.versionId,
                modsDir,
                progress -> {}
            );
        } else {
            int fileId = Integer.parseInt(entry.versionId);
            int modId = entry.cfModId();
            downloadFuture = CurseForgeClient.INSTANCE.getFiles(modId, Constants.MINECRAFT_VERSION,
                    CurseForgeClient.getLoaderType(Services.PLATFORM.getLoaderName()))
                .thenCompose(files -> {
                    for (CurseForgeFile f : files) {
                        if (f.id() == fileId) {
                            return CurseForgeClient.INSTANCE.downloadFile(f, modsDir, progress -> {});
                        }
                    }
                    return CompletableFuture.failedFuture(new Exception("File not found"));
                });
        }

        downloadFuture.thenAccept(path -> {
            // Delete old version
            ModFileManager.INSTANCE.deleteMod(modInfo.jarPath());
            Constants.LOG.info("Installed version {} of {}", entry.version, modInfo.displayName());

            this.minecraft.execute(() -> {
                this.state = State.COMPLETE;
            });
        }).exceptionally(ex -> {
            this.minecraft.execute(() -> {
                this.errorMessage = "Download failed: " + ex.getMessage();
                this.state = State.ERROR;
            });
            return null;
        });
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        int centerX = this.width / 2;

        // Title
        graphics.drawCenteredString(this.font, modInfo.displayName(), centerX, 10, 0xFFFFFF);

        // Current version info
        graphics.drawCenteredString(this.font, "Current: " + modInfo.version(), centerX, 25, 0xAAAAAA);

        // Status messages below the list
        int statusY = this.height - 45;
        switch (state) {
            case LOADING -> graphics.drawCenteredString(this.font, "Loading versions...", centerX, statusY, 0xFFFF55);
            case DOWNLOADING -> graphics.drawCenteredString(this.font, "Downloading " + downloadingVersion + "...", centerX, statusY, 0xFFFF55);
            case COMPLETE -> graphics.drawCenteredString(this.font, "Done! Restart Minecraft to apply.", centerX, statusY, 0x55FF55);
            case ERROR -> {
                if (errorMessage != null) {
                    String msg = errorMessage.length() > 50 ? errorMessage.substring(0, 47) + "..." : errorMessage;
                    graphics.drawCenteredString(this.font, msg, centerX, statusY, 0xFF5555);
                }
            }
            default -> {}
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

    /**
     * Version entry data.
     */
    private record VersionEntry(
        String version,
        String name,
        String type,
        String date,
        String source,
        String versionId,
        int cfModId,
        boolean isCurrent,
        boolean isCompatible
    ) {}

    /**
     * List widget for versions.
     */
    private class VersionListWidget extends ObjectSelectionList<VersionListWidget.Entry> {

        public VersionListWidget(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        public void addEntry(VersionEntry version) {
            this.addEntry(new Entry(version));
        }

        public void clearEntries() {
            // Use the parent's clear method
            super.clearEntries();
        }

        @Override
        public int getRowWidth() {
            return this.width - 20;
        }

        @Override
        protected int getScrollbarPosition() {
            return this.getX() + this.width - 6;
        }

        private class Entry extends ObjectSelectionList.Entry<Entry> {
            private final VersionEntry version;
            private final Button installButton;

            public Entry(VersionEntry version) {
                this.version = version;
                this.installButton = Button.builder(
                    Component.literal(version.isCurrent ? "Current" : "Install"),
                    btn -> {
                        if (!version.isCurrent && state == State.READY) {
                            installVersion(version);
                        }
                    }
                ).bounds(0, 0, 60, 20).build();
                this.installButton.active = !version.isCurrent && state == State.READY;
            }

            @Override
            public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                              int mouseX, int mouseY, boolean hovered, float partialTick) {
                Minecraft mc = Minecraft.getInstance();

                // Version name (truncate if too long, dim if incompatible)
                String displayVersion = version.version;
                if (displayVersion.length() > 20) {
                    displayVersion = displayVersion.substring(0, 17) + "...";
                }
                int nameColor = version.isCurrent ? 0x55FF55 : (version.isCompatible ? 0xFFFFFF : 0x888888);
                graphics.drawString(mc.font, displayVersion, left + 4, top + 4, nameColor);

                // Type badge (after version name)
                int typeColor = switch (version.type) {
                    case "release" -> 0x55FF55;
                    case "beta" -> 0xFFFF55;
                    case "alpha" -> 0xFF5555;
                    default -> 0xAAAAAA;
                };
                String typeText = "[" + version.type + "]";
                int versionWidth = mc.font.width(displayVersion);
                graphics.drawString(mc.font, typeText, left + 8 + versionWidth, top + 4, typeColor);

                // Compatibility warning
                if (!version.isCompatible) {
                    int typeWidth = mc.font.width(typeText);
                    graphics.drawString(mc.font, "(wrong MC)", left + 12 + versionWidth + typeWidth, top + 4, 0xFF5555);
                }

                // Date on second line
                graphics.drawString(mc.font, version.date, left + 4, top + 16, 0x888888);

                // Install button
                installButton.setX(left + width - 65);
                installButton.setY(top + 4);
                installButton.active = !version.isCurrent && state == State.READY;
                installButton.render(graphics, mouseX, mouseY, partialTick);
            }

            @Override
            public boolean mouseClicked(double mouseX, double mouseY, int button) {
                if (installButton.isMouseOver(mouseX, mouseY)) {
                    installButton.onPress();
                    return true;
                }
                return super.mouseClicked(mouseX, mouseY, button);
            }

            @Override
            public Component getNarration() {
                return Component.literal(version.version);
            }
        }
    }
}
