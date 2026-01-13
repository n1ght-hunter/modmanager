package com.nighthunter.modmanager.platform.services;

import com.nighthunter.modmanager.data.ModInfo;

import java.nio.file.Path;
import java.util.List;

/**
 * Platform abstraction interface for loader-specific operations.
 * Implementations are provided by each loader module (NeoForge, Fabric)
 * and loaded via Java's ServiceLoader mechanism.
 */
public interface IPlatformHelper {

    /**
     * Gets the display name of the current platform.
     */
    String getPlatformName();

    /**
     * Gets the loader name for API queries.
     */
    String getLoaderName();

    /**
     * Discovers all installed mods and computes their hashes.
     */
    List<ModInfo> discoverMods();

    /**
     * Checks if the game is running in a development environment.
     */
    boolean isDevelopmentEnvironment();

    /**
     * Gets the mods directory.
     */
    Path getModsDirectory();

    /**
     * Gets the game directory (.minecraft).
     */
    Path getGameDirectory();

    /**
     * Gets the config directory.
     */
    Path getConfigDirectory();

    /**
     * Checks if a specific mod is loaded.
     */
    boolean isModLoaded(String modId);

    /**
     * Opens a URL in the system browser.
     */
    void openUrl(String url);
}
