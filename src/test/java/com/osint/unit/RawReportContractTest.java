package com.osint.unit;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import com.osint.model.RawReport;
import com.osint.source.GeographicScope;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import static org.junit.jupiter.api.Assertions.*;

class RawReportContractTest {
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void collectorJsonBindsWithoutLosingAttributionOrChangingUpstreamFields() throws Exception {
        var input = jsonMapper.readTree(Files.readString(Path.of("docs/examples/collector-raw-report.json")));
        var report = jsonMapper.treeToValue(input, RawReport.class);
        assertEquals(UUID.fromString(input.get("messageId").asString()), report.messageId());
        assertEquals("pl", report.nationId());
        assertEquals("allnewsapi", report.sourceId());
        assertEquals(GeographicScope.CITY, report.requestedArea().scope());
        assertEquals("us", report.article().country(), "Publisher geography remains independent of collection country");
        assertEquals("2026-12-12 01:50:50+00:00", report.article().publishedAt());
        assertTrue(report.article().content().contains("...[304 chars]"));
        assertEquals(input, jsonMapper.valueToTree(report));
    }

    @Test
    void unknownArticleAndPublisherFieldsAndAbsentUpstreamValuesSurvive() throws Exception {
        var input = (ObjectNode) jsonMapper.readTree(Files.readString(Path.of("docs/examples/collector-raw-report.json")));
        var article = (ObjectNode) input.get("article");
        article.put("futureArticleField", "retained");
        ((ObjectNode) article.get("source")).put("futurePublisherField", "retained");
        article.putNull("title");
        article.putNull("publishedAt");
        input.putNull("publisherClassification");
        var report = jsonMapper.treeToValue(input, RawReport.class);
        assertNull(report.article().title());
        assertNull(report.article().publishedAt());
        assertNull(report.publisherClassification());
        assertEquals("retained", report.article().additionalProperties().get("futureArticleField"));
        assertEquals(input, jsonMapper.valueToTree(report));
    }
}
