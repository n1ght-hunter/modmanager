package com.nighthunter.modmanager.data;

/**
 * Represents the source where a mod was obtained from.
 */
public enum ModSource {
    MODRINTH("Modrinth", "https://modrinth.com"),
    CURSEFORGE("CurseForge", "https://www.curseforge.com"),
    LOCAL("Local", null),
    UNKNOWN("Unknown", null);

    private final String displayName;
    private final String baseUrl;

    ModSource(String displayName, String baseUrl) {
        this.displayName = displayName;
        this.baseUrl = baseUrl;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    /**
     * Gets the URL to view a project on this source.
     */
    public String getProjectUrl(String projectId) {
        if (baseUrl == null || projectId == null) {
            return null;
        }
        return switch (this) {
            case MODRINTH -> baseUrl + "/mod/" + projectId;
            case CURSEFORGE -> baseUrl + "/minecraft/mc-mods/" + projectId;
            default -> null;
        };
    }
}
