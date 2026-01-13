package com.nighthunter.modmanager;

import net.fabricmc.api.ModInitializer;

/**
 * Fabric entry point for the ModManager mod.
 */
public class ModManager implements ModInitializer {

    @Override
    public void onInitialize() {
        // Initialize common code
        CommonClass.init();
    }
}
