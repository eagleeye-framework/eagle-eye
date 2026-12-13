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
 * requestedArea is collection context, not a resolved event location.
 */
@Builder
public record SourceDefinition(
        String id,
        RequestedArea requestedArea,
        Instant collectedAt,
        SourceChannel channel,
        PublisherClassification publisherClassification,
        AllNewsApiArticle article,
        RssItem rssItem
) {
    public SourceDefinition(String id, RequestedArea requestedArea, Instant collectedAt, SourceChannel channel,
                            PublisherClassification publisherClassification, AllNewsApiArticle article) {
        this(id, requestedArea, collectedAt, channel, publisherClassification, article, null);
    }
}
