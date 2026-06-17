package com.reviewtracker.yelp;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/** Result of one Yelp fetch operation. */
public final class YelpFetchResult {

    public final List<JsonNode> newReviews = new ArrayList<>();
    public YelpBusinessInfo businessInfo;
}
