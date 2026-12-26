package com.osint.service;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.model.Place;
import com.osint.db.model.PlaceType;
import com.osint.db.repository.FeedHistoryRepository;
import com.osint.db.repository.PlaceRepository;
import com.osint.service.FeedService;
import com.osint.service.PlaceService;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class PlaceLookupTest {
    @Test
    void lookupQuotesAndMatchesTheWholeKeywordWithoutPagination() {
        var first = Place.builder().geoId("one").name("York.*").placeType(PlaceType.LOCALITY).build();
        var second = Place.builder().geoId("two").name("Other name").aliases(List.of("York.*"))
                .placeType(PlaceType.LOCALITY).build();
        var candidates = List.of(first, second);
        var repository = (PlaceRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{PlaceRepository.class}, (proxy, method, args) -> {
                    assertEquals("searchByNameOrAliases", method.getName());
                    assertEquals(1, args.length);
                    var pattern = Pattern.compile((String) args[0], Pattern.CASE_INSENSITIVE);
                    assertTrue(pattern.matcher("york.*").find());
                    assertFalse(pattern.matcher("New York.*").find());
                    assertFalse(pattern.matcher("Yorkshire").find());
                    assertFalse(pattern.matcher("York.*\n").find());
                    return candidates;
                });
        assertEquals(candidates, com.osint.support.PlaceServices.withRepository(repository).search("York.*"));
    }

    @Test
    void resolvesSpacedAsciiNameAndPrefersAnExactName() {
        var city = Place.builder().geoId("city").name("Bielsko-Biała")
                .aliases(List.of("Bielsku", "Bielsku-Białej")).build();
        var competingSpelling = Place.builder().geoId("another").name("Bielsko-Biala").build();
        var repository = (PlaceRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{PlaceRepository.class}, (proxy, method, args) -> {
                    var pattern = Pattern.compile((String) args[0], Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
                    assertFalse(pattern.matcher("Nowe Bielsko-Biała").matches());
                    assertFalse(pattern.matcher("Bielsko-Biała II").matches());
                    return List.of(city, competingSpelling).stream()
                            .filter(place -> pattern.matcher(place.name()).matches()
                                    || (place.aliases() != null && place.aliases().stream()
                                            .anyMatch(alias -> pattern.matcher(alias).matches())))
                            .toList();
                });
        var service = com.osint.support.PlaceServices.withRepository(repository);
        assertEquals(List.of(city, competingSpelling), service.search("bielsko biala"));
        assertEquals(List.of(competingSpelling), service.search("Bielsko-Biala"));
        assertEquals(List.of(city), service.search("bielsku"));
    }

    @Test
    void feedSearchLooksUpPlacesOnSubscriptionForBothMatchesAndAnEmptyList() {
        var candidate = Place.builder().geoId("one").name("York").placeType(PlaceType.LOCALITY).build();
        for (List<Place> candidates : List.of(List.<Place>of(), List.of(candidate))) {
            var lookups = new AtomicInteger();
            var feedQueries = new AtomicInteger();
            Thread caller = Thread.currentThread();
            var places = (PlaceRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{PlaceRepository.class}, (proxy, method, args) -> {
                        assertNotSame(caller, Thread.currentThread());
                        lookups.incrementAndGet();
                        return candidates;
                    });
            var entry = FeedHistoryEntry.builder().id("report").build();
            var history = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> {
                        assertEquals("search", method.getName());
                        assertEquals(1, lookups.get());
                        assertEquals(candidates.isEmpty() ? "York" : null, args[3]);
                        feedQueries.incrementAndGet();
                        return Flux.just(entry);
                    });
            var service = new FeedService(history, JsonMapper.builder().build(), com.osint.support.PlaceServices.withRepository(places));
            org.springframework.test.util.ReflectionTestUtils.setField(service, "locationRulesFile",
                    "docs/research/poland-event-location-rules.json");
            var results = service.searchFeeds(null, null, null, "York", 0, 20);
            assertEquals(0, lookups.get());
            assertEquals(0, feedQueries.get());
            assertEquals(candidates.isEmpty() ? List.of(entry) : List.of(),
                    results.collectList().block(Duration.ofSeconds(5)));
            assertEquals(1, feedQueries.get());
        }
    }

    @Test
    void missingKeywordSkipsPlaceLookup() {
        var places = (PlaceRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{PlaceRepository.class}, (proxy, method, args) -> {
                    fail("Area-only search must skip place lookup");
                    return null;
                });
        var history = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> Flux.empty());
        var service = new FeedService(history, JsonMapper.builder().build(), com.osint.support.PlaceServices.withRepository(places));
        assertTrue(service.searchFeeds("pl", null, null, null, 0, 20)
                .collectList().block(Duration.ofSeconds(5)).isEmpty());
    }
}
