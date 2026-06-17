package com.reviewtracker.config;

import com.reviewtracker.exception.StorageException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * One-time migration helper that moves legacy root-level cache files into {@link RuntimePaths#CACHE_DIR}.
 * <p>
 * If you already had {@code google_reviews_cache.json} at the project root before this refactor,
 * the first run copies it to {@code .cache/google_reviews_cache.json} so you do not lose cached reviews.
 */
public final class CacheMigrator {

    private CacheMigrator() {
    }

    /**
     * Ensures the cache directory exists and migrates a legacy cache file if needed.
     *
     * @param newPath    destination path (e.g. {@link RuntimePaths#GOOGLE_CACHE})
     * @param legacyPath old root-level path (e.g. {@link RuntimePaths#LEGACY_GOOGLE_CACHE})
     */
    public static void ensureCacheReady(String newPath, String legacyPath) {
        Path destination = Path.of(newPath);
        Path legacy = Path.of(legacyPath);

        try {
            if (destination.getParent() != null) {
                Files.createDirectories(destination.getParent());
            }

            if (Files.exists(destination)) {
                return;
            }

            if (!Files.exists(legacy)) {
                return;
            }

            Files.copy(legacy, destination);
            System.out.println("Migrated cache: " + legacy + " -> " + destination);
        } catch (IOException e) {
            throw new StorageException("Failed to migrate cache from " + legacyPath + " to " + newPath, e);
        }
    }
}
