package com.osint.service;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.repository.FeedHistoryRepository;
import com.osint.model.FeedSearchRequest;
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
    public Flux<FeedHistoryEntry> retrieveFeedsByCity(FeedSearchRequest request) {
        var area = request.requestedArea();
        return repository.findByRequestedAreaNationIdAndRequestedAreaRegionIdAndRequestedAreaCityId(
                area.nationId(), area.regionId(), area.cityId());
    }
}
