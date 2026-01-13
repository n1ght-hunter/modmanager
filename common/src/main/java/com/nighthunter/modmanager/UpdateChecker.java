package com.nighthunter.modmanager;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.nighthunter.modmanager.api.response.CurseForgeFile;
import com.nighthunter.modmanager.data.ModInfo;
import com.nighthunter.modmanager.data.UpdateInfo;
import com.nighthunter.modmanager.platform.Services;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Core update checking logic for Modrinth and CurseForge APIs.
 */
public class UpdateChecker {
    /** Private constructor to prevent instantiation. */
    private UpdateChecker() {}

    private static final List<UpdateInfo> availableUpdates = new CopyOnWriteArrayList<>();
    private static volatile boolean checkComplete = false;
    private static final Gson GSON = new Gson();

    private static final HttpClient httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build();

    /**
     * Starts the asynchronous update check for all installed mods.
     *
     * @return A CompletableFuture that completes when all checks are done
     */
    public static CompletableFuture<Void> checkForUpdates() {
        return CompletableFuture.runAsync(() -> {
            try {
                List<ModInfo> mods = Services.PLATFORM.discoverMods();
                Constants.LOG.info("Checking {} mods for updates...", mods.size());

                for (ModInfo mod : mods) {
                    try {
                        // Try Modrinth first, then CurseForge
                        Optional<UpdateInfo> update = checkModrinth(mod);
                        if (update.isEmpty()) {
                            update = checkCurseForge(mod);
                        }
                        update.ifPresent(availableUpdates::add);
                    } catch (Exception e) {
                        Constants.LOG.warn("Failed to check updates for {}: {}", mod.modId(), e.getMessage());
                    }
                }
            } finally {
                checkComplete = true;
            }
        });
    }

    /**
     * Checks Modrinth for updates using SHA-1 hash identification.
     */
    private static Optional<UpdateInfo> checkModrinth(ModInfo mod) {
        try {
            // Step 1: Identify the mod by SHA-1 hash
            String requestBody = String.format("{\"hashes\":[\"%s\"],\"algorithm\":\"sha1\"}", mod.sha1Hash());

            HttpRequest identifyRequest = HttpRequest.newBuilder()
                .uri(URI.create(Constants.MODRINTH_API + "/version_files"))
                .header("User-Agent", Constants.USER_AGENT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .timeout(Duration.ofSeconds(15))
                .build();

            HttpResponse<String> identifyResponse = httpClient.send(identifyRequest, HttpResponse.BodyHandlers.ofString());

            if (identifyResponse.statusCode() != 200) {
                return Optional.empty();
            }

            JsonObject versionFiles = GSON.fromJson(identifyResponse.body(), JsonObject.class);
            if (!versionFiles.has(mod.sha1Hash())) {
                return Optional.empty(); // Mod not found on Modrinth
            }

            JsonObject versionInfo = versionFiles.getAsJsonObject(mod.sha1Hash());
            String projectId = versionInfo.get("project_id").getAsString();
            String currentVersionId = versionInfo.get("id").getAsString();

            // Step 2: Get all versions for this project filtered by loader and game version
            String loaderName = Services.PLATFORM.getLoaderName();
            String versionsUrl = String.format("%s/project/%s/version?loaders=[\"%s\"]&game_versions=[\"%s\"]",
                Constants.MODRINTH_API, projectId, loaderName, Constants.MINECRAFT_VERSION);

            HttpRequest versionsRequest = HttpRequest.newBuilder()
                .uri(URI.create(versionsUrl))
                .header("User-Agent", Constants.USER_AGENT)
                .GET()
                .timeout(Duration.ofSeconds(15))
                .build();

            HttpResponse<String> versionsResponse = httpClient.send(versionsRequest, HttpResponse.BodyHandlers.ofString());

            if (versionsResponse.statusCode() != 200) {
                return Optional.empty();
            }

            JsonArray versions = GSON.fromJson(versionsResponse.body(), JsonArray.class);
            if (versions.isEmpty()) {
                return Optional.empty();
            }

            // Versions are sorted by date, first is newest
            JsonObject latestVersion = versions.get(0).getAsJsonObject();
            String latestVersionId = latestVersion.get("id").getAsString();
            String latestVersionNumber = latestVersion.get("version_number").getAsString();

            // Step 3: Compare version IDs
            if (!latestVersionId.equals(currentVersionId)) {
                // Get download URL from the first file
                String downloadUrl = null;
                JsonArray files = latestVersion.getAsJsonArray("files");
                if (files != null && !files.isEmpty()) {
                    JsonObject primaryFile = files.get(0).getAsJsonObject();
                    downloadUrl = primaryFile.get("url").getAsString();
                }

                return Optional.of(new UpdateInfo(
                    mod.modId(),
                    mod.displayName(),
                    mod.version(),
                    latestVersionNumber,
                    downloadUrl,
                    "Modrinth"
                ));
            }

            return Optional.empty();
        } catch (Exception e) {
            Constants.LOG.debug("Modrinth check failed for {}: {}", mod.modId(), e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Checks CurseForge for updates using MurmurHash2 fingerprint identification.
     */
    private static Optional<UpdateInfo> checkCurseForge(ModInfo mod) {
        try {
            // Step 1: Identify the mod by fingerprint
            String requestBody = String.format("{\"fingerprints\":[%d]}", mod.murmurHash());

            HttpRequest identifyRequest = HttpRequest.newBuilder()
                .uri(URI.create(Constants.CURSEFORGE_API + "/fingerprints"))
                .header("x-api-key", Constants.CURSEFORGE_API_KEY)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .timeout(Duration.ofSeconds(15))
                .build();

            HttpResponse<String> identifyResponse = httpClient.send(identifyRequest, HttpResponse.BodyHandlers.ofString());

            if (identifyResponse.statusCode() != 200) {
                return Optional.empty();
            }

            JsonObject response = GSON.fromJson(identifyResponse.body(), JsonObject.class);
            JsonObject data = response.getAsJsonObject("data");
            JsonArray exactMatches = data.getAsJsonArray("exactMatches");

            if (exactMatches == null || exactMatches.isEmpty()) {
                return Optional.empty(); // Mod not found on CurseForge
            }

            JsonObject match = exactMatches.get(0).getAsJsonObject();
            int modId = match.get("id").getAsInt();
            JsonObject currentFile = match.getAsJsonObject("file");
            int currentFileId = currentFile.get("id").getAsInt();

            // Step 2: Get all files for this mod filtered by game version and mod loader
            // modLoaderType: 6 = NeoForge, 4 = Fabric
            int modLoaderType = Services.PLATFORM.getLoaderName().equals("neoforge") ? 6 : 4;
            String filesUrl = String.format("%s/mods/%d/files?gameVersion=%s&modLoaderType=%d",
                Constants.CURSEFORGE_API, modId,
                URLEncoder.encode(Constants.MINECRAFT_VERSION, StandardCharsets.UTF_8),
                modLoaderType);

            HttpRequest filesRequest = HttpRequest.newBuilder()
                .uri(URI.create(filesUrl))
                .header("x-api-key", Constants.CURSEFORGE_API_KEY)
                .GET()
                .timeout(Duration.ofSeconds(15))
                .build();

            HttpResponse<String> filesResponse = httpClient.send(filesRequest, HttpResponse.BodyHandlers.ofString());

            if (filesResponse.statusCode() != 200) {
                return Optional.empty();
            }

            JsonObject filesData = GSON.fromJson(filesResponse.body(), JsonObject.class);
            JsonArray files = filesData.getAsJsonArray("data");

            if (files == null || files.isEmpty()) {
                return Optional.empty();
            }

            // Files are sorted by ID (descending), first is newest
            JsonObject latestFile = files.get(0).getAsJsonObject();
            int latestFileId = latestFile.get("id").getAsInt();
            String latestFileName = latestFile.get("displayName").getAsString();

            // Step 3: Compare file IDs
            if (latestFileId > currentFileId) {
                // CurseForge may not always provide direct download URLs
                String downloadUrl = null;
                JsonElement urlElement = latestFile.get("downloadUrl");
                if (urlElement != null && !urlElement.isJsonNull()) {
                    downloadUrl = urlElement.getAsString();
                }

                return Optional.of(new UpdateInfo(
                    mod.modId(),
                    mod.displayName(),
                    mod.version(),
                    CurseForgeFile.extractVersion(latestFileName),
                    downloadUrl,
                    "CurseForge"
                ));
            }

            return Optional.empty();
        } catch (Exception e) {
            Constants.LOG.debug("CurseForge check failed for {}: {}", mod.modId(), e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Gets the list of available updates.
     *
     * @return An unmodifiable list of UpdateInfo
     */
    public static List<UpdateInfo> getAvailableUpdates() {
        return Collections.unmodifiableList(availableUpdates);
    }

    /**
     * Checks if the update check has completed.
     *
     * @return true if the check is complete
     */
    public static boolean isCheckComplete() {
        return checkComplete;
    }

    /**
     * Clears the update list and resets the check status.
     */
    public static void reset() {
        availableUpdates.clear();
        checkComplete = false;
    }
}
