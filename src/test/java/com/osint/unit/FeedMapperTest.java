package com.osint.unit;

import java.time.Instant;
import com.osint.db.model.FeedHistoryEntry;
import com.osint.mapper.FeedMapper;
import com.osint.model.AllNewsApiArticle;
import com.osint.model.RawReport;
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
    @Test
    void rawReportMapsToNewHistoryWithoutAlteringArticleOrCollectionContext() {
        try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
            var mapper = context.getBean(FeedMapper.class);
            var json = JsonMapper.builder().build();
            var article = json.readValue("{\"title\":\"Report\",\"country\":\"us\","
                    + "\"futureProviderField\":42}", AllNewsApiArticle.class);
            var area = new RequestedArea(GeographicScope.CITY, "pl", "slaskie", "katowice");
            var collectedAt = Instant.parse("2026-12-12T10:00:00Z");
            var report = new RawReport(java.util.UUID.randomUUID(), "pl", "allnewsapi", area,
                    collectedAt, SourceChannel.SOCIAL, PublisherClassification.OFFICIAL, article);
            var history = mapper.toHistory(report);
            assertNull(history.id());
            assertEquals(area, history.requestedArea());
            assertEquals(collectedAt, history.collectedAt());
            assertEquals(SourceChannel.SOCIAL, history.channel());
            assertEquals(PublisherClassification.OFFICIAL, history.publisherClassification());
            assertSame(article, history.article());
            assertEquals(42, json.valueToTree(history.article()).get("futureProviderField").asInt());
            assertEquals("us", history.article().country());
            assertNull(mapper.toHistory(null));
            var absent = mapper.toHistory(new RawReport(null, null, null, null, null, null, null, null));
            assertNull(absent.id());
            assertNull(absent.article());
            assertNull(absent.publisherClassification());
        }
    }

}
