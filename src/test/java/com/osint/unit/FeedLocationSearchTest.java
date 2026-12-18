package com.osint.unit;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.model.Place;
import com.osint.db.repository.FeedHistoryRepository;
import com.osint.db.repository.PlaceRepository;
import com.osint.model.AllNewsApiArticle;
import com.osint.model.RssItem;
import com.osint.service.FeedService;
import com.osint.service.PlaceService;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class FeedLocationSearchTest {
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void prioritizesDescriptionFallsBackToTitleAndFiltersBeforePaging() {
        var rejected = article("origin", "W Katowicach doszło do pożaru.",
                "Strażacy z Katowic przyjechali na miejsce.");
        var titleOnly = article("title", "W Katowicach doszło do pożaru.", null);
        var descriptionFirst = article("description", "Nie doszło do pożaru w Katowicach.",
                "Komunikat służb. W Katowicach doszło do pożaru.");
        var rss = FeedHistoryEntry.builder().id("rss")
                .rssItem(new RssItem("Komunikat", null, "W Katowicach doszło do pożaru.", null, null)).build();
        var noEvidence = article("mention", "Katowice w wiadomościach.", "Komunikat służb.");
        var service = service(List.of(rejected, titleOnly, descriptionFirst, rss, noEvidence));
        assertEquals(List.of("title", "description", "rss"),
                service.searchFeeds(null, null, null, "Katowice", 0, 20)
                        .map(FeedHistoryEntry::id).collectList().block(Duration.ofSeconds(5)));
        assertEquals(List.of("description"),
                service.searchFeeds(null, null, null, "Katowice", 1, 1)
                        .map(FeedHistoryEntry::id).collectList().block(Duration.ofSeconds(5)));
    }

    private FeedHistoryEntry article(String id, String title, String description) {
        var fields = new java.util.HashMap<String, String>(Map.of("title", title));
        if (description != null) fields.put("description", description);
        return FeedHistoryEntry.builder().id(id)
                .article(mapper.convertValue(fields, AllNewsApiArticle.class)).build();
    }

    private FeedService service(List<FeedHistoryEntry> observations) {
        var places = (PlaceRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{PlaceRepository.class}, (proxy, method, args) -> List.of(
                        Place.builder().geoId("candidate").name("Katowice")
                                .aliases(List.of("Katowicach", "Katowic")).build()));
        var history = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> {
                    assertEquals("search", method.getName());
                    assertNull(args[3], "Inflected names must reach location matching");
                    var pageable = (Pageable) args[4];
                    assertTrue(pageable.isUnpaged(), "Apply paging after location matching");
                    assertEquals(Sort.by(Sort.Direction.DESC, "collectedAt", "id"), pageable.getSort());
                    return Flux.fromIterable(observations);
                });
        var service = new FeedService(history, mapper, new PlaceService(places));
        ReflectionTestUtils.setField(service, "locationRulesFile", "docs/research/poland-event-location-rules.json");
        return service;
    }
}
