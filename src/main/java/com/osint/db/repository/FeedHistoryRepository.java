package com.osint.db.repository;

import com.osint.db.model.FeedHistoryEntry;
import org.springframework.data.mongodb.repository.ReactiveMongoRepository;
import reactor.core.publisher.Flux;

/** Reactive lookup by the area requested during collection, not resolved event location. */
public interface FeedHistoryRepository extends ReactiveMongoRepository<FeedHistoryEntry, String>, FeedHistorySearch {

    Flux<FeedHistoryEntry> findByRequestedAreaNationIdAndRequestedAreaRegionIdAndRequestedAreaCityId(
            String nationId, String regionId, String cityId);

}
