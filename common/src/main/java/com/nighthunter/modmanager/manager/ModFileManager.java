package com.nighthunter.modmanager.manager;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.platform.Services;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Manages mod files: download, delete, disable, enable, and pending updates.
 */
public class ModFileManager {
    public static final ModFileManager INSTANCE = new ModFileManager();

    private static final String DISABLED_FOLDER = "disabled_mods";
    private static final String PENDING_FOLDER = ".modmanager_pending";
    private static final String MANIFEST_FILE = "manifest.json";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type PENDING_LIST_TYPE = new TypeToken<List<PendingUpdate>>(){}.getType();

    private Path modsDir;
    private Path disabledDir;
    private Path pendingDir;
    private Path manifestPath;

    private ModFileManager() {}

    public void initialize() {
        this.modsDir = Services.PLATFORM.getModsDirectory();
        this.disabledDir = modsDir.resolve(DISABLED_FOLDER);
        this.pendingDir = modsDir.resolve(PENDING_FOLDER);
        this.manifestPath = pendingDir.resolve(MANIFEST_FILE);

        try {
            Files.createDirectories(disabledDir);
            Files.createDirectories(pendingDir);
        } catch (IOException e) {
            Constants.LOG.error("Failed to create mod manager directories", e);
        }
    }

    public Path getModsDirectory() {
        return modsDir;
    }

    public Path getDisabledDirectory() {
        return disabledDir;
    }

    public CompletableFuture<Path> downloadMod(String url, String filename, String taskId, Consumer<DownloadManager.DownloadProgress> progressCallback) {
        Path targetPath = modsDir.resolve(filename);
        return DownloadManager.INSTANCE.download(url, targetPath, taskId, progressCallback);
    }

    public CompletableFuture<Path> downloadPendingUpdate(String url, String filename, String taskId, Path oldModPath, Consumer<DownloadManager.DownloadProgress> progressCallback) {
        Path pendingPath = pendingDir.resolve(filename + ".pending");

        return DownloadManager.INSTANCE.download(url, pendingPath, taskId, progressCallback)
            .thenApply(downloadedPath -> {
                addPendingUpdate(oldModPath, downloadedPath, filename);
                return downloadedPath;
            });
    }

    public boolean deleteMod(Path modPath) {
        try {
            Files.deleteIfExists(modPath);
            Constants.LOG.info("Deleted mod: {}", modPath);
            return true;
        } catch (IOException e) {
            Constants.LOG.error("Failed to delete mod: {}", modPath, e);
            return false;
        }
    }

    public boolean disableMod(Path modPath) {
        try {
            Path targetPath = disabledDir.resolve(modPath.getFileName());
            Files.move(modPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
            Constants.LOG.info("Disabled mod: {} -> {}", modPath, targetPath);
            return true;
        } catch (IOException e) {
            Constants.LOG.error("Failed to disable mod: {}", modPath, e);
            return false;
        }
    }

    public boolean enableMod(Path modPath) {
        try {
            Path targetPath = modsDir.resolve(modPath.getFileName());
            Files.move(modPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
            Constants.LOG.info("Enabled mod: {} -> {}", modPath, targetPath);
            return true;
        } catch (IOException e) {
            Constants.LOG.error("Failed to enable mod: {}", modPath, e);
            return false;
        }
    }

    public List<Path> getDisabledMods() {
        List<Path> disabled = new ArrayList<>();
        try (Stream<Path> stream = Files.list(disabledDir)) {
            stream.filter(p -> p.toString().endsWith(".jar")).forEach(disabled::add);
        } catch (IOException e) {
            Constants.LOG.error("Failed to list disabled mods", e);
        }
        return disabled;
    }

    private void addPendingUpdate(Path oldMod, Path newMod, String targetFilename) {
        List<PendingUpdate> pending = loadPendingUpdates();
        pending.add(new PendingUpdate(oldMod.toString(), newMod.toString(), targetFilename, Instant.now().toString()));
        savePendingUpdates(pending);
    }

    public List<PendingUpdate> loadPendingUpdates() {
        if (!Files.exists(manifestPath)) {
            return new ArrayList<>();
        }
        try {
            String json = Files.readString(manifestPath);
            List<PendingUpdate> updates = GSON.fromJson(json, PENDING_LIST_TYPE);
            return updates != null ? updates : new ArrayList<>();
        } catch (IOException e) {
            Constants.LOG.error("Failed to load pending updates manifest", e);
            return new ArrayList<>();
        }
    }

    private void savePendingUpdates(List<PendingUpdate> updates) {
        try {
            Files.writeString(manifestPath, GSON.toJson(updates));
        } catch (IOException e) {
            Constants.LOG.error("Failed to save pending updates manifest", e);
        }
    }

    public int applyPendingUpdates() {
        List<PendingUpdate> pending = loadPendingUpdates();
        if (pending.isEmpty()) return 0;

        int applied = 0;
        List<PendingUpdate> remaining = new ArrayList<>();

        for (PendingUpdate update : pending) {
            try {
                Path oldMod = Path.of(update.oldFile);
                Path newMod = Path.of(update.newFile);
                Path targetPath = modsDir.resolve(update.targetFilename);

                if (Files.exists(oldMod)) Files.delete(oldMod);
                if (Files.exists(newMod)) {
                    Files.move(newMod, targetPath, StandardCopyOption.REPLACE_EXISTING);
                    applied++;
                    Constants.LOG.info("Applied pending update: {} -> {}", update.oldFile, targetPath);
                }
            } catch (IOException e) {
                Constants.LOG.error("Failed to apply pending update: {}", update, e);
                remaining.add(update);
            }
        }

        savePendingUpdates(remaining);
        if (applied > 0) Constants.LOG.info("Applied {} pending mod updates", applied);
        return applied;
    }

    public boolean hasPendingUpdates() {
        return !loadPendingUpdates().isEmpty();
    }

    public record PendingUpdate(String oldFile, String newFile, String targetFilename, String timestamp) {}
}
