package com.reviewtracker.stats;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReviewStatsServiceTest {

    private ReviewStatsService service;
    private ObjectMapper mapper;

    @BeforeEach
    void setUp() {
        service = new ReviewStatsService();
        mapper = new ObjectMapper();
    }

    @Test
    void neededReviews_returnsZeroWhenAlreadyAtTarget() {
        assertEquals(0, service.neededReviews(100, 4.80, 4.60, 5));
        assertEquals(0, service.neededReviews(100, 4.60, 4.60, 5));
    }

    @Test
    void neededReviews_returnsMaxValueWhenFutureRatingCannotReachTarget() {
        assertEquals(Long.MAX_VALUE, service.neededReviews(100, 4.0, 4.60, 4));
        assertEquals(Long.MAX_VALUE, service.neededReviews(100, 4.0, 4.60, 3));
    }

    @Test
    void neededReviews_calculatesCeilingCorrectly() {
        // N=100, A=4.0, T=4.6, r=5 => ceil(100 * 0.6 / 0.4) = 150
        assertEquals(150, service.neededReviews(100, 4.0, 4.60, 5));
    }

    @Test
    void neededReviews_handlesZeroReviews() {
        assertEquals(0, service.neededReviews(0, 0.0, 4.60, 5));
    }

    @Test
    void formatProjection_describesEachOutcome() {
        assertEquals(
                "Already at or above target 4.60. No additional 5-star reviews required.",
                service.formatProjection(0, 4.60, 5)
        );
        assertEquals(
                "It's not possible to reach 4.60 using only 4-star reviews.",
                service.formatProjection(Long.MAX_VALUE, 4.60, 4)
        );
    }

    @Test
    void computeStats_countsValidRatingsOnly() throws Exception {
        ArrayNode reviews = mapper.createArrayNode();
        reviews.add(mapper.readTree("{\"rating\":5}"));
        reviews.add(mapper.readTree("{\"rating\":4}"));
        reviews.add(mapper.readTree("{\"rating\":0}"));
        reviews.add(mapper.readTree("{}"));

        ReviewStats stats = service.computeStats(reviews);

        assertEquals(2, stats.totalCount());
        assertEquals(4.5, stats.average(), 0.001);
        assertEquals(1, stats.counts()[4]);
        assertEquals(1, stats.counts()[5]);
    }
}
