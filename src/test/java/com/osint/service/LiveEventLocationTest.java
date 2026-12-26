package com.osint.service;

import com.osint.db.model.Place;
import com.osint.db.model.PlaceType;
import com.osint.db.repository.PlaceRepository;
import com.osint.model.EventLocation;
import com.osint.model.RequestedArea;
import com.osint.model.RssItem;
import com.osint.model.SourceDefinition;
import com.osint.service.FeedService;
import com.osint.service.PlaceService;
import com.osint.source.GeographicScope;
import java.lang.reflect.Proxy;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class LiveEventLocationTest {
    private final Place katowice = Place.builder().geoId("3096472").name("Katowice")
            .countryCode("PL").placeType(PlaceType.LOCALITY).latitude(50.2584).longitude(19.0275).build();
    private final Place bielsko = Place.builder().geoId("3103402").name("Bielsko-Biała")
            .countryCode("PL").placeType(PlaceType.LOCALITY).latitude(49.8224).longitude(19.0469).build();

    @Test
    void mapsAnInflectedEventCityWithEvidenceWithoutChangingObservationFields() {
        var feed = report("Szkolenie policjantów", "W Bielsku-Białej odbyło się szkolenie.");
        var result = locate(feed, katowice, bielsko);
        assertEquals("3103402", result.eventLocation().placeId());
        assertEquals(49.8224, result.eventLocation().latitude());
        assertEquals(19.0469, result.eventLocation().longitude());
        assertEquals("pl", result.eventLocation().countryCode());
        assertEquals(EventLocation.Precision.CITY_CENTER, result.eventLocation().precision());
        assertEquals(EventLocation.Field.DESCRIPTION, result.eventLocation().evidence().field());
        assertTrue(result.eventLocation().evidence().text().contains("Bielsku-Białej"));
        assertFalse(result.eventLocation().evidence().ruleId().isBlank());
        assertSame(feed.rssItem(), result.rssItem());
        assertSame(feed.requestedArea(), result.requestedArea());
    }

    @Test
    void givesDescriptionEventsPriorityOverDifferentHeadlineCitiesAndFallsBackToTitle() {
        var described = locate(report("Wybuchł pożar w Katowicach.", "W Bielsku-Białej doszło do wypadku."), katowice, bielsko);
        assertNotNull(described.eventLocation(), "Description must match an existing event rule");
        assertEquals("3103402", described.eventLocation().placeId());
        var titleOnly = locate(report("Wybuchł pożar w Katowicach.", null), katowice);
        assertNotNull(titleOnly.eventLocation(), "Title fallback must match an existing event rule");
        assertEquals("3096472", titleOnly.eventLocation().placeId());
        assertEquals(EventLocation.Field.TITLE, titleOnly.eventLocation().evidence().field());
    }

    @Test
    void retainsAmbiguousCitiesEvenWhenOneCandidateHasNoCoordinates() {
        var feed = report("Zdarzenia", "Wybuchł pożar w Katowicach. Wybuchł pożar w Bielsku-Białej.");
        assertNull(locate(feed, katowice, bielsko).eventLocation());
        var unknownCoordinates = Place.builder().geoId(bielsko.geoId()).name(bielsko.name())
                .countryCode("PL").placeType(PlaceType.LOCALITY).build();
        assertNull(locate(feed, katowice, unknownCoordinates).eventLocation());
    }

    @Test
    void doesNotPromoteNegationLocalNewsOriginOrCollectionContextToAnEventMarker() {
        for (var feed : List.of(
                report("Aktualności", "Nie doszło do wypadku w Katowicach."),
                report("Katowice: Kierowcy korzystają z centrów przesiadkowych", null),
                report("Raport", "Mieszkaniec Katowic został zatrzymany."),
                report("Raport bez lokalizacji", null))) {
            assertNull(locate(feed, katowice).eventLocation(), feed.rssItem().title());
        }
    }

    @Test
    void bytomProsthesisHeadlineDoesNotCreateAMarkerWithoutEventEvidence() {
        var bytom = Place.builder().geoId("3101950").name("Bytom").countryCode("PL")
                .placeType(PlaceType.LOCALITY).latitude(50.348).longitude(18.9328).build();
        assertNull(locate(report("Nowoczesna proteza nadgarstka po raz pierwszy w Bytomiu",
                "Ortopedzi wykonali pierwszy zabieg wszczepienia protezy nadgarstka."), bytom).eventLocation());
    }

    @Test
    void missingImportsInvalidCoordinatesAndMissingRulesLeaveReportsUnresolved() {
        var feed = report("Wybuchł pożar w Katowicach.", null);
        assertNull(locate(feed).eventLocation());
        var invalid = Place.builder().geoId(katowice.geoId()).name(katowice.name()).countryCode("PL")
                .placeType(PlaceType.LOCALITY).latitude(Double.NaN).longitude(19.0).build();
        assertNull(locate(feed, invalid).eventLocation());
        var service = service(katowice);
        ReflectionTestUtils.setField(service, "locationRulesFile", "");
        ReflectionTestUtils.setField(service, "locationRulesCountry", "unsupported");
        assertSame(feed, service.locateFeeds(Flux.just(feed)).blockFirst());
    }

    private SourceDefinition report(String title, String description) {
        return SourceDefinition.builder().id("observation")
                .requestedArea(new RequestedArea(GeographicScope.CITY, "pl", "slaskie", "katowice"))
                .rssItem(new RssItem(title, null, description, "original publication string", null)).build();
    }

    private SourceDefinition locate(SourceDefinition feed, Place... candidates) {
        return service(candidates).locateFeeds(Flux.just(feed)).blockFirst();
    }

    private FeedService service(Place... candidates) {
        var repository = (PlaceRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{PlaceRepository.class}, (proxy, method, args) -> {
                    assertEquals("findAllById", method.getName());
                    return List.of(candidates);
                });
        var service = new FeedService(null, JsonMapper.builder().build(), com.osint.support.PlaceServices.withRepository(repository));
        ReflectionTestUtils.setField(service, "locationRulesFile", "docs/research/poland-event-location-rules.json");
        return service;
    }
}
