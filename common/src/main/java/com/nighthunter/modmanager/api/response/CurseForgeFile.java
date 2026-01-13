package com.nighthunter.modmanager.api.response;

import java.util.List;

/**
 * Represents a file (version) from the CurseForge API.
 */
public record CurseForgeFile(
    int id,
    int gameId,
    int modId,
    boolean isAvailable,
    String displayName,
    String fileName,
    int releaseType,
    int fileStatus,
    List<CurseForgeHash> hashes,
    String fileDate,
    long fileLength,
    long downloadCount,
    String downloadUrl,
    List<String> gameVersions,
    List<CurseForgeSortableGameVersion> sortableGameVersions,
    List<CurseForgeDependency> dependencies,
    int alternateFileId,
    boolean isServerPack,
    long fileFingerprint
) {
    public static final int RELEASE_TYPE_RELEASE = 1;
    public static final int RELEASE_TYPE_BETA = 2;
    public static final int RELEASE_TYPE_ALPHA = 3;

    public static final int RELATION_EMBEDDED = 1;
    public static final int RELATION_OPTIONAL = 2;
    public static final int RELATION_REQUIRED = 3;
    public static final int RELATION_TOOL = 4;
    public static final int RELATION_INCOMPATIBLE = 5;
    public static final int RELATION_INCLUDE = 6;

    public boolean isRelease() {
        return releaseType == RELEASE_TYPE_RELEASE;
    }

    /**
     * Extracts a clean version number from displayName/fileName.
     * CurseForge doesn't provide a separate version field, so we parse it.
     * Example: "appleskin-neoforge-mc1.21-3.0.7.jar" -> "3.0.7"
     */
    public String getVersionNumber() {
        return extractVersion(displayName != null ? displayName : fileName);
    }

    /**
     * Static helper to extract version from any CurseForge filename.
     */
    public static String extractVersion(String name) {
        if (name == null) return "";

        // Remove .jar extension
        if (name.endsWith(".jar")) {
            name = name.substring(0, name.length() - 4);
        }

        // Find version at end (after last dash followed by digit)
        int lastDash = name.lastIndexOf('-');
        while (lastDash > 0) {
            String afterDash = name.substring(lastDash + 1);
            if (!afterDash.isEmpty() && Character.isDigit(afterDash.charAt(0))) {
                return afterDash;
            }
            lastDash = name.lastIndexOf('-', lastDash - 1);
        }

        // Fallback: truncate if too long
        return name.length() > 20 ? name.substring(0, 17) + "..." : name;
    }

    public List<CurseForgeDependency> getRequiredDependencies() {
        if (dependencies == null) {
            return List.of();
        }
        return dependencies.stream()
            .filter(d -> d.relationType() == RELATION_REQUIRED)
            .toList();
    }

    public List<CurseForgeDependency> getOptionalDependencies() {
        if (dependencies == null) {
            return List.of();
        }
        return dependencies.stream()
            .filter(d -> d.relationType() == RELATION_OPTIONAL)
            .toList();
    }

    public record CurseForgeHash(
        String value,
        int algo
    ) {
        public static final int ALGO_SHA1 = 1;
        public static final int ALGO_MD5 = 2;
    }

    public record CurseForgeSortableGameVersion(
        String gameVersionName,
        String gameVersionPadded,
        String gameVersion,
        String gameVersionReleaseDate,
        int gameVersionTypeId
    ) {}

    public record CurseForgeDependency(
        int modId,
        int relationType
    ) {
        public boolean isRequired() {
            return relationType == RELATION_REQUIRED;
        }

        public boolean isOptional() {
            return relationType == RELATION_OPTIONAL;
        }

        public boolean isIncompatible() {
            return relationType == RELATION_INCOMPATIBLE;
        }
    }
}
