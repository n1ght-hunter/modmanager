package com.nighthunter.modmanager;

import com.nighthunter.modmanager.gui.TitleScreenHandler;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screens.TitleScreen;

/**
 * Fabric client-side entry point for UI events.
 */
public class ModManagerClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen instanceof TitleScreen titleScreen) {
                Screens.getButtons(screen).add(TitleScreenHandler.createModManagerButton(titleScreen, scaledWidth));
            }
        });
    }
}
