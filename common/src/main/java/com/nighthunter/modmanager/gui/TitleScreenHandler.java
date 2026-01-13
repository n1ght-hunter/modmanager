package com.nighthunter.modmanager.gui;

import com.nighthunter.modmanager.UpdateChecker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * Handles adding the Mod Manager button to the title screen.
 * Used by both Fabric and NeoForge loaders.
 */
public class TitleScreenHandler {

    /**
     * Creates the Mod Manager button for the title screen.
     *
     * @param screen The title screen
     * @param screenWidth The screen width
     * @return The button to add
     */
    public static Button createModManagerButton(TitleScreen screen, int screenWidth) {
        int updateCount = 0;
        if (UpdateChecker.isCheckComplete()) {
            updateCount = UpdateChecker.getAvailableUpdates().size();
        }

        String buttonText = updateCount > 0
            ? "Mods [" + updateCount + " update" + (updateCount > 1 ? "s" : "") + "]"
            : "Mods";

        return Button.builder(
            Component.literal(buttonText),
            btn -> openModManager(screen)
        ).bounds(screenWidth - 110, 4, 106, 20).build();
    }

    /**
     * Opens the Mod Manager screen.
     *
     * @param parent The parent screen (title screen)
     */
    public static void openModManager(Screen parent) {
        Minecraft.getInstance().setScreen(new ModManagerScreen(parent));
    }
}
