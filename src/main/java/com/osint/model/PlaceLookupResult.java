package com.osint.model;

import com.osint.db.model.PlaceType;
import java.util.List;

/** Registry navigation results, independent of article event-location evidence. */
public record PlaceLookupResult(List<Match> matches, boolean hasMore) {
    public record Match(String id, String name, String countryCode, PlaceType type,
                        Double latitude, Double longitude, List<String> context) { }
}
