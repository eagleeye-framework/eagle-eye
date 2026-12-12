package com.osint.source;

import java.net.URI;

import lombok.Builder;

/**
 * Metadata for a public source, without credentials or ingestion behavior.
 *
 * @param sourceId stable, application-assigned ID referenced by raw items
 * @param displayName human-readable source name
 * @param endpoint public upstream endpoint URI
 * @param publisherClassification publisher category, independent of channel or claim verification
 * @param channel medium through which the source makes reports available
 * @param deliveryMode how the source will deliver items to ingestion
 * @param coverage geographic scope and area keys, or null when not yet assigned
 */
@Builder
public record SourceDefinition(
        String sourceId,
        String displayName,
        URI endpoint,
        PublisherClassification publisherClassification,
        SourceChannel channel,
        DeliveryMode deliveryMode,
        GeographicCoverage coverage
) {
}
