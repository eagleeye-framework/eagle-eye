package com.osint.mapper;

import com.osint.db.model.Place;
import com.osint.model.PlaceInformation;
import com.osint.wikipedia.WikipediaResponse;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

/** Projects an already resolved Wikipedia page and its plain-text introduction. */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface WikipediaPlaceMapper {
    /** The caller supplies the matched GeoNames place, page, edition and retrieval time. */
    default PlaceInformation toInformation(Place place, WikipediaResponse.Page page, String language,
                                           WikipediaResponse.RightsInfo rights, Instant retrievedAt) {
        if (place == null || page == null || page.pageid() == null || Boolean.TRUE.equals(page.missing())
                || (page.pageprops() != null && page.pageprops().containsKey("disambiguation"))) {
            throw new IllegalArgumentException("A resolved place and Wikipedia article are required");
        }
        var source = toSource(page, language, rights, retrievedAt);
        var sections = page.extract() == null || page.extract().isBlank() ? List.<PlaceInformation.Section>of()
                : List.of(new PlaceInformation.Section(PlaceInformation.SectionType.INTRODUCTION,
                        page.title(), page.extract(), List.of(source.id())));
        return new PlaceInformation(place.geoId(), place.name(), place.countryCode().toLowerCase(Locale.ROOT),
                language, sections, List.of(source));
    }

    @Mapping(target = "id", source = "page.pageid")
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
