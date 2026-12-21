package com.osint.model;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

/** Reads source timestamps with explicit offsets without changing their original values. */
public final class PublicationTime {
    private static final List<DateTimeFormatter> FORMATS = List.of(
            DateTimeFormatter.RFC_1123_DATE_TIME,
            DateTimeFormatter.ISO_OFFSET_DATE_TIME,
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ssXXX", Locale.ROOT));

    private PublicationTime() { }

    public static Instant parse(AllNewsApiArticle article, RssItem rssItem) {
        return parse(article != null ? article.publishedAt() : rssItem != null ? rssItem.pubDate() : null);
    }

    public static Instant parse(String timestamp) {
        if (timestamp == null || timestamp.isBlank()) return null;
        for (var format : FORMATS) {
            try {
                return OffsetDateTime.parse(timestamp.trim(), format).toInstant();
            } catch (DateTimeParseException ignored) {
                // Try the next explicit-offset format; never assume a timezone.
            }
        }
        return null;
    }
}
