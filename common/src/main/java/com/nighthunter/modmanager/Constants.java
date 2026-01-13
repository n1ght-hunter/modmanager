package com.nighthunter.modmanager;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Shared constants for the ModManager mod.
 */
public class Constants {
    /** Private constructor to prevent instantiation. */
    private Constants() {}

    /** The mod ID. */
    public static final String MOD_ID = "modmanager";
    /** The mod display name. */
    public static final String MOD_NAME = "ModManager";
    /** The mod logger. */
    public static final Logger LOG = LoggerFactory.getLogger(MOD_NAME);

    /** Modrinth API base URL. */
    public static final String MODRINTH_API = "https://api.modrinth.com/v2";
    /** CurseForge API base URL. */
    public static final String CURSEFORGE_API = "https://api.curseforge.com/v1";
    /** Public CurseForge API key (commonly used by mod launchers like Prism). */
    public static final String CURSEFORGE_API_KEY = "$2a$10$bL4bIL5pUWqfcO7KQtnMReakwtfHbNKh6v1uTpKlzhwoueEJQnPnm";
    /** Target Minecraft version. */
    public static final String MINECRAFT_VERSION = "1.21.1";
    /** User-Agent header for API requests. */
    public static final String USER_AGENT = "modmanager/1.0.0 (https://github.com/nighthunter/modmanager)";
}
