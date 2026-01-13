package com.nighthunter.modmanager.gui;

import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.api.CurseForgeClient;
import com.nighthunter.modmanager.api.ModrinthClient;
import com.nighthunter.modmanager.api.response.CurseForgeFile;
import com.nighthunter.modmanager.api.response.ModrinthVersion;
import com.nighthunter.modmanager.data.ModSource;
import com.nighthunter.modmanager.data.SearchResult;
import com.nighthunter.modmanager.platform.Services;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Screen for selecting a specific version when installing a new mod.
 */
public class InstallVersionSelectScreen extends Screen {
    private final Screen parent;
    private final SearchResult mod;

    private VersionListWidget versionList;
    private Button showAllButton;
    private Button installLatestButton;

    private State state = State.LOADING;
    private String errorMessage;
    private boolean showAllVersions = false;

    private final List<VersionEntry> allVersions = new ArrayList<>();

    private enum State {
        LOADING,
        READY,
        ERROR
    }

    public InstallVersionSelectScreen(Screen parent, SearchResult mod) {
        super(Component.literal("Select Version"));
        this.parent = parent;
        this.mod = mod;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int listTop = 70;
        int listBottom = this.height - 50;

        // Show All toggle
        this.showAllButton = Button.builder(
            Component.literal(showAllVersions ? "Stable Only" : "Show All"),
            btn -> toggleShowAll()
        ).bounds(20, 45, 70, 20).build();
        this.addRenderableWidget(this.showAllButton);

        // Install Latest button
        this.installLatestButton = Button.builder(
            Component.literal("Install Latest"),
            btn -> installLatest()
        ).bounds(this.width - 110, 45, 90, 20).build();
        this.addRenderableWidget(this.installLatestButton);

        // Version list
        this.versionList = new VersionListWidget(this.minecraft, this.width - 40, listBottom - listTop, listTop, 28);
        this.versionList.setX(20);
        this.addRenderableWidget(this.versionList);

        // Back button
        this.addRenderableWidget(Button.builder(
            Component.literal("Back"),
            btn -> onClose()
        ).bounds(centerX - 50, this.height - 30, 100, 20).build());

        // Load versions
        if (allVersions.isEmpty()) {
            loadVersions();
        } else {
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
        for (VersionEntry v : allVersions) {
            if (!v.isCompatible()) continue;

            if (showAllVersions || "release".equals(v.type())) {
                this.versionList.addEntry(v);
            }
        }
    }

    private void loadVersions() {
        this.state = State.LOADING;
        String loader = Services.PLATFORM.getLoaderName();
        String gameVersion = Constants.MINECRAFT_VERSION;

        if (mod.source() == ModSource.MODRINTH) {
            loadModrinthVersions(loader, gameVersion);
        } else {
            loadCurseForgeVersions(loader, gameVersion);
        }
    }

    private void loadModrinthVersions(String loader, String gameVersion) {
        ModrinthClient.INSTANCE.getAllVersions(mod.projectId(), loader)
            .thenAccept(versions -> {
                this.minecraft.execute(() -> {
                    if (!versions.isEmpty()) {
                        for (ModrinthVersion v : versions) {
                            boolean isCompatible = isVersionCompatible(v.game_versions(), gameVersion);
                            allVersions.add(new VersionEntry(
                                v.version_number(),
                                v.name(),
                                v.version_type(),
                                formatDate(v.date_published()),
                                v.id(),
                                0,
                                isCompatible
                            ));
                        }
                        applyFilter();
                        this.state = State.READY;
                    } else {
                        this.errorMessage = "No versions found";
                        this.state = State.ERROR;
                    }
                });
            })
            .exceptionally(ex -> {
                this.minecraft.execute(() -> {
                    this.errorMessage = "Failed to load versions: " + ex.getMessage();
                    this.state = State.ERROR;
                });
                return null;
            });
    }

    private void loadCurseForgeVersions(String loader, String gameVersion) {
        int modId = Integer.parseInt(mod.projectId());
        int loaderType = CurseForgeClient.getLoaderType(loader);

        CurseForgeClient.INSTANCE.getAllFiles(modId, loaderType)
            .thenAccept(files -> {
                this.minecraft.execute(() -> {
                    if (!files.isEmpty()) {
                        for (CurseForgeFile f : files) {
                            String versionType = switch (f.releaseType()) {
                                case 1 -> "release";
                                case 2 -> "beta";
                                case 3 -> "alpha";
                                default -> "unknown";
                            };
                            boolean isCompatible = isVersionCompatible(f.gameVersions(), gameVersion);
                            allVersions.add(new VersionEntry(
                                f.getVersionNumber(),
                                f.fileName(),
                                versionType,
                                formatDate(f.fileDate()),
                                String.valueOf(f.id()),
                                modId,
                                isCompatible
                            ));
                        }
                        applyFilter();
                        this.state = State.READY;
                    } else {
                        this.errorMessage = "No versions found";
                        this.state = State.ERROR;
                    }
                });
            })
            .exceptionally(ex -> {
                this.minecraft.execute(() -> {
                    this.errorMessage = "Failed to load versions: " + ex.getMessage();
                    this.state = State.ERROR;
                });
                return null;
            });
    }

    private boolean isVersionCompatible(List<String> gameVersions, String targetVersion) {
        if (gameVersions == null || gameVersions.isEmpty()) return false;
        if (gameVersions.contains(targetVersion)) return true;

        String majorMinor = getMajorMinorVersion(targetVersion);
        int targetPatch = getPatchVersion(targetVersion);

        if (gameVersions.contains(majorMinor)) return true;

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

        return foundSameFamily && targetPatch >= minPatch && targetPatch <= maxPatch;
    }

    private String getMajorMinorVersion(String version) {
        if (version == null) return "";
        String[] parts = version.split("\\.");
        if (parts.length >= 2) {
            return parts[0] + "." + parts[1];
        }
        return version;
    }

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
        return 0;
    }

    private String formatDate(String isoDate) {
        if (isoDate == null) return "";
        if (isoDate.length() >= 10) {
            return isoDate.substring(0, 10);
        }
        return isoDate;
    }

    private void installLatest() {
        // Go directly to install confirm with no specific version (uses latest)
        this.minecraft.setScreen(new InstallConfirmScreen(this.parent, mod));
    }

    private void installVersion(VersionEntry entry) {
        // Create a modified SearchResult with the selected version info
        this.minecraft.setScreen(new InstallConfirmScreen(this.parent, mod, entry.versionId(), entry.cfModId()));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        int centerX = this.width / 2;

        // Title
        graphics.drawCenteredString(this.font, "Install: " + mod.name(), centerX, 10, 0xFFFFFF);

        // Subtitle
        graphics.drawCenteredString(this.font, "by " + mod.author() + " from " + mod.source().getDisplayName(), centerX, 25, 0xAAAAAA);

        // Status messages
        int statusY = this.height - 45;
        switch (state) {
            case LOADING -> graphics.drawCenteredString(this.font, "Loading versions...", centerX, statusY, 0xFFFF55);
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
        String versionId,
        int cfModId,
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
                    Component.literal("Install"),
                    btn -> installVersion(version)
                ).bounds(0, 0, 60, 20).build();
            }

            @Override
            public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                              int mouseX, int mouseY, boolean hovered, float partialTick) {
                Minecraft mc = Minecraft.getInstance();

                // Version name
                String displayVersion = version.version;
                if (displayVersion.length() > 20) {
                    displayVersion = displayVersion.substring(0, 17) + "...";
                }
                graphics.drawString(mc.font, displayVersion, left + 4, top + 4, 0xFFFFFF);

                // Type badge
                int typeColor = switch (version.type) {
                    case "release" -> 0x55FF55;
                    case "beta" -> 0xFFFF55;
                    case "alpha" -> 0xFF5555;
                    default -> 0xAAAAAA;
                };
                String typeText = "[" + version.type + "]";
                int versionWidth = mc.font.width(displayVersion);
                graphics.drawString(mc.font, typeText, left + 8 + versionWidth, top + 4, typeColor);

                // Date on second line
                graphics.drawString(mc.font, version.date, left + 4, top + 16, 0x888888);

                // Install button
                installButton.setX(left + width - 65);
                installButton.setY(top + 4);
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
