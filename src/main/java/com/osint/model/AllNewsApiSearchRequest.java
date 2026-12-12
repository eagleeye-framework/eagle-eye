package com.osint.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;

/**
 * Query parameters for AllNewsAPI's HTTP GET /search endpoint.
 *
 * <p>Supply the API key from external configuration. Optional parameters may be
 * null and should then be omitted from the query, allowing provider defaults.
 * Dates accept date-only or offset date-time strings; comma-separated filters
 * and query expressions are retained as supplied. No validation, URI encoding,
 * HTTP invocation, or query-string construction is performed by this record.
 * Jackson property annotations describe wire names; they do not configure WebClient.
 * Eagle Eye area selection belongs to FeedSearchRequest, not this provider DTO.
 * AllNewsAPI has no city parameter; place names can be searched through q.
 *
 * @param apiKey authentication wire field, mapped to {@code apikey}; FeedListener supplies
 *               its configured key instead, so callers may leave this null
 * @param q keyword expression, including supported boolean operators
 * @param startDate inclusive publication start date or date-time
 * @param endDate inclusive publication end date or date-time
 * @param content whether to request full content; provider default is false
 * @param lang comma-separated language codes
 * @param country comma-separated publisher country codes, not event locations
 * @param region comma-separated publisher macro-regions, not administrative region IDs
 * @param category comma-separated provider categories
 * @param max page size from 1 to 100, subject to the subscription; provider default is 5
 * @param attributes comma-separated search fields; provider default is title,description
 * @param page page number; provider default is 1
 * @param sortBy publishedAt or relevance, mapped to {@code sortby}; default is publishedAt
 * @param publisher comma-separated publisher domains
 * @param format json, csv, or xlsx; provider default is json
 * @param aiSentiment provider sentiment filter, mapped to {@code ai_sentiment}
 * @param aiEntityName comma-separated entity names, mapped to {@code ai_entity_name}
 * @param aiEntityType comma-separated provider entity types such as PERSON, ORG, LOC,
 *                     mapped to {@code ai_entity_type}; independent of response entity labels
 */
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AllNewsApiSearchRequest(
        @JsonProperty("apikey") String apiKey,
        String q,
        String startDate,
        String endDate,
        Boolean content,
        String lang,
        String country,
        String region,
        String category,
        Integer max,
        String attributes,
        Integer page,
        @JsonProperty("sortby") String sortBy,
        String publisher,
        String format,
        @JsonProperty("ai_sentiment") String aiSentiment,
        @JsonProperty("ai_entity_name") String aiEntityName,
        @JsonProperty("ai_entity_type") String aiEntityType
) {
    /** Keep credentials out of record diagnostics. */
    @Override
    public String toString() {
        return "AllNewsApiSearchRequest[q=" + q + ", page=" + page
                + ", max=" + max + ", apiKey=<redacted>]";
    }

    /** Lombok fills in builder fields and methods; keep its diagnostics safe too. */
    public static class AllNewsApiSearchRequestBuilder {
        @Override
        public String toString() {
            return "AllNewsApiSearchRequestBuilder[q=" + q + ", page=" + page
                    + ", max=" + max + ", apiKey=<redacted>]";
        }
    }
}
