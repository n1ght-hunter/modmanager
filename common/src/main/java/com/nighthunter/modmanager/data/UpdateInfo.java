package com.nighthunter.modmanager.data;

/**
 * Information about an available update.
 *
 * @param modId          The mod ID
 * @param modName        The human-readable mod name
 * @param currentVersion The currently installed version
 * @param latestVersion  The latest available version
 * @param downloadUrl    URL to download the update (may be null for CurseForge)
 * @param source         The source platform ("Modrinth" or "CurseForge")
 */
public record UpdateInfo(
    String modId,
    String modName,
    String currentVersion,
    String latestVersion,
    String downloadUrl,
    String source
) {}
