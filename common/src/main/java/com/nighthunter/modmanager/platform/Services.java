package com.nighthunter.modmanager.platform;

import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.platform.services.IPlatformHelper;

import java.util.ServiceLoader;

/**
 * Service loader for platform-specific implementations.
 */
public class Services {
    /** Private constructor to prevent instantiation. */
    private Services() {}

    /**
     * The platform helper implementation for the current loader.
     */
    public static final IPlatformHelper PLATFORM = load(IPlatformHelper.class);

    /**
     * Loads a service using Java's ServiceLoader.
     *
     * @param clazz The service interface class
     * @param <T>   The service type
     * @return The loaded service implementation
     * @throws RuntimeException if no implementation is found
     */
    public static <T> T load(Class<T> clazz) {
        final T loadedService = ServiceLoader.load(clazz)
            .findFirst()
            .orElseThrow(() -> new RuntimeException("Failed to load service for " + clazz.getName()));
        Constants.LOG.debug("Loaded {} for service {}", loadedService.getClass().getName(), clazz.getName());
        return loadedService;
    }
}
