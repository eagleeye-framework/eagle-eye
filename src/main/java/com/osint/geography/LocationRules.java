package com.osint.geography;

import java.util.List;
import java.util.Map;

/** Structure of an instance's locality-relevance rules JSON. */
public record LocationRules(
        int schemaVersion,
        String countryCode,
        String languageCode,
        Result defaultResult,
        Matching matching,
        List<Rule> rules,
        List<Example> examples,
        Map<String, LocalityAliases> localityAliases
) {
    public LocationRules {
        localityAliases = localityAliases == null ? Map.of() : Map.copyOf(localityAliases);
    }

    public enum Result { MENTION, NEGATED_EVENT_LOCATION, POSSIBLE_EVENT_LOCATION, LOCAL_NEWS }

    /** Extra query names and text forms for a GeoNames locality ID. */
    public record LocalityAliases(List<String> keywords, List<String> mentions) {
        public LocalityAliases {
            keywords = keywords == null ? List.of() : List.copyOf(keywords);
            mentions = mentions == null ? List.of() : List.copyOf(mentions);
        }
    }

    public record Matching(
            String scope,
            String normalization,
            List<String> javaPatternFlags,
            String placePlaceholder,
            String placeCaptureGroup,
            String placePatternTemplate,
            String placePlaceholderExpansion,
            String placeForms,
            String evaluation,
            String promotion,
            String evidence
    ) { }

    public record Rule(String id, Result result, String pattern) { }

    public record Example(String text, String mention, Result expectedResult, String expectedRuleId) { }
}
