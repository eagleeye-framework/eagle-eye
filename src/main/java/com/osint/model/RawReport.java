package com.osint.model;

import java.time.Instant;
import java.util.UUID;
import com.osint.source.PublisherClassification;
import com.osint.source.SourceChannel;
import lombok.Builder;

/**
 * One collected article, with independent provenance and search context.
 * messageId identifies this observation, not the upstream article or an event.
 * Original URLs, truncated content, timestamp strings, publisher attribution,
 * and unknown provider fields remain in article without fallback values.
 * nationId/requestedArea describe collection context only. A country topic does
 * not establish event location or claim verification. Fields absent upstream stay null.
 */
@Builder
public record RawReport(UUID messageId, String nationId, String sourceId,
        RequestedArea requestedArea, Instant collectedAt, SourceChannel channel,
        PublisherClassification publisherClassification, AllNewsApiArticle article, @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) RssItem rssItem) {
    public RawReport(UUID messageId, String nationId, String sourceId, RequestedArea requestedArea, Instant collectedAt, SourceChannel channel, PublisherClassification publisherClassification, AllNewsApiArticle article) {
        this(messageId, nationId, sourceId, requestedArea, collectedAt, channel, publisherClassification, article, null);
    }
}
