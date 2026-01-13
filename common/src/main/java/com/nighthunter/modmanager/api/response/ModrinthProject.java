package com.nighthunter.modmanager.api.response;

import java.util.List;

/**
 * Represents a project (mod) from the Modrinth API.
 */
public record ModrinthProject(
    String id,
    String slug,
    String title,
    String description,
    String body,
    String icon_url,
    String project_type,
    int downloads,
    String team,
    List<String> categories,
    List<String> versions,
    List<String> game_versions,
    List<String> loaders,
    ModrinthLicense license,
    String source_url,
    String issues_url,
    String wiki_url,
    String discord_url
) {
    public String getAuthorName() {
        return team != null ? team : "Unknown";
    }
}
