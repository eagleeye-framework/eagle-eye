package com.osint.wikidata;

import reactor.core.publisher.Mono;

/** Retrieval contract for the owner-supplied Wikidata API implementation. */
public interface WikidataClient {
    /** Retrieve claims for the Q identifier supplied by Wikipedia's wikibase_item property. */
    Mono<WikidataResponse> getEntity(String entityId);
}
