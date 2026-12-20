package com.osint.model;

import java.time.Instant;

import com.osint.source.PublisherClassification;
import com.osint.source.SourceChannel;
import lombok.Builder;

/**
 * Eagle Eye response item projected from one stored history observation.
 * A collection read can return a list or stream of these items. The article
 * retains original publisher attribution and provider fields. Classification
 * may be null when undetermined; it does not establish claim verification.
 * This response has no database annotations or configured-source coverage.
 * requestedArea is collection context. eventLocation is optional, response-only
 * evidence for a possible event city with approximate registry coordinates.
 */
@Builder
public record SourceDefinition(
        String id,
        RequestedArea requestedArea,
        Instant collectedAt,
        SourceChannel channel,
        PublisherClassification publisherClassification,
        AllNewsApiArticle article,
        RssItem rssItem,
        EventLocation eventLocation
) {
    public SourceDefinition(String id, RequestedArea requestedArea, Instant collectedAt, SourceChannel channel,
                            PublisherClassification publisherClassification, AllNewsApiArticle article, RssItem rssItem) {
        this(id, requestedArea, collectedAt, channel, publisherClassification, article, rssItem, null);
    }

    public SourceDefinition(String id, RequestedArea requestedArea, Instant collectedAt, SourceChannel channel,
                            PublisherClassification publisherClassification, AllNewsApiArticle article) {
        this(id, requestedArea, collectedAt, channel, publisherClassification, article, null);
    }

    public SourceDefinition withEventLocation(EventLocation location) {
        return new SourceDefinition(id, requestedArea, collectedAt, channel, publisherClassification,
                article, rssItem, location);
    }
}
