package com.osint.mapper;

import com.osint.db.model.Place;
import com.osint.mapper.WikipediaPlaceMapper;
import com.osint.model.PlaceInformation;
import com.osint.wikipedia.WikipediaResponse;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class WikipediaPlaceMapperTest {
    private final WikipediaPlaceMapper mapper = Mappers.getMapper(WikipediaPlaceMapper.class);

    @Test
    void projectsSelectedWikipediaContentAndAttributionIntoTheFrontendResponse() {
        var response = JsonMapper.builder().build().readValue("""
                {"batchcomplete":true,"query":{
                  "search":[{"pageid":12,"ns":0,"title":"Eboli","snippet":"A <span>place</span>"}],
                  "pages":[{"pageid":12,"ns":0,"title":"Eboli","fullurl":"https://it.wikipedia.org/wiki/Eboli",
                    "lastrevid":34,"extract":"Full article text supplied by the publisher."}],
                  "rightsinfo":{"text":"Source licence","url":"https://example.org/licence"}}}
                """, WikipediaResponse.class);
        var place = Place.builder().geoId("3177438").name("Eboli").countryCode("IT").build();
        var retrieved = Instant.parse("2026-12-25T10:00:00Z");
        var page = response.query().pages().getFirst();
        var source = mapper.toSource(page, "it", response.query().rightsinfo(), retrieved);
        var introduction = mapper.toDescription(page, List.of(source.id()));
        var result = mapper.toInformation(place, "it", List.of(introduction), List.of(source));

        assertEquals("3177438", result.placeId());
        assertEquals("Eboli", result.name());
        assertEquals("it", result.countryCode());
        assertEquals(PlaceInformation.SectionType.DESCRIPTION, introduction.type());
        assertEquals("Description", introduction.title());
        assertEquals(page.extract(), introduction.text());
        assertEquals(List.of(source.id()), result.sections().getFirst().sourceIds());
        assertEquals("wikipedia:it:12", source.id());
        assertEquals("https://it.wikipedia.org/wiki/Eboli", source.url());
        assertEquals("34", source.revisionId());
        assertEquals("Source licence", source.licenseName());
        assertEquals("https://example.org/licence", source.licenseUrl());
        assertEquals(retrieved, source.retrievedAt());
        assertNull(result.image());
        var json = JsonMapper.builder().build().valueToTree(result);
        assertTrue(json.get("sections").isArray());
        assertTrue(json.get("sources").isArray());
        assertNull(json.get("query"));
    }

    @Test
    void includesAnOptionalImageWithSeparateFileAttribution() {
        var place = Place.builder().geoId("3177438").name("Eboli").countryCode("IT").build();
        var thumbnail = new WikipediaResponse.Thumbnail("https://example.org/thumbnail.jpg", 960, 640);
        var file = JsonMapper.builder().build().readValue("""
                {"url":"https://example.org/original.jpg",
                 "descriptionurl":"https://example.org/wiki/File:Example.jpg"}
                """, WikipediaResponse.ImageInfo.class);
        var image = mapper.toImage(thumbnail, "Example.jpg", "An example image", file,
                "Example creator", "Example credit", "Example attribution", "CC BY 4.0",
                "https://creativecommons.org/licenses/by/4.0/");
        var response = mapper.toInformation(place, "it", List.of(), List.of(), image);
        var json = JsonMapper.builder().build().valueToTree(response);
        assertEquals("https://example.org/thumbnail.jpg", json.get("image").get("url").asString());
        assertEquals("Example creator", json.get("image").get("artist").asString());
        assertEquals("CC BY 4.0", json.get("image").get("licenseName").asString());
        assertEquals("https://example.org/wiki/File:Example.jpg", image.sourceUrl());
        assertEquals(960, image.width());
        assertTrue(response.sources().isEmpty());
    }
}
