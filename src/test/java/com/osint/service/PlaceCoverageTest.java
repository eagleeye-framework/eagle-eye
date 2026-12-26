package com.osint.service;

import com.osint.db.model.Place;
import com.osint.db.model.PlaceType;
import com.osint.db.repository.PlaceRepository;
import com.osint.geography.LocationRules;
import com.osint.service.FeedService;
import com.osint.service.PlaceService;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class PlaceCoverageTest {
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void distinguishesMissingImportsFromInvalidCoordinatesWithoutWritingPlaces(@TempDir Path directory) throws Exception {
        var original = bundled("poland");
        var aliases = Map.of("3096472", new LocationRules.LocalityAliases(null, null),
                "3101950", new LocationRules.LocalityAliases(null, null),
                "3103402", new LocationRules.LocalityAliases(null, null));
        var rules = new LocationRules(original.schemaVersion(), "PL", "pl", original.defaultResult(),
                original.matching(), original.rules(), List.of(), aliases);
        var path = directory.resolve("rules.json");
        Files.writeString(path, mapper.writeValueAsString(rules));
        var service = service(
                Place.builder().geoId("3096472").countryCode("PL").placeType(PlaceType.LOCALITY)
                        .latitude(50.2584).longitude(19.0275).build(),
                Place.builder().geoId("3101950").countryCode("PL").placeType(PlaceType.LOCALITY).build());
        ReflectionTestUtils.setField(service, "locationRulesFile", path.toString());
        var coverage = service.placeCoverage().block();
        assertEquals("override", coverage.rulesSource());
        assertEquals(3, coverage.configuredLocalities());
        assertEquals(2, coverage.importedLocalities());
        assertEquals(1, coverage.missingLocalities());
        assertEquals(List.of("3103402"), coverage.missingIdSample());
        assertEquals(1, coverage.invalidCoordinates());
        assertEquals(List.of("3101950"), coverage.invalidCoordinateIdSample());
    }

    @Test
    void aCountryDeploymentUsesBundledRulesWithoutAHostJsonFile() {
        var service = service();
        for (String country : List.of("pl", "it")) {
            ReflectionTestUtils.setField(service, "locationRulesCountry", country);
            var coverage = service.placeCoverage().block();
            assertEquals(country, coverage.countryCode());
            assertEquals("bundled", coverage.rulesSource());
            assertTrue(coverage.configuredLocalities() > 1000);
            assertEquals(coverage.configuredLocalities(), coverage.missingLocalities());
        }
    }

    @Test
    void explicitMissingOrWrongCountryOverridesDoNotFallBackToAnotherRulebook(@TempDir Path directory) {
        var service = service();
        ReflectionTestUtils.setField(service, "locationRulesFile", directory.resolve("missing.json").toString());
        assertThrows(IllegalStateException.class, () -> service.placeCoverage().block());
        ReflectionTestUtils.setField(service, "locationRulesFile", "docs/research/italy-event-location-rules.json");
        assertThrows(IllegalStateException.class, () -> service.placeCoverage().block());
    }

    private LocationRules bundled(String country) throws Exception {
        try (var input = new ClassPathResource("location-rules/" + country + "-event-location-rules.json").getInputStream()) {
            return mapper.readValue(input, LocationRules.class);
        }
    }

    private FeedService service(Place... places) {
        var repository = (PlaceRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{PlaceRepository.class}, (proxy, method, args) -> {
                    assertEquals("findAllById", method.getName(), "Coverage must never write or trigger an import");
                    return List.of(places);
                });
        return new FeedService(null, mapper, com.osint.support.PlaceServices.withRepository(repository));
    }
}
