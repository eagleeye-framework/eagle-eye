package com.osint.geography;

import java.util.List;

/** Structure of an instance's locality-relevance rules JSON. */
public record LocationRules(
        int schemaVersion,
        String countryCode,
        String languageCode,
        Result defaultResult,
        Matching matching,
        List<Rule> rules,
        List<Example> examples
) {
    public enum Result { MENTION, NEGATED_EVENT_LOCATION, POSSIBLE_EVENT_LOCATION, LOCAL_NEWS }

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
