package com.osint.model;

import java.time.Instant;
import java.util.List;

/** Proposed source-attributed place content; records contain no retrieval or matching behavior. */
public record PlaceInformation(String placeId, String name, String countryCode, String language,
                               List<Section> sections, List<Source> sources) {
    public enum SectionType { INTRODUCTION, HISTORY, CULTURE, TRAVEL_TIPS }

    public record Section(SectionType type, String title, String text, List<String> sourceIds) { }

    public record Source(String id, String provider, String title, String language, String url,
                         String revisionId, String attributionText, String licenseName,
                         String licenseUrl, Instant retrievedAt) { }
}
