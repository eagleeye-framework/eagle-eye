package com.osint.service;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.repository.FeedHistoryRepository;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.regex.Pattern;


@Slf4j
@Service
@AllArgsConstructor
public class FeedService {

    private final FeedHistoryRepository repository;

    /** Searches literal text across this instance's configured history collection. */
    public Flux<FeedHistoryEntry> searchFeeds(String keyword, int page, int size) {
        return repository.searchByText(Pattern.quote(keyword), PageRequest.of(page, size,
                Sort.by(Sort.Direction.DESC, "collectedAt", "id")));
    }

    /**
     * Reads observations collected for this city; does not establish event relevance.
     */
    //TODO we don't have precise city, we need to read from the description and look for the exact city or region
    public Flux<FeedHistoryEntry> retrieveFeedsByCity(String nationId, String regionId, String cityId, int page, int size) {
        return repository.findByRequestedAreaNationIdAndRequestedAreaRegionIdAndRequestedAreaCityId(
                nationId, regionId, cityId, PageRequest.of(page, size,
                        Sort.by(Sort.Direction.DESC, "collectedAt", "id")));
    }

    public Mono<Void> storeHistoryFeed(FeedHistoryEntry feed) {
        return repository.save(feed)
                .then()
                .retryWhen(Retry.backoff(3, Duration.ofMillis(200)));
    }

}
