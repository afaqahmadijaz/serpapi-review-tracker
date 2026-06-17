package com.reviewtracker.google;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.reviewtracker.config.CacheMigrator;
import com.reviewtracker.config.RuntimePaths;
import com.reviewtracker.exception.StorageException;
import com.reviewtracker.serpapi.SerpApiHttp;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/**
 * Reads and writes the Google review JSON cache in {@link RuntimePaths#GOOGLE_CACHE}.
 * <p>
 * Cache shape (unchanged from the original monolith):
 * <pre>
 * {
 *   "reviews": [ ... raw SerpApi review objects ... ],
 *   "place_info": { "title", "address", "rating", "reviews", "type" }
 * }
 * </pre>
 */
public final class GoogleCacheStore {

    private final SerpApiHttp serpApiHttp;
    private final Path cachePath;

    public GoogleCacheStore(SerpApiHttp serpApiHttp) {
        this.serpApiHttp = serpApiHttp;
        this.cachePath = Path.of(RuntimePaths.GOOGLE_CACHE);
        CacheMigrator.ensureCacheReady(RuntimePaths.GOOGLE_CACHE, RuntimePaths.LEGACY_GOOGLE_CACHE);
    }

    /** In-memory representation of the on-disk Google cache. */
    public static final class Cache {
        public final ArrayNode reviews;
        public final Set<String> knownIds;
        public GooglePlaceInfo placeInfo;

        public Cache(ArrayNode reviews, Set<String> knownIds, GooglePlaceInfo placeInfo) {
            this.reviews = reviews;
            this.knownIds = knownIds;
            this.placeInfo = placeInfo;
        }

        /** Adds new reviews while deduplicating by SerpApi {@code review_id}. */
        public void merge(GoogleFetchResult fetchResult) {
            for (JsonNode review : fetchResult.newReviews) {
                String id = review.path("review_id").asText("");
                if (!id.isEmpty() && knownIds.add(id)) {
                    reviews.add(review);
                }
            }
        }
    }

    /** Loads the cache from disk, or returns an empty cache when the file is missing. */
    public Cache read() {
        if (!Files.exists(cachePath)) {
            return emptyCache();
        }

        try {
            JsonNode root = serpApiHttp.objectMapper().readTree(cachePath.toFile());
            ArrayNode reviews = root.path("reviews").isArray()
                    ? (ArrayNode) root.path("reviews")
                    : serpApiHttp.objectMapper().createArrayNode();

            Set<String> knownIds = new HashSet<>();
            for (JsonNode review : reviews) {
                String id = review.path("review_id").asText("");
                if (!id.isEmpty()) {
                    knownIds.add(id);
                }
            }

            GooglePlaceInfo placeInfo = null;
            JsonNode placeNode = root.path("place_info");
            if (placeNode.isObject()) {
                placeInfo = new GooglePlaceInfo();
                placeInfo.title = placeNode.path("title").asText(null);
                placeInfo.address = placeNode.path("address").asText(null);
                placeInfo.rating = placeNode.path("rating").asDouble(0.0);
                placeInfo.reviews = placeNode.path("reviews").asLong(0);
                placeInfo.type = placeNode.path("type").asText(null);
            }

            return new Cache(reviews, knownIds, placeInfo);
        } catch (IOException e) {
            System.err.println("Failed to read Google cache; starting fresh. " + e.getMessage());
            return emptyCache();
        }
    }

    /** Persists the cache to {@link RuntimePaths#GOOGLE_CACHE}. */
    public void write(Cache cache) {
        try {
            Files.createDirectories(cachePath.getParent());
            ObjectNode root = serpApiHttp.objectMapper().createObjectNode();
            root.set("reviews", cache.reviews);

            if (cache.placeInfo != null) {
                ObjectNode placeNode = serpApiHttp.objectMapper().createObjectNode();
                placeNode.put("title", cache.placeInfo.title);
                placeNode.put("address", cache.placeInfo.address);
                placeNode.put("rating", cache.placeInfo.rating);
                placeNode.put("reviews", cache.placeInfo.reviews);
                placeNode.put("type", cache.placeInfo.type);
                root.set("place_info", placeNode);
            }

            serpApiHttp.objectMapper().writerWithDefaultPrettyPrinter().writeValue(cachePath.toFile(), root);
            System.out.printf("Cache saved: %,d total cached Google reviews%n", cache.knownIds.size());
        } catch (IOException e) {
            throw new StorageException("Failed to write Google cache to " + cachePath, e);
        }
    }

    /** Returns a brand-new empty cache (used when FORCE_FULL_BACKFILL=true). */
    public Cache emptyCache() {
        return new Cache(serpApiHttp.objectMapper().createArrayNode(), new HashSet<>(), null);
    }
}
