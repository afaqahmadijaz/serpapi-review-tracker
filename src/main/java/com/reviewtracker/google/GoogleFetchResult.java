package com.reviewtracker.google;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Result of one Google fetch operation (incremental or full backfill).
 */
public final class GoogleFetchResult {

    public final List<JsonNode> newReviews = new ArrayList<>();
    public GooglePlaceInfo placeInfo;
}
