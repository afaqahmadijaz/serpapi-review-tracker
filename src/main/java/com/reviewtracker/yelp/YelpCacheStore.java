package com.reviewtracker.yelp;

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
 * Reads and writes the Yelp review JSON cache in {@link RuntimePaths#YELP_CACHE}.
 */
public final class YelpCacheStore {

    private final SerpApiHttp serpApiHttp;
    private final Path cachePath;

    public YelpCacheStore(SerpApiHttp serpApiHttp) {
        this.serpApiHttp = serpApiHttp;
        this.cachePath = Path.of(RuntimePaths.YELP_CACHE);
        CacheMigrator.ensureCacheReady(RuntimePaths.YELP_CACHE, RuntimePaths.LEGACY_YELP_CACHE);
    }

    public static final class Cache {
        public final ArrayNode reviews;
        public final Set<String> knownIds;
        public YelpBusinessInfo businessInfo;

        public Cache(ArrayNode reviews, Set<String> knownIds, YelpBusinessInfo businessInfo) {
            this.reviews = reviews;
            this.knownIds = knownIds;
            this.businessInfo = businessInfo;
        }

        /** Adds new reviews while deduplicating by the composite Yelp review ID. */
        public void merge(YelpFetchResult fetchResult) {
            for (JsonNode review : fetchResult.newReviews) {
                String id = YelpReviewIds.fromReview(review);
                if (!id.isBlank() && knownIds.add(id)) {
                    reviews.add(review);
                }
            }
        }
    }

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
                knownIds.add(YelpReviewIds.fromReview(review));
            }

            YelpBusinessInfo businessInfo = null;
            JsonNode info = root.path("business_info");
            if (info.isObject()) {
                businessInfo = new YelpBusinessInfo();
                businessInfo.business = info.path("business").asText("");
                businessInfo.totalResults = info.path("total_results").asLong(0);
            }

            return new Cache(reviews, knownIds, businessInfo);
        } catch (IOException e) {
            System.err.println("Could not read Yelp cache. Starting fresh. " + e.getMessage());
            return emptyCache();
        }
    }

    public void write(Cache cache) {
        try {
            Files.createDirectories(cachePath.getParent());
            ObjectNode root = serpApiHttp.objectMapper().createObjectNode();
            root.set("reviews", cache.reviews);

            if (cache.businessInfo != null) {
                ObjectNode businessNode = serpApiHttp.objectMapper().createObjectNode();
                businessNode.put("business", cache.businessInfo.business);
                businessNode.put("total_results", cache.businessInfo.totalResults);
                root.set("business_info", businessNode);
            }

            serpApiHttp.objectMapper().writerWithDefaultPrettyPrinter().writeValue(cachePath.toFile(), root);
            System.out.println("Yelp cache saved. Total cached Yelp reviews: " + cache.knownIds.size());
        } catch (IOException e) {
            throw new StorageException("Failed to write Yelp cache to " + cachePath, e);
        }
    }

    public Cache emptyCache() {
        return new Cache(serpApiHttp.objectMapper().createArrayNode(), new HashSet<>(), null);
    }
}
