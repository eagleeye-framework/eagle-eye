package com.osint.unit;

import com.osint.api.PlaceInformationController;
import com.osint.db.model.Place;
import com.osint.db.model.PlaceType;
import com.osint.db.repository.PlaceRepository;
import com.osint.mapper.WikipediaPlaceMapper;
import com.osint.service.PlaceService;
import com.osint.wikidata.WikidataClient;
import com.osint.wikidata.WikidataProperties;
import com.osint.wikidata.WikidataResponse;
import com.osint.wikipedia.WikipediaClient;
import com.osint.wikipedia.WikipediaProperties;
import com.osint.wikipedia.WikipediaResponse;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlaceInformationTest {
    private final PlaceRepository places = mock(PlaceRepository.class);
    private final WikipediaClient wikipedia = mock(WikipediaClient.class);
    private final WikidataClient wikidata = mock(WikidataClient.class);
    private final WikipediaProperties wikipediaProperties = mock(WikipediaProperties.class);
    private final WikidataProperties wikidataProperties = mock(WikidataProperties.class);
    private final PlaceService service = new PlaceService(places, wikipedia, wikidata, wikidataProperties,
            wikipediaProperties, Mappers.getMapper(WikipediaPlaceMapper.class));
    private final JsonMapper json = JsonMapper.builder().build();

    private void configure(String geoId, String rank) {
        when(wikipediaProperties.defaultLanguage()).thenReturn("it");
        when(wikidataProperties.geonamesProperty()).thenReturn("P-test");
        when(places.findById("3177438")).thenReturn(Optional.of(Place.builder().geoId("3177438")
                .name("Eboli").countryCode("IT").placeType(PlaceType.LOCALITY).build()));
        when(wikipedia.search("Eboli")).thenReturn(Mono.just(json.readValue("""
                {"query":{"search":[{"pageid":12,"ns":0,"title":"Eboli"}]}}
                """, WikipediaResponse.class)));
        when(wikipedia.introduction(12)).thenReturn(Mono.just(json.readValue("""
                {"query":{"pages":[{"pageid":12,"ns":0,"title":"Eboli",
                 "extract":"An overview.","fullurl":"https://it.wikipedia.org/wiki/Eboli",
                 "pageprops":{"wikibase_item":"Q123"}}],
                 "rightsinfo":{"text":"CC BY-SA","url":"https://example.org/license"}}}
                """, WikipediaResponse.class)));
        when(wikidata.getEntity("Q123")).thenReturn(Mono.just(json.readValue("""
                {"entities":{"Q123":{"id":"Q123","claims":{"P-test":[{
                 "rank":"%s","mainsnak":{"snaktype":"value",
                 "datavalue":{"type":"string","value":"%s"}}}]}}}}
                """.formatted(rank, geoId), WikidataResponse.class)));
    }

    @Test
    void returnsVerifiedOverviewWithAttributionThroughRest() {
        configure("3177438", "preferred");
        var client = WebTestClient.bindToController(new PlaceInformationController(service, "it", Duration.ofSeconds(55))).build();
        client.get().uri("/api/places/3177438/about?nationId=it").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.placeId").isEqualTo("3177438")
                .jsonPath("$.sections[0].text").isEqualTo("An overview.")
                .jsonPath("$.sources[0].licenseName").isEqualTo("CC BY-SA")
                .jsonPath("$.sections[0].sourceIds[0]").isEqualTo("wikipedia:it:12");
    }

    @Test
    void rejectsAnotherPlaceEvenWhenItExistsInTheRegistryAndIgnoresDeprecatedClaims() {
        configure("999", "normal");
        assertThrows(NoSuchElementException.class, () -> service.retrievePlaceInformation("3177438", "it", null));
        verify(places, never()).findById("999");
        configure("3177438", "deprecated");
        assertThrows(NoSuchElementException.class, () -> service.retrievePlaceInformation("3177438", "it", null));
    }

    @Test
    void validatesParametersAndCountryBeforeContactingWikipedia() {
        configure("3177438", "normal");
        assertThrows(IllegalArgumentException.class, () -> service.retrievePlaceInformation("bad", "it", null));
        assertThrows(IllegalArgumentException.class, () -> service.retrievePlaceInformation("3177438", "it", "pl"));
        assertThrows(NoSuchElementException.class, () -> service.retrievePlaceInformation("3177438", "pl", null));
        verifyNoInteractions(wikipedia, wikidata);
    }

    @Test
    void distinguishesMissingOverviewFromProviderFailure() {
        configure("999", "normal");
        var client = WebTestClient.bindToController(new PlaceInformationController(service, "it", Duration.ofSeconds(55))).build();
        client.get().uri("/api/places/3177438/about?nationId=it").exchange().expectStatus().isNotFound();
        when(wikipedia.search("Eboli")).thenReturn(Mono.error(new IllegalStateException("Provider unavailable")));
        client.get().uri("/api/places/3177438/about?nationId=it").exchange().expectStatus().isEqualTo(502);
        client.get().uri("/api/places/3177438/about?nationId=pl").exchange().expectStatus().isBadRequest();
    }
}
