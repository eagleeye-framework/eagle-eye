package com.osint.wikipedia;

import reactor.core.publisher.Mono;

/** Retrieval contract for the owner-supplied API implementation. */
public interface WikipediaClient {
    Mono<WikipediaResponse> search(String language, String query);

    Mono<WikipediaResponse> introduction(String language, long pageId);
}
