package com.nighthunter.modmanager.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.api.response.ModrinthProject;
import com.nighthunter.modmanager.api.response.ModrinthVersion;
import com.nighthunter.modmanager.data.ModSource;
import com.nighthunter.modmanager.data.SearchResult;

import java.lang.reflect.Type;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Client for the Modrinth API v2.
 */
public class ModrinthClient extends ApiClient {
    public static final ModrinthClient INSTANCE = new ModrinthClient();

    private static final String SEARCH_API = Constants.MODRINTH_API + "/search";
    private static final String PROJECT_API = Constants.MODRINTH_API + "/project";
    private static final String VERSION_FILES_API = Constants.MODRINTH_API + "/version_files";

    private static final Map<String, String> DEFAULT_HEADERS = Map.of();
    private static final Type VERSION_LIST_TYPE = new TypeToken<List<ModrinthVersion>>(){}.getType();

    private ModrinthClient() {}

    public CompletableFuture<List<SearchResult>> search(String query, String loader, String gameVersion, int offset, int limit) {
        return search(query, loader, gameVersion, offset, limit, null);
    }

    public CompletableFuture<List<SearchResult>> search(String query, String loader, String gameVersion, int offset, int limit, Set<String> installedModIds) {
        String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8);
        String facets = String.format("[[\"project_type:mod\"],[\"categories:%s\"],[\"versions:%s\"]]",
            loader, gameVersion);
        String encodedFacets = URLEncoder.encode(facets, StandardCharsets.UTF_8);

        String url = String.format("%s?query=%s&facets=%s&offset=%d&limit=%d",
            SEARCH_API, encodedQuery, encodedFacets, offset, limit);

        return get(url, DEFAULT_HEADERS).thenApply(response -> {
            JsonObject json = GSON.fromJson(response, JsonObject.class);
            JsonArray hits = json.getAsJsonArray("hits");

            List<SearchResult> results = new ArrayList<>();
            for (var hit : hits) {
                JsonObject obj = hit.getAsJsonObject();
                String projectId = obj.get("project_id").getAsString();

                results.add(new SearchResult(
                    projectId,
                    obj.has("slug") ? obj.get("slug").getAsString() : projectId,
                    obj.get("title").getAsString(),
                    obj.has("author") ? obj.get("author").getAsString() : "Unknown",
                    obj.has("description") ? obj.get("description").getAsString() : "",
                    obj.has("icon_url") && !obj.get("icon_url").isJsonNull() ? obj.get("icon_url").getAsString() : null,
                    obj.has("downloads") ? obj.get("downloads").getAsLong() : 0,
                    ModSource.MODRINTH,
                    obj.has("latest_version") ? obj.get("latest_version").getAsString() : null,
                    installedModIds != null && installedModIds.contains(projectId)
                ));
            }
            return results;
        });
    }

    public CompletableFuture<ModrinthProject> getProject(String projectId) {
        String url = PROJECT_API + "/" + URLEncoder.encode(projectId, StandardCharsets.UTF_8);
        return get(url, DEFAULT_HEADERS).thenApply(response ->
            GSON.fromJson(response, ModrinthProject.class));
    }

    public CompletableFuture<List<ModrinthVersion>> getVersions(String projectId, String loader, String gameVersion) {
        String loaders = URLEncoder.encode("[\"" + loader + "\"]", StandardCharsets.UTF_8);
        String versions = URLEncoder.encode("[\"" + gameVersion + "\"]", StandardCharsets.UTF_8);
        String url = String.format("%s/%s/version?loaders=%s&game_versions=%s",
            PROJECT_API, URLEncoder.encode(projectId, StandardCharsets.UTF_8), loaders, versions);

        return get(url, DEFAULT_HEADERS).thenApply(response ->
            GSON.fromJson(response, VERSION_LIST_TYPE));
    }

    /**
     * Get all versions for a project filtered only by loader (no game version filter).
     * Useful for version selection screens where users want to see all available versions.
     */
    public CompletableFuture<List<ModrinthVersion>> getAllVersions(String projectId, String loader) {
        String loaders = URLEncoder.encode("[\"" + loader + "\"]", StandardCharsets.UTF_8);
        String url = String.format("%s/%s/version?loaders=%s",
            PROJECT_API, URLEncoder.encode(projectId, StandardCharsets.UTF_8), loaders);

        return get(url, DEFAULT_HEADERS).thenApply(response ->
            GSON.fromJson(response, VERSION_LIST_TYPE));
    }

    public CompletableFuture<Optional<ModrinthVersion>> identifyByHash(String sha1Hash) {
        String requestBody = String.format("{\"hashes\":[\"%s\"],\"algorithm\":\"sha1\"}", sha1Hash);

        return post(VERSION_FILES_API, requestBody, DEFAULT_HEADERS).thenApply(response -> {
            JsonObject json = GSON.fromJson(response, JsonObject.class);
            if (json.has(sha1Hash)) {
                return Optional.of(GSON.fromJson(json.get(sha1Hash), ModrinthVersion.class));
            }
            return Optional.empty();
        });
    }

    public CompletableFuture<Optional<ModrinthVersion>> getLatestVersion(String projectId, String loader, String gameVersion) {
        return getVersions(projectId, loader, gameVersion).thenApply(versions ->
            versions.isEmpty() ? Optional.empty() : Optional.of(versions.get(0)));
    }

    public CompletableFuture<Path> downloadVersion(ModrinthVersion version, Path targetDir, Consumer<DownloadProgress> progressCallback) {
        String url = version.getDownloadUrl();
        if (url == null) {
            return CompletableFuture.failedFuture(new ApiException("No download URL available"));
        }

        String filename = version.getFilename();
        if (filename == null) {
            filename = version.project_id() + "-" + version.version_number() + ".jar";
        }

        Path targetPath = targetDir.resolve(filename);
        return downloadFile(url, targetPath, progressCallback);
    }

    public CompletableFuture<Path> downloadLatest(String projectId, String loader, String gameVersion, Path targetDir, Consumer<DownloadProgress> progressCallback) {
        return getLatestVersion(projectId, loader, gameVersion)
            .thenCompose(optVersion -> {
                if (optVersion.isEmpty()) {
                    return CompletableFuture.failedFuture(
                        new ApiException("No compatible version found for " + projectId));
                }
                return downloadVersion(optVersion.get(), targetDir, progressCallback);
            });
    }

    public CompletableFuture<ModrinthVersion> getVersion(String versionId) {
        String url = Constants.MODRINTH_API + "/version/" + URLEncoder.encode(versionId, StandardCharsets.UTF_8);
        return get(url, DEFAULT_HEADERS).thenApply(response ->
            GSON.fromJson(response, ModrinthVersion.class));
    }

    public CompletableFuture<Path> downloadVersionById(String versionId, Path targetDir, Consumer<DownloadProgress> progressCallback) {
        return getVersion(versionId).thenCompose(version -> downloadVersion(version, targetDir, progressCallback));
    }

    public List<String> getRequiredDependencies(ModrinthVersion version) {
        if (version.dependencies() == null) {
            return List.of();
        }
        return version.dependencies().stream()
            .filter(ModrinthVersion.ModrinthDependency::isRequired)
            .map(ModrinthVersion.ModrinthDependency::project_id)
            .filter(Objects::nonNull)
            .toList();
    }

    public List<String> getOptionalDependencies(ModrinthVersion version) {
        if (version.dependencies() == null) {
            return List.of();
        }
        return version.dependencies().stream()
            .filter(ModrinthVersion.ModrinthDependency::isOptional)
            .map(ModrinthVersion.ModrinthDependency::project_id)
            .filter(Objects::nonNull)
            .toList();
    }
}
