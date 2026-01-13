package com.nighthunter.modmanager.api.response;

/**
 * Represents a license from the Modrinth API.
 */
public record ModrinthLicense(
    String id,
    String name,
    String url
) {}
