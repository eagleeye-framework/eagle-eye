package com.osint.model;

import lombok.Builder;

/**
 * Eagle Eye request for a selected area and a provider keyword search.
 * query is a supplied search expression (for example Katowice), not a place ID.
 * It may include aliases or additional terms; it does not prove event location.
 * No endpoint, place lookup, or geographic relevance checking is implemented here.
 */
@Builder
public record FeedSearchRequest(RequestedArea requestedArea, String query) {
}
