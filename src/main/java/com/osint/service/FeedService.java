package com.osint.service;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.repository.FeedHistoryRepository;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

@Slf4j
@Service
@AllArgsConstructor
public class FeedService {

    private final FeedHistoryRepository repository;

    /** Reads observations collected for this city; does not establish event relevance. */
    public Flux<FeedHistoryEntry> retrieveFeedsByCity(String nationId, String regionId, String cityId) {
        return repository.findByRequestedAreaNationIdAndRequestedAreaRegionIdAndRequestedAreaCityId(
                nationId, regionId, cityId);
    }
}
