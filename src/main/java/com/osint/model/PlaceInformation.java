package com.osint.model;

import java.time.Instant;
import java.util.List;

/** Frontend content for the About this place window, with plain-text sections and source attribution. */
public record PlaceInformation(String placeId, String name, String countryCode, String language,
                               List<Section> sections, List<Source> sources) {
    public enum SectionType { DESCRIPTION, INTRODUCTION, HISTORY, CULTURE, TRAVEL_TIPS }

    public record Section(SectionType type, String title, String text, List<String> sourceIds) { }

    public record Source(String id, String provider, String title, String language, String url,
                         String revisionId, String attributionText, String licenseName,
                         String licenseUrl, Instant retrievedAt) { }
}
