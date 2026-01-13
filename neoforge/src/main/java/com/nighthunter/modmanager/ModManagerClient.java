package com.nighthunter.modmanager;

import com.nighthunter.modmanager.gui.TitleScreenHandler;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * NeoForge client-side entry point for UI events.
 */
@Mod(value = Constants.MOD_ID, dist = Dist.CLIENT)
public class ModManagerClient {

    public ModManagerClient(IEventBus modEventBus) {
        NeoForge.EVENT_BUS.addListener(this::onScreenInit);
    }

    private void onScreenInit(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof TitleScreen titleScreen) {
            event.addListener(TitleScreenHandler.createModManagerButton(titleScreen, event.getScreen().width));
        }
    }
}
