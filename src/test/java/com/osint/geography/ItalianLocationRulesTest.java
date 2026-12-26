package com.osint.geography;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.model.Place;
import com.osint.db.model.PlaceType;
import com.osint.db.repository.FeedHistoryRepository;
import com.osint.db.repository.PlaceRepository;
import com.osint.geography.LocationRules;
import com.osint.model.EventLocation;
import com.osint.model.RssItem;
import com.osint.model.SourceDefinition;
import com.osint.service.FeedService;
import com.osint.service.PlaceService;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class ItalianLocationRulesTest {
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final String rulesPath = "docs/research/italy-event-location-rules.json";
    private final LocationRules rules = mapper.readValue(new java.io.File(rulesPath), LocationRules.class);

    @Test
    void configuredExamplesKeepNegationAndInstitutionsAheadOfEventRules() throws Exception {
        var service = service();
        var method = FeedService.class.getDeclaredMethod("matchTextAgainstRules",
                String.class, Place.class, LocationRules.class);
        method.setAccessible(true);
        for (var example : rules.examples()) {
            var matches = (List<?>) method.invoke(service, example.text(),
                    Place.builder().name(example.mention()).build(), rules);
            if (example.expectedRuleId() == null) {
                assertTrue(matches.isEmpty(), example.text());
            } else {
                assertEquals(1, matches.size(), example.text());
                var match = matches.getFirst();
                for (String field : List.of("ruleId", "result", "placeText")) {
                    var accessor = match.getClass().getDeclaredMethod(field);
                    accessor.setAccessible(true);
                    Object expected = switch (field) {
                        case "ruleId" -> example.expectedRuleId();
                        case "result" -> example.expectedResult();
                        default -> example.mention();
                    };
                    assertEquals(expected, accessor.invoke(match), example.text());
                }
            }
        }
    }

    @Test
    void configuredAliasesReachImportedCitiesForKeywordSearches() {
        for (var item : List.of(
                new String[]{"3169070", "Rome", "Roma", "Rome"},
                new String[]{"3173435", "Milan", "Milano", "Mailand"},
                new String[]{"3176746", "Forlì", "Forli", "Forlì"},
                new String[]{"3181913", "Bolzano", "Bozen", "Bolzano"},
                new String[]{"3175121", "L'Aquila", "L’Aquila", "L'Aquila"})) {
            var city = place(item[0], item[1], 42, 12);
            var service = service(city);
            for (var keyword : List.of(item[2], item[3])) {
                var results = service.searchFeeds("it", null, null, keyword, 0, 20).collectList().block();
                assertNotNull(results);
                assertEquals(1, results.size(), keyword);
            }
        }
    }

    @Test
    void descriptionsWinAndAmbiguousReggioHasNoMarker() {
        var rome = place("3169070", "Rome", 41.89193, 12.51133);
        var milan = place("3173435", "Milan", 45.46427, 9.18951);
        var service = service(rome, milan);
        var report = SourceDefinition.builder().id("italian-report")
                .rssItem(new RssItem("Incendio a Roma.", null, "Incendio a Milano.", null, null)).build();
        var result = service.locateFeeds(Flux.just(report)).blockFirst();
        assertNotNull(result.eventLocation());
        assertEquals(milan.geoId(), result.eventLocation().placeId());
        assertEquals("it", result.eventLocation().countryCode());
        assertEquals(EventLocation.Field.DESCRIPTION, result.eventLocation().evidence().field());

        var ambiguous = SourceDefinition.builder().id("reggio")
                .rssItem(new RssItem("Incendio a Reggio.", null, null, null, null)).build();
        var candidates = service(place("3169522", "Reggio nell'Emilia", 44.69825, 10.63125),
                place("2523630", "Reggio Calabria", 38.11047, 15.66129));
        assertNull(candidates.locateFeeds(Flux.just(ambiguous)).blockFirst().eventLocation());
    }

    @Test
    void municipalSeatsOutsideTheOriginalCitySelectionCanProduceEvidenceBasedMarkers() {
        for (var item : List.of(new String[]{"3183121", "Amatrice"},
                new String[]{"3172208", "Norcia"}, new String[]{"3170051", "Positano"})) {
            assertTrue(rules.localityAliases().containsKey(item[0]));
            var service = service(place(item[0], item[1], 42, 12));
            var report = SourceDefinition.builder().id("municipal-seat")
                    .rssItem(new RssItem("Un incendio è divampato a " + item[1] + ".", null, null, null, null)).build();
            assertEquals(item[0], service.locateFeeds(Flux.just(report)).blockFirst().eventLocation().placeId());
        }
    }

    private Place place(String id, String name, double latitude, double longitude) {
        return Place.builder().geoId(id).name(name).countryCode("IT").placeType(PlaceType.LOCALITY)
                .latitude(latitude).longitude(longitude).build();
    }

    private FeedService service(Place... cities) {
        var places = (PlaceRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{PlaceRepository.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "findAllById" -> List.of(cities);
                    case "findById" -> Stream.of(cities).filter(city -> city.geoId().equals(args[0])).findFirst();
                    case "searchByNameOrAliases" -> List.of(); // Exercise configured alias fallback.
                    default -> throw new AssertionError(method.getName());
                });
        var history = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> {
                    assertEquals("search", method.getName());
                    assertNull(args[3], "A configured alias must resolve before literal history search");
                    var name = cities[0].name();
                    return Flux.just(FeedHistoryEntry.builder().id("alias-report")
                            .rssItem(new RssItem("Incendio a " + name + ".", null, null, null, null)).build());
                });
        var service = new FeedService(history, mapper, com.osint.support.PlaceServices.withRepository(places));
        ReflectionTestUtils.setField(service, "locationRulesFile", rulesPath);
        ReflectionTestUtils.setField(service, "locationRulesCountry", "it");
        return service;
    }
}
