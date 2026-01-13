package com.nighthunter.modmanager.integration;

import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.platform.Services;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

/**
 * Integration with Automodpack mod for detecting server-synced modpacks.
 *
 * Automodpack works by syncing mods from server to client. The synced mods are stored
 * in a separate folder (~/automodpack/modpacks/{server}/mods/) NOT in the normal mods folder.
 *
 * Mods in the normal mods/ folder are player-added mods that are NOT managed by Automodpack.
 * This integration helps inform users when Automodpack is present.
 *
 * @see <a href="https://moddedmc.wiki/en/project/automodpack/latest/docs/technicals/file-structure">Automodpack File Structure</a>
 */
public class AutomodpackIntegration {
    private static final String AUTOMODPACK_MOD_ID = "automodpack";
    private static final String AUTOMODPACK_FOLDER = "automodpack";
    private static final String MODPACKS_FOLDER = "modpacks";

    private static volatile boolean initialized = false;
    private static volatile boolean automodpackInstalled = false;
    private static final List<ModpackInfo> activeModpacks = new ArrayList<>();

    private AutomodpackIntegration() {}

    /**
     * Initializes the integration by checking if Automodpack is installed.
     */
    public static void initialize() {
        if (initialized) return;

        automodpackInstalled = Services.PLATFORM.isModLoaded(AUTOMODPACK_MOD_ID);
        if (automodpackInstalled) {
            Constants.LOG.info("Automodpack detected - scanning for active modpacks");
            scanModpacks();
        }

        initialized = true;
    }

    /**
     * Returns true if Automodpack is installed.
     */
    public static boolean isInstalled() {
        if (!initialized) initialize();
        return automodpackInstalled;
    }

    /**
     * Returns information about active modpacks managed by Automodpack.
     */
    public static List<ModpackInfo> getActiveModpacks() {
        if (!initialized) initialize();
        return Collections.unmodifiableList(activeModpacks);
    }

    /**
     * Gets the count of mods managed by Automodpack across all active modpacks.
     */
    public static int getManagedModCount() {
        if (!initialized) initialize();
        return activeModpacks.stream().mapToInt(m -> m.modCount).sum();
    }

    /**
     * Scans for active modpacks in the Automodpack folder.
     * Automodpack stores modpacks in ~/automodpack/modpacks/{server}/
     */
    private static void scanModpacks() {
        activeModpacks.clear();

        Path gameDir = Services.PLATFORM.getGameDirectory();
        Path automodpackDir = gameDir.resolve(AUTOMODPACK_FOLDER);
        Path modpacksDir = automodpackDir.resolve(MODPACKS_FOLDER);

        if (!Files.isDirectory(modpacksDir)) {
            Constants.LOG.debug("Automodpack modpacks folder not found at {}", modpacksDir);
            return;
        }

        // Each subdirectory in modpacks/ is a server modpack
        try (Stream<Path> dirs = Files.list(modpacksDir)) {
            dirs.filter(Files::isDirectory).forEach(serverDir -> {
                String serverName = serverDir.getFileName().toString();
                Path modsDir = serverDir.resolve("mods");

                int modCount = 0;
                if (Files.isDirectory(modsDir)) {
                    try (Stream<Path> mods = Files.list(modsDir)) {
                        modCount = (int) mods.filter(p -> p.toString().endsWith(".jar")).count();
                    } catch (IOException e) {
                        Constants.LOG.debug("Failed to count mods in {}", modsDir);
                    }
                }

                if (modCount > 0) {
                    activeModpacks.add(new ModpackInfo(serverName, modCount, serverDir));
                    Constants.LOG.info("Found Automodpack modpack '{}' with {} mods", serverName, modCount);
                }
            });
        } catch (IOException e) {
            Constants.LOG.error("Failed to scan Automodpack modpacks directory", e);
        }
    }

    /**
     * Refreshes the modpack list.
     */
    public static void refresh() {
        if (automodpackInstalled) {
            scanModpacks();
        }
    }

    /**
     * Gets an informational message about Automodpack being active.
     * Returns null if Automodpack is not installed.
     */
    public static String getInfoMessage() {
        if (!automodpackInstalled) {
            return null;
        }

        int modCount = getManagedModCount();
        int packCount = activeModpacks.size();

        if (packCount == 0) {
            return "Automodpack is installed. Server mods will be synced when you connect.";
        } else if (packCount == 1) {
            return String.format("Automodpack is managing %d mods from server '%s'. " +
                "Mods shown here are your personal mods.", modCount, activeModpacks.get(0).name);
        } else {
            return String.format("Automodpack is managing %d mods from %d servers. " +
                "Mods shown here are your personal mods.", modCount, packCount);
        }
    }

    /**
     * Information about an Automodpack-managed modpack.
     */
    public record ModpackInfo(String name, int modCount, Path path) {}
}
