package com.osint.db.model;

import java.util.List;

import com.osint.geography.AdminKey;
import lombok.Builder;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A geographic registry entry, independent of report mentions and event locations.
 * geoId is the stable geographic identifier; parentGeoId references its immediate
 * known administrative parent, or is null for a country or an unresolved parent.
 * countryCode is the ISO 3166-1 alpha-2 code. Aliases retain alternate place names.
 * Coordinates are in decimal degrees and may be null when unavailable.
 */
@Builder
@Document(collection = "#{@environment.getProperty('eagle-eye.mongo.places-collection', 'locations_pl')}")
public record Place(
        @Id String geoId,
        String name,
        List<String> aliases,
        PlaceType placeType,
        String countryCode,
        @Indexed AdminKey adminKey,
        String parentGeoId,
        Double latitude,
        Double longitude
) {
}
