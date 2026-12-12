package com.osint.ingestion;

import java.net.URI;
import java.time.Instant;

import lombok.Builder;

/**
 * An upstream report before normalization, deduplication, or claim verification.
 * Upstream values are preserved as supplied; no trimming, fallback values,
 * URI canonicalization, or timestamp substitution is performed.
 *
 * @param sourceId stable ID of the configured source; expected to be present
 * @param upstreamItemId upstream identifier, or null when absent
 * @param originalUri upstream item URI, or null when absent
 * @param title upstream title, or null when absent
 * @param text upstream text, or null when absent
 * @param publishedAt upstream publication time, or null when absent
 * @param ingestedAt time Eagle Eye received the item; expected to be present
 */
@Builder
public record RawSourceItem(
        String sourceId,
        String upstreamItemId,
        URI originalUri,
        String title,
        String text,
        Instant publishedAt,
        Instant ingestedAt
) {
}
