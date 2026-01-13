package com.nighthunter.modmanager.manager;

import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.api.CurseForgeClient;
import com.nighthunter.modmanager.api.ModrinthClient;
import com.nighthunter.modmanager.data.ModInfo;
import com.nighthunter.modmanager.data.ModSource;
import com.nighthunter.modmanager.data.ModStatus;
import com.nighthunter.modmanager.data.UpdateInfo;
import com.nighthunter.modmanager.platform.Services;
import com.nighthunter.modmanager.util.AsyncExecutor;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Manages the state of installed mods and coordinates updates.
 */
public class ModStateManager {
    public static final ModStateManager INSTANCE = new ModStateManager();

    private final Map<String, ModInfo> installedMods = new ConcurrentHashMap<>();
    private final Map<String, ModStatus> modStatuses = new ConcurrentHashMap<>();
    private final Map<String, UpdateInfo> availableUpdates = new ConcurrentHashMap<>();
    private final Map<String, ModSource> modSources = new ConcurrentHashMap<>();
    private final Map<String, String> modrinthProjectIds = new ConcurrentHashMap<>();
    private final Map<String, Integer> curseforgeModIds = new ConcurrentHashMap<>();

    private final List<Consumer<ModStateChange>> stateListeners = new CopyOnWriteArrayList<>();
    private final AtomicBoolean initialized = new AtomicBoolean(false);
    private final AtomicBoolean checkingUpdates = new AtomicBoolean(false);

    private ModStateManager() {}

    public CompletableFuture<Void> initialize() {
        if (initialized.getAndSet(true)) {
            return CompletableFuture.completedFuture(null);
        }
        return AsyncExecutor.runAsync(() -> {
            ModFileManager.INSTANCE.initialize();
            refreshInstalledMods();
        });
    }

    public void refreshInstalledMods() {
        installedMods.clear();
        modStatuses.clear();

        List<ModInfo> mods = Services.PLATFORM.discoverMods();
        for (ModInfo mod : mods) {
            installedMods.put(mod.modId(), mod);
            modStatuses.put(mod.modId(), ModStatus.UNKNOWN);
        }
        Constants.LOG.info("Discovered {} installed mods", mods.size());
        notifyStateChange(null, ModStatus.UNKNOWN);
    }

    public List<ModInfo> getInstalledMods() {
        return new ArrayList<>(installedMods.values());
    }

    public Optional<ModInfo> getMod(String modId) {
        return Optional.ofNullable(installedMods.get(modId));
    }

    public ModStatus getStatus(String modId) {
        return modStatuses.getOrDefault(modId, ModStatus.UNKNOWN);
    }

    public void setStatus(String modId, ModStatus status) {
        modStatuses.put(modId, status);
        notifyStateChange(modId, status);
    }

    public ModSource getSource(String modId) {
        return modSources.getOrDefault(modId, ModSource.UNKNOWN);
    }

    public Optional<String> getModrinthProjectId(String modId) {
        return Optional.ofNullable(modrinthProjectIds.get(modId));
    }

    public Optional<Integer> getCurseForgeModId(String modId) {
        return Optional.ofNullable(curseforgeModIds.get(modId));
    }

    public Optional<UpdateInfo> getUpdate(String modId) {
        return Optional.ofNullable(availableUpdates.get(modId));
    }

    public List<UpdateInfo> getAvailableUpdates() {
        return new ArrayList<>(availableUpdates.values());
    }

    public List<ModInfo> getModsWithUpdates() {
        return installedMods.values().stream()
            .filter(mod -> availableUpdates.containsKey(mod.modId()))
            .toList();
    }

    public CompletableFuture<Void> checkForUpdates() {
        if (checkingUpdates.getAndSet(true)) {
            return CompletableFuture.completedFuture(null);
        }

        return AsyncExecutor.runAsync(() -> {
            try {
                String loader = Services.PLATFORM.getLoaderName();
                String gameVersion = Constants.MINECRAFT_VERSION;
                int loaderType = CurseForgeClient.getLoaderType(loader);

                for (ModInfo mod : installedMods.values()) {
                    setStatus(mod.modId(), ModStatus.CHECKING);
                    try {
                        var modrinthResult = ModrinthClient.INSTANCE.identifyByHash(mod.sha1Hash()).join();

                        if (modrinthResult.isPresent()) {
                            var version = modrinthResult.get();
                            modSources.put(mod.modId(), ModSource.MODRINTH);
                            modrinthProjectIds.put(mod.modId(), version.project_id());

                            var latestOpt = ModrinthClient.INSTANCE.getLatestVersion(version.project_id(), loader, gameVersion).join();
                            if (latestOpt.isPresent()) {
                                var latest = latestOpt.get();
                                if (!latest.id().equals(version.id())) {
                                    availableUpdates.put(mod.modId(), new UpdateInfo(
                                        mod.modId(), mod.displayName(), mod.version(),
                                        latest.version_number(), latest.getDownloadUrl(), "Modrinth"
                                    ));
                                    setStatus(mod.modId(), ModStatus.UPDATE_AVAILABLE);
                                    continue;
                                }
                            }
                            setStatus(mod.modId(), ModStatus.UP_TO_DATE);
                            continue;
                        }

                        var curseResult = CurseForgeClient.INSTANCE.identifyByFingerprint(mod.murmurHash()).join();
                        if (curseResult.isPresent()) {
                            var match = curseResult.get();
                            modSources.put(mod.modId(), ModSource.CURSEFORGE);
                            curseforgeModIds.put(mod.modId(), match.modId());

                            var latestOpt = CurseForgeClient.INSTANCE.getLatestFile(match.modId(), gameVersion, loaderType).join();
                            if (latestOpt.isPresent()) {
                                var latest = latestOpt.get();
                                if (latest.id() > match.file().id()) {
                                    availableUpdates.put(mod.modId(), new UpdateInfo(
                                        mod.modId(), mod.displayName(), mod.version(),
                                        latest.getVersionNumber(), latest.downloadUrl(), "CurseForge"
                                    ));
                                    setStatus(mod.modId(), ModStatus.UPDATE_AVAILABLE);
                                    continue;
                                }
                            }
                            setStatus(mod.modId(), ModStatus.UP_TO_DATE);
                            continue;
                        }

                        modSources.put(mod.modId(), ModSource.LOCAL);
                        setStatus(mod.modId(), ModStatus.UP_TO_DATE);
                    } catch (Exception e) {
                        Constants.LOG.debug("Failed to check updates for {}: {}", mod.modId(), e.getMessage());
                        setStatus(mod.modId(), ModStatus.ERROR);
                    }
                }
                Constants.LOG.info("Update check complete. {} updates available.", availableUpdates.size());
            } finally {
                checkingUpdates.set(false);
            }
        });
    }

    public CompletableFuture<Boolean> updateMod(String modId) {
        ModInfo mod = installedMods.get(modId);
        UpdateInfo update = availableUpdates.get(modId);

        if (mod == null || update == null || update.downloadUrl() == null) {
            return CompletableFuture.completedFuture(false);
        }

        setStatus(modId, ModStatus.DOWNLOADING);
        String filename = mod.jarPath().getFileName().toString();
        String taskId = "update-" + modId;

        return ModFileManager.INSTANCE.downloadPendingUpdate(
            update.downloadUrl(), filename, taskId, mod.jarPath(), progress -> {}
        ).thenApply(path -> {
            availableUpdates.remove(modId);
            setStatus(modId, ModStatus.PENDING_RESTART);
            return true;
        }).exceptionally(e -> {
            Constants.LOG.error("Failed to update mod {}: {}", modId, e.getMessage());
            setStatus(modId, ModStatus.ERROR);
            return false;
        });
    }

    public CompletableFuture<UpdateBatchResult> updateAllMods(Consumer<UpdateBatchProgress> progressCallback) {
        List<String> modIds = new ArrayList<>(availableUpdates.keySet());
        if (modIds.isEmpty()) {
            return CompletableFuture.completedFuture(new UpdateBatchResult(0, 0, List.of()));
        }

        return AsyncExecutor.supplyAsync(() -> {
            int success = 0, failed = 0;
            List<String> failedMods = new ArrayList<>();

            for (int i = 0; i < modIds.size(); i++) {
                String modId = modIds.get(i);
                if (progressCallback != null) {
                    progressCallback.accept(new UpdateBatchProgress(i + 1, modIds.size(), modId, "Updating..."));
                }
                try {
                    if (updateMod(modId).join()) success++;
                    else { failed++; failedMods.add(modId); }
                } catch (Exception e) {
                    failed++;
                    failedMods.add(modId);
                }
            }
            return new UpdateBatchResult(success, failed, failedMods);
        });
    }

    public boolean disableMod(String modId) {
        ModInfo mod = installedMods.get(modId);
        if (mod == null) return false;
        boolean result = ModFileManager.INSTANCE.disableMod(mod.jarPath());
        if (result) setStatus(modId, ModStatus.DISABLED);
        return result;
    }

    public boolean enableMod(Path disabledPath) {
        return ModFileManager.INSTANCE.enableMod(disabledPath);
    }

    public boolean deleteMod(String modId) {
        ModInfo mod = installedMods.get(modId);
        if (mod == null) return false;
        boolean result = ModFileManager.INSTANCE.deleteMod(mod.jarPath());
        if (result) {
            installedMods.remove(modId);
            modStatuses.remove(modId);
            availableUpdates.remove(modId);
            modSources.remove(modId);
            notifyStateChange(modId, null);
        }
        return result;
    }

    public void addStateListener(Consumer<ModStateChange> listener) {
        stateListeners.add(listener);
    }

    public void removeStateListener(Consumer<ModStateChange> listener) {
        stateListeners.remove(listener);
    }

    private void notifyStateChange(String modId, ModStatus newStatus) {
        ModStateChange change = new ModStateChange(modId, newStatus);
        for (Consumer<ModStateChange> listener : stateListeners) {
            try { listener.accept(change); }
            catch (Exception e) { Constants.LOG.error("State listener error", e); }
        }
    }

    public record ModStateChange(String modId, ModStatus newStatus) {}
    public record UpdateBatchProgress(int current, int total, String currentModId, String status) {
        public int getPercent() { return total > 0 ? (current * 100 / total) : 0; }
    }
    public record UpdateBatchResult(int successCount, int failedCount, List<String> failedMods) {
        public boolean allSucceeded() { return failedCount == 0; }
    }
}
