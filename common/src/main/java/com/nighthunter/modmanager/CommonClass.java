package com.nighthunter.modmanager;

import com.nighthunter.modmanager.integration.AutomodpackIntegration;
import com.nighthunter.modmanager.manager.ModFileManager;
import com.nighthunter.modmanager.platform.Services;

/**
 * Common initialization class called by all loader entry points.
 */
public class CommonClass {
    /** Private constructor to prevent instantiation. */
    private CommonClass() {}

    /**
     * Initializes the mod. Called from each loader's entry point.
     */
    public static void init() {
        Constants.LOG.info("ModManager initializing on {}", Services.PLATFORM.getPlatformName());

        // Initialize mod file manager
        ModFileManager.INSTANCE.initialize();

        // Apply any pending updates from previous session
        int applied = ModFileManager.INSTANCE.applyPendingUpdates();
        if (applied > 0) {
            Constants.LOG.info("Applied {} pending mod update(s)", applied);
        }

        // Initialize Automodpack integration
        AutomodpackIntegration.initialize();

        // Start async update check
        UpdateChecker.checkForUpdates()
            .thenRun(() -> {
                int updateCount = UpdateChecker.getAvailableUpdates().size();
                if (updateCount > 0) {
                    Constants.LOG.info("Update check complete. Found {} update(s) available!", updateCount);
                    UpdateChecker.getAvailableUpdates().forEach(update ->
                        Constants.LOG.info("  - {}: {} -> {} ({})",
                            update.modName(), update.currentVersion(),
                            update.latestVersion(), update.source()));
                } else {
                    Constants.LOG.info("Update check complete. All mods are up to date.");
                }
            })
            .exceptionally(ex -> {
                Constants.LOG.error("Update check failed", ex);
                return null;
            });
    }
}
