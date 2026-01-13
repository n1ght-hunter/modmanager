package com.nighthunter.modmanager;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

/**
 * NeoForge entry point for the ModManager mod.
 */
@Mod(Constants.MOD_ID)
public class ModManager {

    /**
     * Constructs the mod entry point.
     * @param modEventBus the mod event bus
     */
    public ModManager(IEventBus modEventBus) {
        // Initialize common code
        CommonClass.init();
    }
}
