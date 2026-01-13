package com.nighthunter.modmanager.data;

import java.nio.file.Path;

/**
 * Information about an installed mod.
 *
 * @param modId       The internal mod ID
 * @param displayName The human-readable display name
 * @param version     The currently installed version
 * @param jarPath     Path to the mod JAR file
 * @param sha1Hash    SHA-1 hash of the JAR (for Modrinth identification)
 * @param murmurHash  MurmurHash2 fingerprint (for CurseForge identification)
 */
public record ModInfo(
    String modId,
    String displayName,
    String version,
    Path jarPath,
    String sha1Hash,
    long murmurHash
) {}
