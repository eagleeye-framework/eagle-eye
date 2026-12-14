package com.osint.db.repository;

import com.osint.db.model.FeedHistoryEntry;
import org.springframework.data.mongodb.repository.ReactiveMongoRepository;
import org.springframework.data.mongodb.repository.Query;
import reactor.core.publisher.Flux;
import org.springframework.data.domain.Pageable;

/** Reactive lookup by the area requested during collection, not resolved event location. */
public interface FeedHistoryRepository extends ReactiveMongoRepository<FeedHistoryEntry, String> {

    /** Searches supplied text, not resolved geography. The caller must quote the literal keyword. */
    @Query("{ '$or': ["
            + "{ 'article.title': { '$regex': ?0, '$options': 'i' } },"
            + "{ 'article.description': { '$regex': ?0, '$options': 'i' } },"
            + "{ 'article.content': { '$regex': ?0, '$options': 'i' } },"
            + "{ 'rssItem.title': { '$regex': ?0, '$options': 'i' } },"
            + "{ 'rssItem.description': { '$regex': ?0, '$options': 'i' } }"
            + "] }")
    Flux<FeedHistoryEntry> searchByText(String literalPattern, Pageable pageable);

    Flux<FeedHistoryEntry> findByRequestedAreaNationIdAndRequestedAreaRegionIdAndRequestedAreaCityId(
            String nationId, String regionId, String cityId);

    Flux<FeedHistoryEntry> findByRequestedAreaNationIdAndRequestedAreaRegionIdAndRequestedAreaCityId(
            String nationId, String regionId, String cityId, Pageable pageable);

    Flux<FeedHistoryEntry> findByRequestedAreaNationIdAndRequestedAreaRegionId(String nationId, String regionId);

    Flux<FeedHistoryEntry> findByRequestedAreaNationId(String nationId);
}
