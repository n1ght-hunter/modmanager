package com.nighthunter.modmanager.data;

/**
 * Represents a mod search result from Modrinth or CurseForge.
 */
public record SearchResult(
    String projectId,
    String slug,
    String name,
    String author,
    String description,
    String iconUrl,
    long downloads,
    ModSource source,
    String latestVersion,
    boolean isInstalled
) {
    public String getFormattedDownloads() {
        if (downloads >= 1_000_000) {
            return String.format("%.1fM", downloads / 1_000_000.0);
        } else if (downloads >= 1_000) {
            return String.format("%.1fK", downloads / 1_000.0);
        }
        return String.valueOf(downloads);
    }

    public String getProjectUrl() {
        return source.getProjectUrl(slug != null ? slug : projectId);
    }
}
