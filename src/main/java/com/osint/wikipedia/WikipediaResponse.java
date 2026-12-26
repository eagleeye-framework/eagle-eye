package com.osint.wikipedia;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.Map;

/** MediaWiki Action API JSON with formatversion=2. Search snippets may contain HTML. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record WikipediaResponse(Query query, ApiError error,
                                @com.fasterxml.jackson.annotation.JsonProperty("continue") Map<String, Object> continuation) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Query(List<SearchHit> search, List<Page> pages, RightsInfo rightsinfo) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SearchHit(Long pageid, Integer ns, String title, String snippet) { }

    /** extract contains full plain-text article content when explaintext=1 and exintro is omitted. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Page(Long pageid, Integer ns, String title, String fullurl, Long lastrevid,
                       String extract, Boolean missing, Map<String, Object> pageprops,
                       List<Coordinate> coordinates, String pageimage, Thumbnail thumbnail,
                       String imagerepository, List<ImageInfo> imageinfo) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Thumbnail(String source, Integer width, Integer height) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ImageInfo(String url, String descriptionurl, String descriptionshorturl,
                            Long size, Integer width, Integer height, String mime,
                            Map<String, ImageMetadata> extmetadata) { }

    /** Provider values, including artist and credit, may contain HTML; they are not display-ready. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ImageMetadata(String value, String source) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Coordinate(Double lat, Double lon, String globe, Boolean primary) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RightsInfo(String text, String url) { }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ApiError(String code, String info) { }
}
