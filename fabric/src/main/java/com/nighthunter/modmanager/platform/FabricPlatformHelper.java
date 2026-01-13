package com.nighthunter.modmanager.platform;

import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.data.ModInfo;
import com.nighthunter.modmanager.platform.services.IPlatformHelper;
import com.nighthunter.modmanager.util.HashUtils;
import com.nighthunter.modmanager.util.MurmurHash2;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.Util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Fabric-specific implementation of IPlatformHelper.
 */
public class FabricPlatformHelper implements IPlatformHelper {

    private static final Set<String> SKIP_MODS = Set.of(
        "minecraft", "fabricloader", "fabric-api", "java", Constants.MOD_ID
    );

    @Override
    public String getPlatformName() {
        return "Fabric";
    }

    @Override
    public String getLoaderName() {
        return "fabric";
    }

    @Override
    public List<ModInfo> discoverMods() {
        List<ModInfo> mods = new ArrayList<>();

        FabricLoader.getInstance().getAllMods().forEach(container -> {
            String modId = container.getMetadata().getId();

            // Skip system mods and ourselves
            if (SKIP_MODS.contains(modId)) {
                return;
            }

            // Skip mods that are part of fabric-api
            if (modId.startsWith("fabric-") && !modId.equals("fabric-api")) {
                return;
            }

            try {
                // Get the mod JAR path from origin
                container.getOrigin().getPaths().stream()
                    .filter(Files::isRegularFile)
                    .findFirst()
                    .ifPresent(jarPath -> {
                        try {
                            String sha1 = HashUtils.computeSha1(jarPath);
                            long murmur = MurmurHash2.computeFileHash(jarPath);

                            mods.add(new ModInfo(
                                modId,
                                container.getMetadata().getName(),
                                container.getMetadata().getVersion().getFriendlyString(),
                                jarPath,
                                sha1,
                                murmur
                            ));

                            Constants.LOG.debug("Discovered mod: {} ({}) SHA1: {} Murmur: {}",
                                modId, container.getMetadata().getName(), sha1, murmur);
                        } catch (IOException e) {
                            Constants.LOG.warn("Failed to hash mod {}: {}", modId, e.getMessage());
                        }
                    });
            } catch (Exception e) {
                Constants.LOG.warn("Failed to process mod {}: {}", modId, e.getMessage());
            }
        });

        return mods;
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return FabricLoader.getInstance().isDevelopmentEnvironment();
    }

    @Override
    public Path getModsDirectory() {
        return FabricLoader.getInstance().getGameDir().resolve("mods");
    }

    @Override
    public Path getGameDirectory() {
        return FabricLoader.getInstance().getGameDir();
    }

    @Override
    public Path getConfigDirectory() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    @Override
    public void openUrl(String url) {
        Util.getPlatform().openUri(url);
    }
}
