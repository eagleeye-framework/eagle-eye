package com.osint.unit;

import java.nio.file.Files;
import java.nio.file.Path;

import com.osint.model.AllNewsApiSearchResponse;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AllNewsApiSearchResponseTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void suppliedResponseRoundTripsThroughGeneratedRecordsWithoutLosingFields() throws Exception {
        var json = Files.readString(Path.of("docs/examples/allnewsapi-news-search-response.json"));
        var expected = mapper.readTree(json);
        var response = mapper.readValue(json, AllNewsApiSearchResponse.class);

        assertEquals(10, response.articles().size());
        assertEquals("negative", response.articles().getFirst().aiSentiment());
        assertEquals("2026-12-12 01:50:50+00:00", response.articles().getFirst().publishedAt());
        assertEquals(expected, mapper.valueToTree(response));
    }

    @Test
    void unknownProviderFieldsAndNullablePaginationAreRetained() throws Exception {
        var json = (ObjectNode) mapper.readTree(Files.readString(
                Path.of("docs/examples/allnewsapi-news-search-response.json")));
        json.putNull("nextPage");
        json.putObject("futureEnvelopeField").put("value", "retained");
        var article = (ObjectNode) json.get("articles").get(0);
        article.put("futureArticleField", "retained");
        ((ObjectNode) article.get("source")).put("futurePublisherField", "retained");

        var response = mapper.treeToValue(json, AllNewsApiSearchResponse.class);

        assertNull(response.nextPage());
        assertEquals("retained", response.articles().getFirst().additionalProperties()
                .get("futureArticleField"));
        assertEquals(json, mapper.valueToTree(response));
    }
}
