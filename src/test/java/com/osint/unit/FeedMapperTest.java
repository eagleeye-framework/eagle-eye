package com.osint.unit;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.mapper.FeedMapper;
import com.osint.model.AllNewsApiArticle;
import com.osint.model.AllNewsApiSearchResponse;
import com.osint.model.FeedSearchRequest;
import com.osint.model.RequestedArea;
import com.osint.source.GeographicScope;
import com.osint.source.PublisherClassification;
import com.osint.source.SourceChannel;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import static org.junit.jupiter.api.Assertions.*;

class FeedMapperTest {
    @Test
    void mapsAnEmptyResponsePageWithoutCreatingHistory() {
        try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
            var mapper = context.getBean(FeedMapper.class);
            var response = JsonMapper.builder().build().readValue(
                    "{\"totalArticles\":0,\"currentPage\":1,\"nextPage\":null,\"articles\":[]}",
                    AllNewsApiSearchResponse.class);
            assertTrue(mapper.toHistory(response, Instant.parse("2026-12-12T10:00:00Z"),
                    SourceChannel.API, null, null).isEmpty());
        }
    }

    @Test
    void mapsEveryListenerArticleWithoutInferringPublisherClassificationOrLocation() throws Exception {
        try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
            var mapper = context.getBean(FeedMapper.class);
            var jsonMapper = JsonMapper.builder().build();
            var input = jsonMapper.readTree(Files.readString(
                    Path.of("docs/examples/allnewsapi-news-search-response.json")));
            ((ObjectNode) input.get("articles").get(0)).put("futureProviderField", "retained");
            var response = jsonMapper.treeToValue(input, AllNewsApiSearchResponse.class);
            var collectedAt = Instant.parse("2026-12-12T10:00:00Z");

            var history = mapper.toHistory(response, collectedAt, SourceChannel.API, null, null);

            assertEquals(10, history.size());
            for (int i = 0; i < history.size(); i++) {
                var entry = history.get(i);
                assertNull(entry.id());
                assertEquals(collectedAt, entry.collectedAt());
                assertEquals(SourceChannel.API, entry.channel());
                assertNull(entry.publisherClassification());
                assertNull(entry.requestedArea());
                assertNull(mapper.toResponse(entry).requestedArea());
                assertSame(response.articles().get(i), entry.article());
                assertEquals(input.get("articles").get(i), jsonMapper.valueToTree(entry.article()));
            }
            assertEquals("retained", history.getFirst().article().additionalProperties().get("futureProviderField"));
        }
    }

    @Test
    void mapsStoredObservationToResponsePreservingIndependentLabelsAndAbsentFields() throws Exception {
        try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
            var mapper = context.getBean(FeedMapper.class);
            var jsonMapper = JsonMapper.builder().build();
            var article = jsonMapper.readValue("{\"title\":\"A public report\",\"country\":\"us\","
                    + "\"region\":\"americas\",\"futureProviderField\":42}", AllNewsApiArticle.class);
            var collectedAt = Instant.parse("2026-12-12T10:00:00Z");

            var area = new RequestedArea(GeographicScope.CITY, "pl", "slaskie", "katowice");
            var observation = mapper.toHistory(article, collectedAt, SourceChannel.SOCIAL,
                    PublisherClassification.OFFICIAL, area);
            assertEquals(area, observation.requestedArea());
            assertEquals("us", observation.article().country());
            assertEquals("americas", observation.article().region());
            assertNull(observation.article().publishedAt());

            var stored = new FeedHistoryEntry("mongo-id", observation.requestedArea(),
                    observation.collectedAt(), observation.channel(),
                    observation.publisherClassification(), observation.article());
            var result = mapper.toResponse(stored);
            assertEquals(stored.id(), result.id());
            assertEquals(area, result.requestedArea());
            assertEquals(collectedAt, result.collectedAt());
            assertEquals(SourceChannel.SOCIAL, result.channel());
            assertEquals(PublisherClassification.OFFICIAL, result.publisherClassification());
            assertSame(article, result.article());
            var json = jsonMapper.valueToTree(result);
            assertEquals(jsonMapper.valueToTree(article), json.get("article"));
            assertEquals("katowice", json.get("requestedArea").get("cityId").asString());
            assertFalse(json.has("city"));
            assertFalse(json.has("eventLocations"));
            assertFalse(json.has("_id"));
            assertFalse(json.has("_class"));
            assertNull(mapper.toResponse(null));
        }
    }

    @Test
    void translatesAreaSearchWithoutSendingInternalGeographyOrPublisherFilters() {
        try (var context = new AnnotationConfigApplicationContext("com.osint.mapper")) {
            var mapper = context.getBean(FeedMapper.class);
            var jsonMapper = JsonMapper.builder().build();
            var areas = java.util.List.of(
                    new RequestedArea(GeographicScope.CITY, "pl", "slaskie", "katowice"),
                    new RequestedArea(GeographicScope.REGION, "pl", "slaskie", null),
                    new RequestedArea(GeographicScope.NATION, "pl", null, null));
            for (var area : areas) {
                var request = new FeedSearchRequest(area, "\"Katowice\" OR \"Śląsk\"");
                var provider = mapper.toAllNewsApiRequest(request);
                assertEquals(request.query(), provider.q());
                assertEquals("title,description,content", provider.attributes());
                var json = jsonMapper.valueToTree(provider);
                assertEquals(2, json.size());
                assertFalse(json.has("city"));
                assertFalse(json.has("country"));
                assertFalse(json.has("region"));
                assertFalse(json.has("requestedArea"));
                assertFalse(json.has("apikey"));
            }
        }
    }
}
