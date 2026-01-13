package com.nighthunter.modmanager.manager;

import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.api.CurseForgeClient;
import com.nighthunter.modmanager.api.ModrinthClient;
import com.nighthunter.modmanager.data.ModSource;
import com.nighthunter.modmanager.util.AsyncExecutor;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Resolves mod dependencies for installation.
 */
public class DependencyResolver {
    public static final DependencyResolver INSTANCE = new DependencyResolver();

    private DependencyResolver() {}

    public CompletableFuture<DependencyTree> resolveModrinth(String projectId, String loader, String gameVersion) {
        Constants.LOG.info("Starting Modrinth dependency resolution for project: {}", projectId);
        return AsyncExecutor.supplyAsync(() -> {
            Set<String> visited = new HashSet<>();
            List<Dependency> required = new ArrayList<>();
            List<Dependency> optional = new ArrayList<>();
            Set<String> installedModIds = getInstalledModIds();

            resolveModrinthRecursive(projectId, loader, gameVersion, visited, required, optional, installedModIds, true);

            Constants.LOG.info("Dependency resolution complete: {} required, {} optional", required.size(), optional.size());
            return new DependencyTree(required, optional);
        });
    }

    /**
     * Resolve dependencies for a specific Modrinth version by version ID.
     */
    public CompletableFuture<DependencyTree> resolveModrinthVersion(String versionId, String loader, String gameVersion) {
        Constants.LOG.info("Starting Modrinth dependency resolution for version: {}", versionId);
        return AsyncExecutor.supplyAsync(() -> {
            Set<String> visited = new HashSet<>();
            List<Dependency> required = new ArrayList<>();
            List<Dependency> optional = new ArrayList<>();
            Set<String> installedModIds = getInstalledModIds();

            resolveModrinthVersionRecursive(versionId, loader, gameVersion, visited, required, optional, installedModIds, true);

            Constants.LOG.info("Dependency resolution complete: {} required, {} optional", required.size(), optional.size());
            return new DependencyTree(required, optional);
        });
    }

    private void resolveModrinthVersionRecursive(String versionId, String loader, String gameVersion,
                                                  Set<String> visited, List<Dependency> required,
                                                  List<Dependency> optional, Set<String> installedModIds,
                                                  boolean isRequired) {
        if (visited.contains(versionId)) return;
        visited.add(versionId);

        try {
            Constants.LOG.info("Resolving Modrinth version: {}", versionId);
            var version = ModrinthClient.INSTANCE.getVersion(versionId).join();
            if (version == null) {
                Constants.LOG.warn("Version not found: {}", versionId);
                return;
            }

            // Also mark the project_id as visited to prevent processing the same project twice
            if (version.project_id() != null) {
                visited.add(version.project_id());
            }

            var project = ModrinthClient.INSTANCE.getProject(version.project_id()).join();
            Constants.LOG.info("Resolved project: {} ({})", project.title(), project.slug());

            boolean isInstalled = installedModIds.stream()
                .anyMatch(id -> id.equalsIgnoreCase(version.project_id()) || id.equalsIgnoreCase(project.slug()));

            Dependency dep = new Dependency(version.project_id(), project.slug(), project.title(),
                version.version_number(), version.getDownloadUrl(), ModSource.MODRINTH, isRequired, isInstalled);

            if (isRequired) required.add(dep);
            else optional.add(dep);

            // Resolve dependencies (use latest compatible for deps)
            int depCount = version.dependencies() != null ? version.dependencies().size() : 0;
            Constants.LOG.info("Version {} has {} dependencies", version.version_number(), depCount);

            if (version.dependencies() != null) {
                for (var dependency : version.dependencies()) {
                    Constants.LOG.info("  Dependency: project={}, version={}, type={}",
                        dependency.project_id(), dependency.version_id(), dependency.dependency_type());

                    // Handle dependencies specified by project_id
                    if (dependency.project_id() != null && !visited.contains(dependency.project_id())) {
                        if (dependency.isRequired()) {
                            Constants.LOG.info("  -> Resolving required dependency: {}", dependency.project_id());
                            resolveModrinthRecursive(dependency.project_id(), loader, gameVersion,
                                visited, required, optional, installedModIds, true);
                        } else if (dependency.isOptional()) {
                            Constants.LOG.info("  -> Resolving optional dependency: {}", dependency.project_id());
                            resolveModrinthRecursive(dependency.project_id(), loader, gameVersion,
                                visited, required, optional, installedModIds, false);
                        }
                    }
                    // Handle dependencies specified only by version_id (no project_id)
                    else if (dependency.version_id() != null && dependency.project_id() == null) {
                        if (dependency.isRequired()) {
                            Constants.LOG.info("  -> Resolving required dependency by version: {}", dependency.version_id());
                            resolveModrinthVersionRecursive(dependency.version_id(), loader, gameVersion,
                                visited, required, optional, installedModIds, true);
                        } else if (dependency.isOptional()) {
                            Constants.LOG.info("  -> Resolving optional dependency by version: {}", dependency.version_id());
                            resolveModrinthVersionRecursive(dependency.version_id(), loader, gameVersion,
                                visited, required, optional, installedModIds, false);
                        }
                    }
                }
            }
        } catch (Exception e) {
            Constants.LOG.error("Failed to resolve Modrinth version {}: {}", versionId, e.getMessage(), e);
        }
    }

    private void resolveModrinthRecursive(String projectId, String loader, String gameVersion,
                                          Set<String> visited, List<Dependency> required,
                                          List<Dependency> optional, Set<String> installedModIds,
                                          boolean isRequired) {
        if (visited.contains(projectId)) return;
        visited.add(projectId);

        try {
            Constants.LOG.info("Resolving Modrinth project: {} (loader={}, gameVersion={})", projectId, loader, gameVersion);
            var versionOpt = ModrinthClient.INSTANCE.getLatestVersion(projectId, loader, gameVersion).join();
            if (versionOpt.isEmpty()) {
                Constants.LOG.warn("No compatible version found for Modrinth project: {}", projectId);
                return;
            }

            var version = versionOpt.get();
            var project = ModrinthClient.INSTANCE.getProject(projectId).join();
            Constants.LOG.info("Found version {} for {}", version.version_number(), project.title());

            boolean isInstalled = installedModIds.stream()
                .anyMatch(id -> id.equalsIgnoreCase(projectId) || id.equalsIgnoreCase(project.slug()));

            Dependency dep = new Dependency(projectId, project.slug(), project.title(),
                version.version_number(), version.getDownloadUrl(), ModSource.MODRINTH, isRequired, isInstalled);

            if (isRequired) required.add(dep);
            else optional.add(dep);

            int depCount = version.dependencies() != null ? version.dependencies().size() : 0;
            Constants.LOG.info("Version {} has {} dependencies", version.version_number(), depCount);

            if (version.dependencies() != null) {
                for (var dependency : version.dependencies()) {
                    Constants.LOG.info("  Dependency: project={}, version={}, type={}",
                        dependency.project_id(), dependency.version_id(), dependency.dependency_type());

                    // Handle dependencies specified by project_id
                    if (dependency.project_id() != null && !visited.contains(dependency.project_id())) {
                        if (dependency.isRequired()) {
                            Constants.LOG.info("  -> Resolving required dependency: {}", dependency.project_id());
                            resolveModrinthRecursive(dependency.project_id(), loader, gameVersion,
                                visited, required, optional, installedModIds, true);
                        } else if (dependency.isOptional()) {
                            Constants.LOG.info("  -> Resolving optional dependency: {}", dependency.project_id());
                            resolveModrinthRecursive(dependency.project_id(), loader, gameVersion,
                                visited, required, optional, installedModIds, false);
                        }
                    }
                    // Handle dependencies specified only by version_id (no project_id)
                    else if (dependency.version_id() != null && dependency.project_id() == null) {
                        if (dependency.isRequired()) {
                            Constants.LOG.info("  -> Resolving required dependency by version: {}", dependency.version_id());
                            resolveModrinthVersionRecursive(dependency.version_id(), loader, gameVersion,
                                visited, required, optional, installedModIds, true);
                        } else if (dependency.isOptional()) {
                            Constants.LOG.info("  -> Resolving optional dependency by version: {}", dependency.version_id());
                            resolveModrinthVersionRecursive(dependency.version_id(), loader, gameVersion,
                                visited, required, optional, installedModIds, false);
                        }
                    }
                }
            }
        } catch (Exception e) {
            Constants.LOG.error("Failed to resolve Modrinth dependency {}: {}", projectId, e.getMessage(), e);
        }
    }

    public CompletableFuture<DependencyTree> resolveCurseForge(int modId, String gameVersion, int modLoaderType) {
        return AsyncExecutor.supplyAsync(() -> {
            Set<Integer> visited = new HashSet<>();
            List<Dependency> required = new ArrayList<>();
            List<Dependency> optional = new ArrayList<>();
            Set<String> installedModIds = getInstalledModIds();

            resolveCurseForgeRecursive(modId, gameVersion, modLoaderType, visited, required, optional, installedModIds, true);

            return new DependencyTree(required, optional);
        });
    }

    /**
     * Resolve dependencies for a specific CurseForge file by file ID.
     */
    public CompletableFuture<DependencyTree> resolveCurseForgeFile(int modId, int fileId, String gameVersion, int modLoaderType) {
        return AsyncExecutor.supplyAsync(() -> {
            Set<Integer> visited = new HashSet<>();
            List<Dependency> required = new ArrayList<>();
            List<Dependency> optional = new ArrayList<>();
            Set<String> installedModIds = getInstalledModIds();

            resolveCurseForgeFileRecursive(modId, fileId, gameVersion, modLoaderType, visited, required, optional, installedModIds, true);

            return new DependencyTree(required, optional);
        });
    }

    private void resolveCurseForgeFileRecursive(int modId, int fileId, String gameVersion, int modLoaderType,
                                                 Set<Integer> visited, List<Dependency> required,
                                                 List<Dependency> optional, Set<String> installedModIds,
                                                 boolean isRequired) {
        if (visited.contains(modId)) return;
        visited.add(modId);

        try {
            var file = CurseForgeClient.INSTANCE.getFile(modId, fileId).join();
            if (file == null) {
                Constants.LOG.debug("File not found: mod {} file {}", modId, fileId);
                return;
            }

            var project = CurseForgeClient.INSTANCE.getMod(modId).join();

            String modIdStr = String.valueOf(modId);
            boolean isInstalled = installedModIds.contains(modIdStr) ||
                installedModIds.stream().anyMatch(id -> id.equalsIgnoreCase(project.slug()));

            Dependency dep = new Dependency(modIdStr, project.slug(), project.name(),
                file.displayName(), file.downloadUrl(), ModSource.CURSEFORGE, isRequired, isInstalled);

            if (isRequired) required.add(dep);
            else optional.add(dep);

            // Resolve dependencies (use latest compatible for deps)
            if (file.dependencies() != null) {
                for (var dependency : file.dependencies()) {
                    if (!visited.contains(dependency.modId())) {
                        if (dependency.isRequired()) {
                            resolveCurseForgeRecursive(dependency.modId(), gameVersion, modLoaderType,
                                visited, required, optional, installedModIds, true);
                        } else if (dependency.isOptional()) {
                            resolveCurseForgeRecursive(dependency.modId(), gameVersion, modLoaderType,
                                visited, required, optional, installedModIds, false);
                        }
                    }
                }
            }
        } catch (Exception e) {
            Constants.LOG.debug("Failed to resolve CurseForge file {} for mod {}: {}", fileId, modId, e.getMessage());
        }
    }

    private void resolveCurseForgeRecursive(int modId, String gameVersion, int modLoaderType,
                                            Set<Integer> visited, List<Dependency> required,
                                            List<Dependency> optional, Set<String> installedModIds,
                                            boolean isRequired) {
        if (visited.contains(modId)) return;
        visited.add(modId);

        try {
            var fileOpt = CurseForgeClient.INSTANCE.getLatestFile(modId, gameVersion, modLoaderType).join();
            if (fileOpt.isEmpty()) {
                Constants.LOG.debug("No compatible file found for CurseForge mod: {}", modId);
                return;
            }

            var file = fileOpt.get();
            var project = CurseForgeClient.INSTANCE.getMod(modId).join();

            String modIdStr = String.valueOf(modId);
            boolean isInstalled = installedModIds.contains(modIdStr) ||
                installedModIds.stream().anyMatch(id -> id.equalsIgnoreCase(project.slug()));

            Dependency dep = new Dependency(modIdStr, project.slug(), project.name(),
                file.displayName(), file.downloadUrl(), ModSource.CURSEFORGE, isRequired, isInstalled);

            if (isRequired) required.add(dep);
            else optional.add(dep);

            if (file.dependencies() != null) {
                for (var dependency : file.dependencies()) {
                    if (dependency.isRequired()) {
                        resolveCurseForgeRecursive(dependency.modId(), gameVersion, modLoaderType,
                            visited, required, optional, installedModIds, true);
                    } else if (dependency.isOptional()) {
                        resolveCurseForgeRecursive(dependency.modId(), gameVersion, modLoaderType,
                            visited, required, optional, installedModIds, false);
                    }
                }
            }
        } catch (Exception e) {
            Constants.LOG.debug("Failed to resolve CurseForge dependency {}: {}", modId, e.getMessage());
        }
    }

    private Set<String> getInstalledModIds() {
        Set<String> ids = new HashSet<>();
        for (var mod : ModStateManager.INSTANCE.getInstalledMods()) {
            ids.add(mod.modId());
        }
        return ids;
    }

    public record Dependency(
        String projectId, String slug, String name, String version,
        String downloadUrl, ModSource source, boolean required, boolean installed
    ) {
        public boolean needsDownload() {
            return !installed && downloadUrl != null;
        }
    }

    public record DependencyTree(List<Dependency> required, List<Dependency> optional) {
        public List<Dependency> getRequiredDownloads() {
            return required.stream().filter(Dependency::needsDownload).toList();
        }

        public List<Dependency> getOptionalDownloads() {
            return optional.stream().filter(Dependency::needsDownload).toList();
        }

        public boolean hasDependencies() {
            return !required.isEmpty() || !optional.isEmpty();
        }

        public boolean hasRequiredDownloads() {
            return required.stream().anyMatch(Dependency::needsDownload);
        }

        public int getTotalCount() {
            return required.size() + optional.size();
        }

        public int getDownloadCount() {
            return getRequiredDownloads().size() + getOptionalDownloads().size();
        }
    }
}
