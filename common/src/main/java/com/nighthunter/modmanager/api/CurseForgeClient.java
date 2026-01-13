package com.nighthunter.modmanager.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.api.response.CurseForgeFile;
import com.nighthunter.modmanager.api.response.CurseForgeProject;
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
 * Client for the CurseForge API v1.
 */
public class CurseForgeClient extends ApiClient {
    public static final CurseForgeClient INSTANCE = new CurseForgeClient();

    private static final String MODS_API = Constants.CURSEFORGE_API + "/mods";
    private static final String FINGERPRINTS_API = Constants.CURSEFORGE_API + "/fingerprints";

    private static final int MINECRAFT_GAME_ID = 432;
    private static final int MODS_CLASS_ID = 6;

    public static final int LOADER_FABRIC = 4;
    public static final int LOADER_NEOFORGE = 6;

    private static final Map<String, String> API_HEADERS = Map.of(
        "x-api-key", Constants.CURSEFORGE_API_KEY
    );

    private static final Type FILE_LIST_TYPE = new TypeToken<List<CurseForgeFile>>(){}.getType();

    private CurseForgeClient() {}

    public static int getLoaderType(String loaderName) {
        return "neoforge".equalsIgnoreCase(loaderName) ? LOADER_NEOFORGE : LOADER_FABRIC;
    }

    public CompletableFuture<List<SearchResult>> search(String query, String gameVersion, int modLoaderType, int offset, int limit) {
        return search(query, gameVersion, modLoaderType, offset, limit, null);
    }

    public CompletableFuture<List<SearchResult>> search(String query, String gameVersion, int modLoaderType, int offset, int limit, Set<String> installedModIds) {
        String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8);
        String encodedVersion = URLEncoder.encode(gameVersion, StandardCharsets.UTF_8);

        String url = String.format("%s/search?gameId=%d&classId=%d&searchFilter=%s&gameVersion=%s&modLoaderType=%d&index=%d&pageSize=%d",
            MODS_API, MINECRAFT_GAME_ID, MODS_CLASS_ID, encodedQuery, encodedVersion, modLoaderType, offset, limit);

        return get(url, API_HEADERS).thenApply(response -> {
            JsonObject json = GSON.fromJson(response, JsonObject.class);
            JsonArray data = json.getAsJsonArray("data");

            List<SearchResult> results = new ArrayList<>();
            for (var item : data) {
                JsonObject obj = item.getAsJsonObject();
                String modId = String.valueOf(obj.get("id").getAsInt());

                String iconUrl = null;
                if (obj.has("logo") && !obj.get("logo").isJsonNull()) {
                    JsonObject logo = obj.getAsJsonObject("logo");
                    if (logo.has("url") && !logo.get("url").isJsonNull()) {
                        iconUrl = logo.get("url").getAsString();
                    }
                }

                String author = "Unknown";
                if (obj.has("authors") && obj.getAsJsonArray("authors").size() > 0) {
                    author = obj.getAsJsonArray("authors").get(0).getAsJsonObject().get("name").getAsString();
                }

                String latestVersion = null;
                if (obj.has("latestFiles") && obj.getAsJsonArray("latestFiles").size() > 0) {
                    latestVersion = obj.getAsJsonArray("latestFiles").get(0).getAsJsonObject().get("displayName").getAsString();
                }

                results.add(new SearchResult(
                    modId,
                    obj.has("slug") ? obj.get("slug").getAsString() : modId,
                    obj.get("name").getAsString(),
                    author,
                    obj.has("summary") ? obj.get("summary").getAsString() : "",
                    iconUrl,
                    obj.has("downloadCount") ? obj.get("downloadCount").getAsLong() : 0,
                    ModSource.CURSEFORGE,
                    latestVersion,
                    installedModIds != null && installedModIds.contains(modId)
                ));
            }
            return results;
        });
    }

    public CompletableFuture<CurseForgeProject> getMod(int modId) {
        String url = MODS_API + "/" + modId;
        return get(url, API_HEADERS).thenApply(response -> {
            JsonObject json = GSON.fromJson(response, JsonObject.class);
            return GSON.fromJson(json.get("data"), CurseForgeProject.class);
        });
    }

    public CompletableFuture<List<CurseForgeFile>> getFiles(int modId, String gameVersion, int modLoaderType) {
        String encodedVersion = URLEncoder.encode(gameVersion, StandardCharsets.UTF_8);
        String url = String.format("%s/%d/files?gameVersion=%s&modLoaderType=%d",
            MODS_API, modId, encodedVersion, modLoaderType);

        return get(url, API_HEADERS).thenApply(response -> {
            JsonObject json = GSON.fromJson(response, JsonObject.class);
            return GSON.fromJson(json.get("data"), FILE_LIST_TYPE);
        });
    }

    /**
     * Get all files for a mod filtered only by loader type (no game version filter).
     * Useful for version selection screens where users want to see all available versions.
     */
    public CompletableFuture<List<CurseForgeFile>> getAllFiles(int modId, int modLoaderType) {
        String url = String.format("%s/%d/files?modLoaderType=%d&pageSize=50",
            MODS_API, modId, modLoaderType);

        return get(url, API_HEADERS).thenApply(response -> {
            JsonObject json = GSON.fromJson(response, JsonObject.class);
            return GSON.fromJson(json.get("data"), FILE_LIST_TYPE);
        });
    }

    public CompletableFuture<Optional<FingerprintMatch>> identifyByFingerprint(long fingerprint) {
        String requestBody = String.format("{\"fingerprints\":[%d]}", fingerprint);

        return post(FINGERPRINTS_API, requestBody, API_HEADERS).thenApply(response -> {
            JsonObject json = GSON.fromJson(response, JsonObject.class);
            JsonObject data = json.getAsJsonObject("data");
            JsonArray exactMatches = data.getAsJsonArray("exactMatches");

            if (exactMatches == null || exactMatches.isEmpty()) {
                return Optional.empty();
            }

            JsonObject match = exactMatches.get(0).getAsJsonObject();
            int modId = match.get("id").getAsInt();
            JsonObject fileObj = match.getAsJsonObject("file");
            CurseForgeFile file = GSON.fromJson(fileObj, CurseForgeFile.class);

            return Optional.of(new FingerprintMatch(modId, file));
        });
    }

    public CompletableFuture<Optional<CurseForgeFile>> getLatestFile(int modId, String gameVersion, int modLoaderType) {
        return getFiles(modId, gameVersion, modLoaderType).thenApply(files -> {
            if (files.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(files.get(0));
        });
    }

    /**
     * Get a specific file by mod ID and file ID.
     */
    public CompletableFuture<CurseForgeFile> getFile(int modId, int fileId) {
        String url = String.format("%s/%d/files/%d", MODS_API, modId, fileId);
        return get(url, API_HEADERS).thenApply(response -> {
            JsonObject json = GSON.fromJson(response, JsonObject.class);
            return GSON.fromJson(json.get("data"), CurseForgeFile.class);
        });
    }

    public CompletableFuture<Path> downloadFile(CurseForgeFile file, Path targetDir, Consumer<DownloadProgress> progressCallback) {
        String url = file.downloadUrl();
        if (url == null || url.isEmpty()) {
            url = String.format("https://edge.forgecdn.net/files/%d/%d/%s",
                file.id() / 1000, file.id() % 1000, file.fileName());
        }

        Path targetPath = targetDir.resolve(file.fileName());
        return downloadFile(url, targetPath, progressCallback);
    }

    public CompletableFuture<Path> downloadLatest(int modId, String gameVersion, int modLoaderType, Path targetDir, Consumer<DownloadProgress> progressCallback) {
        return getLatestFile(modId, gameVersion, modLoaderType)
            .thenCompose(optFile -> {
                if (optFile.isEmpty()) {
                    return CompletableFuture.failedFuture(
                        new ApiException("No compatible file found for mod " + modId));
                }
                return downloadFile(optFile.get(), targetDir, progressCallback);
            });
    }

    public List<Integer> getRequiredDependencies(CurseForgeFile file) {
        return file.getRequiredDependencies().stream()
            .map(CurseForgeFile.CurseForgeDependency::modId)
            .toList();
    }

    public List<Integer> getOptionalDependencies(CurseForgeFile file) {
        return file.getOptionalDependencies().stream()
            .map(CurseForgeFile.CurseForgeDependency::modId)
            .toList();
    }

    public record FingerprintMatch(int modId, CurseForgeFile file) {}
}
