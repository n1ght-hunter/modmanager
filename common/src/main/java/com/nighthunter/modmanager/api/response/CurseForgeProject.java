package com.nighthunter.modmanager.api.response;

import java.util.List;

/**
 * Represents a mod from the CurseForge API.
 */
public record CurseForgeProject(
    int id,
    int gameId,
    String name,
    String slug,
    String summary,
    int downloadCount,
    boolean isAvailable,
    int thumbsUpCount,
    int primaryCategoryId,
    List<CurseForgeCategory> categories,
    List<CurseForgeAuthor> authors,
    CurseForgeLogo logo,
    List<CurseForgeFile> latestFiles,
    int mainFileId,
    int status,
    String dateCreated,
    String dateModified,
    String dateReleased
) {
    public String getAuthorName() {
        if (authors != null && !authors.isEmpty()) {
            return authors.get(0).name();
        }
        return "Unknown";
    }

    public String getLogoUrl() {
        return logo != null ? logo.url() : null;
    }

    public record CurseForgeCategory(
        int id,
        int gameId,
        String name,
        String slug,
        String url,
        String iconUrl
    ) {}

    public record CurseForgeAuthor(
        int id,
        String name,
        String url
    ) {}

    public record CurseForgeLogo(
        int id,
        int modId,
        String title,
        String description,
        String url
    ) {}
}
