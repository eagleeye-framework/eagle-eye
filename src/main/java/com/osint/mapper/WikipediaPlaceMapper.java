package com.osint.mapper;

import com.osint.db.model.Place;
import com.osint.model.PlaceInformation;
import com.osint.wikipedia.WikipediaResponse;
import java.time.Instant;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/** Field projections for caller-selected Wikipedia content and the About this place response. */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface WikipediaPlaceMapper {
    default PlaceInformation toInformation(Place place, String language, List<PlaceInformation.Section> sections,
                                           List<PlaceInformation.Source> sources) {
        return toInformation(place, language, sections, sources, null);
    }

    @Mapping(target = "placeId", source = "place.geoId")
    @Mapping(target = "name", source = "place.name")
    @Mapping(target = "countryCode", expression = "java(place.countryCode().toLowerCase(java.util.Locale.ROOT))")
    @Mapping(target = "language", source = "language")
    @Mapping(target = "sections", source = "sections")
    @Mapping(target = "sources", source = "sources")
    @Mapping(target = "image", source = "image")
    PlaceInformation toInformation(Place place, String language, List<PlaceInformation.Section> sections,
                                    List<PlaceInformation.Source> sources, PlaceInformation.Image image);

    /** Credit arguments are caller-prepared plain text; this projection does not process provider HTML. */
    @Mapping(target = "url", source = "thumbnail.source")
    @Mapping(target = "width", source = "thumbnail.width")
    @Mapping(target = "height", source = "thumbnail.height")
    @Mapping(target = "fileName", source = "fileName")
    @Mapping(target = "altText", source = "altText")
    @Mapping(target = "sourceUrl", source = "file.descriptionurl")
    @Mapping(target = "artist", source = "artist")
    @Mapping(target = "credit", source = "credit")
    @Mapping(target = "attributionText", source = "attributionText")
    @Mapping(target = "licenseName", source = "licenseName")
    @Mapping(target = "licenseUrl", source = "licenseUrl")
    PlaceInformation.Image toImage(WikipediaResponse.Thumbnail thumbnail, String fileName, String altText,
                                   WikipediaResponse.ImageInfo file, String artist, String credit,
                                   String attributionText, String licenseName, String licenseUrl);

    @Mapping(target = "type", constant = "DESCRIPTION")
    @Mapping(target = "title", constant = "Description")
    @Mapping(target = "text", source = "page.extract")
    @Mapping(target = "sourceIds", source = "sourceIds")
    PlaceInformation.Section toDescription(WikipediaResponse.Page page, List<String> sourceIds);

    @Mapping(target = "id", expression = "java(\"wikipedia:\" + language + \":\" + page.pageid())")
    @Mapping(target = "provider", constant = "Wikipedia")
    @Mapping(target = "title", source = "page.title")
    @Mapping(target = "url", source = "page.fullurl")
    @Mapping(target = "revisionId", source = "page.lastrevid")
    @Mapping(target = "attributionText", expression = "java(page.title() + \" — Wikipedia contributors\")")
    @Mapping(target = "licenseName", source = "rights.text")
    @Mapping(target = "licenseUrl", source = "rights.url")
    @Mapping(target = "language", source = "language")
    @Mapping(target = "retrievedAt", source = "retrievedAt")
    PlaceInformation.Source toSource(WikipediaResponse.Page page, String language,
                                     WikipediaResponse.RightsInfo rights, Instant retrievedAt);
}
