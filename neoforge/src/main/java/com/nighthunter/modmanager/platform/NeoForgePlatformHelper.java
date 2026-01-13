package com.nighthunter.modmanager.platform;

import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.data.ModInfo;
import com.nighthunter.modmanager.platform.services.IPlatformHelper;
import com.nighthunter.modmanager.util.HashUtils;
import com.nighthunter.modmanager.util.MurmurHash2;
import net.minecraft.Util;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * NeoForge-specific implementation of IPlatformHelper.
 */
public class NeoForgePlatformHelper implements IPlatformHelper {
    public NeoForgePlatformHelper() {}

    private static final Set<String> SKIP_MODS = Set.of(
        "minecraft", "neoforge", "forge", Constants.MOD_ID
    );

    @Override
    public String getPlatformName() {
        return "NeoForge";
    }

    @Override
    public String getLoaderName() {
        return "neoforge";
    }

    @Override
    public List<ModInfo> discoverMods() {
        List<ModInfo> mods = new ArrayList<>();

        ModList.get().getMods().forEach(modContainer -> {
            String modId = modContainer.getModId();

            if (SKIP_MODS.contains(modId)) {
                return;
            }

            try {
                Path jarPath = modContainer.getOwningFile().getFile().getFilePath();

                if (Files.isRegularFile(jarPath)) {
                    String sha1 = HashUtils.computeSha1(jarPath);
                    long murmur = MurmurHash2.computeFileHash(jarPath);

                    mods.add(new ModInfo(
                        modId,
                        modContainer.getDisplayName(),
                        modContainer.getVersion().toString(),
                        jarPath,
                        sha1,
                        murmur
                    ));

                    Constants.LOG.debug("Discovered mod: {} ({}) SHA1: {} Murmur: {}",
                        modId, modContainer.getDisplayName(), sha1, murmur);
                }
            } catch (IOException e) {
                Constants.LOG.warn("Failed to hash mod {}: {}", modId, e.getMessage());
            }
        });

        return mods;
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return !FMLLoader.isProduction();
    }

    @Override
    public Path getModsDirectory() {
        return FMLPaths.MODSDIR.get();
    }

    @Override
    public Path getGameDirectory() {
        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public Path getConfigDirectory() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public boolean isModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }

    @Override
    public void openUrl(String url) {
        Util.getPlatform().openUri(url);
    }
}
