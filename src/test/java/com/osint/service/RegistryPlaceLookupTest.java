package com.osint.service;

import com.osint.api.PlaceController;
import com.osint.db.model.Place;
import com.osint.db.model.PlaceType;
import com.osint.db.repository.PlaceRepository;
import com.osint.geography.LocationRules;
import com.osint.service.FeedService;
import com.osint.service.PlaceService;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.reactive.server.WebTestClient;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class RegistryPlaceLookupTest {
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final AtomicInteger closed = new AtomicInteger();
    private final AtomicInteger read = new AtomicInteger();

    @Test
    void resolvesImportedNamesAndConfiguredInflectionsOutsideTheFrontendCatalog() {
        var rome = place("3169070", "Rome", "IT", null, List.of("Roma", "Rzym"));
        var bytom = place("3101950", "Bytom", "PL", null, List.of());
        var service = service(List.of(rome, bytom));
        for (String name : List.of("Roma", "Rome", "Rzym")) {
            var result = service.lookup("it", name, PlaceType.LOCALITY, null, rules("italy"));
            assertEquals(List.of("3169070"), result.matches().stream().map(match -> match.id()).toList());
            assertFalse(result.hasMore());
        }
        assertEquals("3101950", service.lookup("pl", "Bytomiu", PlaceType.LOCALITY, null, rules("poland"))
                .matches().getFirst().id());
        assertTrue(service.lookup("it", "Bytom", PlaceType.LOCALITY, null, rules("italy")).matches().isEmpty());
    }

    @Test
    void usesParentLinksToScopeSameNamedLocalitiesEvenWithoutLocalityAdminKeys() {
        var region = Place.builder().geoId("region").name("Śląskie").countryCode("PL")
                .placeType(PlaceType.REGION).build();
        var municipality = Place.builder().geoId("municipality").name("Gmina X").countryCode("PL")
                .placeType(PlaceType.MUNICIPALITY).parentGeoId("region").build();
        var inside = place("inside", "Nowa Wieś", "PL", "municipality", List.of());
        var outside = place("outside", "Nowa Wieś", "PL", null, List.of());
        assertNull(inside.adminKey());
        var service = service(List.of(region, municipality, outside, inside));
        assertEquals(2, service.lookup("pl", "Nowa Wies", PlaceType.LOCALITY, null, null).matches().size());
        var scoped = service.lookup("pl", "Nowa Wies", PlaceType.LOCALITY, "Śląskie", null);
        assertEquals("inside", scoped.matches().getFirst().id());
        assertEquals(List.of("Gmina X", "Śląskie"), scoped.matches().getFirst().context());
        assertThrows(IllegalArgumentException.class,
                () -> service.lookup("pl", "Nowa Wies", PlaceType.LOCALITY, "Missing region", null));
    }

    @Test
    void limitsAmbiguousResultsAndClosesTheCursorWithoutDroppingUnmappableCandidates() {
        var many = IntStream.range(0, 30).mapToObj(index -> place("id-" + index, "Same", "PL", null, List.of())).toList();
        var result = service(many).lookup("pl", "Same", PlaceType.LOCALITY, null, null);
        assertEquals(20, result.matches().size());
        assertTrue(result.hasMore());
        assertEquals(21, read.get());
        assertEquals(1, closed.get());
        var invalid = Place.builder().geoId("invalid").name("Same").countryCode("PL")
                .placeType(PlaceType.LOCALITY).latitude(Double.NaN).longitude(18.9).build();
        var ambiguous = service(List.of(invalid, many.getFirst())).lookup("pl", "Same", PlaceType.LOCALITY, null, null);
        assertEquals(2, ambiguous.matches().size());
        assertNull(ambiguous.matches().getFirst().latitude());
        assertNull(ambiguous.matches().getFirst().longitude());
    }

    @Test
    void apiRejectsInvalidInputAndReturnsRegistryCoordinatesWithoutAnEvent() {
        var service = new FeedService(null, mapper, service(List.of(place("3101950", "Bytom", "PL", null, List.of()))));
        var client = WebTestClient.bindToController(new PlaceController(service, "pl")).build();
        for (String query : List.of("nationId=it&keyword=Bytom", "nationId=pl&keyword=", "nationId=pl&keyword=x&type=WRONG",
                "nationId=pl&keyword=x&type=REGION&region=y", "nationId=pl&keyword=" + "x".repeat(201))) {
            client.get().uri("/api/places?" + query).exchange().expectStatus().isBadRequest();
        }
        client.get().uri("/api/places?nationId=pl&keyword=Bytom").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.matches[0].id").isEqualTo("3101950")
                .jsonPath("$.matches[0].latitude").isEqualTo(50.34802)
                .jsonPath("$.hasMore").isEqualTo(false);
        assertTrue(service(List.of(place("literal", "A.*", "PL", null, List.of())))
                .lookup("pl", "ABC", PlaceType.LOCALITY, null, null).matches().isEmpty());
    }

    private LocationRules rules(String country) {
        return mapper.readValue(Path.of("docs/research/" + country + "-event-location-rules.json").toFile(), LocationRules.class);
    }

    private Place place(String id, String name, String country, String parent, List<String> aliases) {
        return Place.builder().geoId(id).name(name).countryCode(country).parentGeoId(parent)
                .placeType(PlaceType.LOCALITY).aliases(aliases).latitude(50.34802).longitude(18.93282).build();
    }

    private PlaceService service(List<Place> places) {
        var repository = (PlaceRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{PlaceRepository.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "findById" -> places.stream().filter(place -> place.geoId().equals(args[0])).findFirst();
                    case "findAllById" -> {
                        var ids = new ArrayList<>();
                        ((Iterable<?>) args[0]).forEach(ids::add);
                        yield places.stream().filter(place -> ids.contains(place.geoId())).toList();
                    }
                    case "streamForLookup" -> {
                        var pattern = Pattern.compile((String) args[2], Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
                        yield places.stream().filter(place -> args[0].equals(place.countryCode()) && args[1] == place.placeType())
                                .filter(place -> pattern.matcher(place.name()).matches() || place.aliases() != null
                                        && place.aliases().stream().anyMatch(alias -> pattern.matcher(alias).matches()))
                                .peek(place -> read.incrementAndGet()).onClose(closed::incrementAndGet);
                    }
                    default -> throw new AssertionError(method.getName());
                });
        return com.osint.support.PlaceServices.withRepository(repository);
    }
}
