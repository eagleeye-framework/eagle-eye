package com.osint.unit;

import java.time.Instant;
import com.osint.db.model.FeedHistoryEntry;
import com.osint.mapper.FeedMapper;
import com.osint.model.AllNewsApiArticle;
import com.osint.model.RequestedArea;
import com.osint.source.GeographicScope;
import com.osint.source.PublisherClassification;
import com.osint.source.SourceChannel;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class FeedMapperTest {
    @Test
    void storedHistoryProjectionPreservesProvenanceAndUnknownProviderFields() {
        try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
            var mapper = context.getBean(FeedMapper.class);
            var jsonMapper = JsonMapper.builder().build();
            var article = jsonMapper.readValue("{\"title\":\"A public report\",\"country\":\"us\","
                    + "\"region\":\"americas\",\"futureProviderField\":42}", AllNewsApiArticle.class);
            var collectedAt = Instant.parse("2026-12-12T10:00:00Z");
            var area = new RequestedArea(GeographicScope.CITY, "pl", "slaskie", "katowice");
            var stored = new FeedHistoryEntry("mongo-id", area, collectedAt, SourceChannel.SOCIAL,
                    PublisherClassification.OFFICIAL, article);
            var result = mapper.toResponse(stored);
            assertEquals(stored.id(), result.id());
            assertEquals(area, result.requestedArea());
            assertEquals(collectedAt, result.collectedAt());
            assertEquals(SourceChannel.SOCIAL, result.channel());
            assertEquals(PublisherClassification.OFFICIAL, result.publisherClassification());
            assertSame(article, result.article());
            assertEquals("us", article.country());
            assertNull(article.publishedAt());
            var json = jsonMapper.valueToTree(result);
            assertEquals(jsonMapper.valueToTree(article), json.get("article"));
            assertEquals(42, json.get("article").get("futureProviderField").asInt());
            assertEquals("katowice", json.get("requestedArea").get("cityId").asString());
            assertFalse(json.has("eventLocations"));
            assertFalse(json.has("_id"));
            assertFalse(json.has("_class"));
            assertNull(mapper.toResponse(null));
        }
    }
}
