package com.osint.unit;

import com.osint.db.model.Place;
import com.osint.mapper.WikipediaPlaceMapper;
import com.osint.model.PlaceInformation;
import com.osint.wikipedia.WikipediaResponse;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class WikipediaPlaceMapperTest {
    private final WikipediaPlaceMapper mapper = Mappers.getMapper(WikipediaPlaceMapper.class);
    private final Place place = Place.builder().geoId("3177438").name("Eboli").countryCode("IT").build();

    @Test
    void readsVersionTwoSearchAndPageResponsesAndRetainsAttribution() {
        var response = JsonMapper.builder().build().readValue("""
                {"batchcomplete":true,"query":{
                  "search":[{"pageid":12,"ns":0,"title":"Eboli","snippet":"A <span>place</span>"}],
                  "pages":[{"pageid":12,"ns":0,"title":"Eboli","fullurl":"https://it.wikipedia.org/wiki/Eboli",
                    "lastrevid":34,"extract":"An introductory extract supplied by the publisher."}],
                  "rightsinfo":{"text":"Source licence","url":"https://example.org/licence"}}}
                """, WikipediaResponse.class);
        assertEquals(12L, response.query().search().getFirst().pageid());
        var retrieved = Instant.parse("2026-12-25T10:00:00Z");
        var result = mapper.toInformation(place, response.query().pages().getFirst(), "it",
                response.query().rightsinfo(), retrieved);
        assertEquals("3177438", result.placeId());
        assertEquals("it", result.countryCode());
        assertEquals(1, result.sections().size());
        assertEquals(PlaceInformation.SectionType.INTRODUCTION, result.sections().getFirst().type());
        var source = result.sources().getFirst();
        assertEquals(java.util.List.of(source.id()), result.sections().getFirst().sourceIds());
        assertEquals("34", source.revisionId());
        assertEquals("Source licence", source.licenseName());
        assertEquals("https://example.org/licence", source.licenseUrl());
        assertEquals(retrieved, source.retrievedAt());
    }

    @Test
    void emptyExtractHasNoSectionsAndDisambiguationPagesAreRejected() {
        var empty = new WikipediaResponse.Page(12L, 0, "Eboli", null, null, "", false, Map.of(), null);
        assertTrue(mapper.toInformation(place, empty, "it", null, Instant.EPOCH).sections().isEmpty());
        var ambiguous = new WikipediaResponse.Page(12L, 0, "Eboli", null, null, "Text", false,
                Map.of("disambiguation", ""), null);
        assertThrows(IllegalArgumentException.class,
                () -> mapper.toInformation(place, ambiguous, "it", null, Instant.EPOCH));
    }
}
