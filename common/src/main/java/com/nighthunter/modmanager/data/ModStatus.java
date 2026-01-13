package com.nighthunter.modmanager.data;

/**
 * Represents the current status of a mod.
 */
public enum ModStatus {
    UP_TO_DATE("Up to date", 0x55FF55),
    UPDATE_AVAILABLE("Update available", 0xFFAA00),
    DOWNLOADING("Downloading...", 0x5555FF),
    PENDING_RESTART("Restart required", 0xFFFF55),
    DISABLED("Disabled", 0xAAAAAA),
    ERROR("Error", 0xFF5555),
    CHECKING("Checking...", 0xAAAAAA),
    UNKNOWN("Unknown", 0xAAAAAA);

    private final String displayName;
    private final int color;

    ModStatus(String displayName, int color) {
        this.displayName = displayName;
        this.color = color;
    }

    public String getDisplayName() {
        return displayName;
    }

    public int getColor() {
        return color;
    }

    public int getColorWithAlpha() {
        return 0xFF000000 | color;
    }
}
