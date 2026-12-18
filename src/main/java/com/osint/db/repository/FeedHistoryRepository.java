package com.osint.db.repository;

import com.osint.db.model.FeedHistoryEntry;
import org.springframework.data.mongodb.repository.ReactiveMongoRepository;
import reactor.core.publisher.Flux;
import org.springframework.data.domain.Pageable;

/** Reactive lookup by the area requested during collection, not resolved event location. */
public interface FeedHistoryRepository extends ReactiveMongoRepository<FeedHistoryEntry, String>, FeedHistorySearch {

    Flux<FeedHistoryEntry> findByRequestedAreaNationIdAndRequestedAreaRegionIdAndRequestedAreaCityId(
            String nationId, String regionId, String cityId);

    Flux<FeedHistoryEntry> findByRequestedAreaNationIdAndRequestedAreaRegionIdAndRequestedAreaCityId(
            String nationId, String regionId, String cityId, Pageable pageable);

    Flux<FeedHistoryEntry> findByRequestedAreaNationIdAndRequestedAreaRegionId(String nationId, String regionId);

    Flux<FeedHistoryEntry> findByRequestedAreaNationId(String nationId);
}
