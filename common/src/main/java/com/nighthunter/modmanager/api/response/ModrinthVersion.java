package com.nighthunter.modmanager.api.response;

import java.util.List;

/**
 * Represents a version of a project from the Modrinth API.
 */
public record ModrinthVersion(
    String id,
    String project_id,
    String name,
    String version_number,
    String changelog,
    List<ModrinthFile> files,
    List<ModrinthDependency> dependencies,
    List<String> game_versions,
    List<String> loaders,
    String version_type,
    boolean featured,
    String date_published,
    int downloads
) {
    public ModrinthFile getPrimaryFile() {
        if (files == null || files.isEmpty()) {
            return null;
        }
        return files.stream()
            .filter(f -> f.primary() != null && f.primary())
            .findFirst()
            .orElse(files.get(0));
    }

    public String getDownloadUrl() {
        ModrinthFile primary = getPrimaryFile();
        return primary != null ? primary.url() : null;
    }

    public String getFilename() {
        ModrinthFile primary = getPrimaryFile();
        return primary != null ? primary.filename() : null;
    }

    public record ModrinthFile(
        String url,
        String filename,
        Boolean primary,
        long size,
        ModrinthHashes hashes
    ) {}

    public record ModrinthHashes(
        String sha1,
        String sha512
    ) {}

    public record ModrinthDependency(
        String version_id,
        String project_id,
        String file_name,
        String dependency_type
    ) {
        public boolean isRequired() {
            return "required".equals(dependency_type);
        }

        public boolean isOptional() {
            return "optional".equals(dependency_type);
        }
    }
}
