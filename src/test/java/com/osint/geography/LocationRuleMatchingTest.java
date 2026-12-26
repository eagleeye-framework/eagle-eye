package com.osint.geography;

import com.osint.support.TestPlaces;
import com.osint.db.model.Place;
import com.osint.geography.LocationRules;
import com.osint.service.FeedService;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class LocationRuleMatchingTest {
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final FeedService service = new FeedService(null, mapper, TestPlaces.empty());
    private final LocationRules rules = mapper.readValue(
            Path.of("docs/research/poland-event-location-rules.json").toFile(), LocationRules.class);

    @Test
    void matchesTheExamplesAndKeepsNegationAheadOfIncidentRules() throws Exception {
        for (var example : rules.examples()) {
            var matches = match(example.text(), example.mention());
            if (example.expectedRuleId() == null) {
                assertTrue(matches.isEmpty());
            } else {
                assertEquals(1, matches.size(), example.text());
                assertEquals(example.expectedRuleId(), value(matches.getFirst(), "ruleId"));
                assertEquals(example.expectedResult(), value(matches.getFirst(), "result"));
                assertEquals(example.mention(), value(matches.getFirst(), "placeText"));
            }
        }
    }

    @Test
    void evaluatesRepeatedMentionsIndependently() throws Exception {
        String text = "Nie doszło do wypadku w Katowicach, ale doszło do pożaru w Katowicach.";
        var matches = match(text, "Katowicach");
        assertEquals(2, matches.size());
        assertEquals(LocationRules.Result.NEGATED_EVENT_LOCATION, value(matches.get(0), "result"));
        assertEquals(LocationRules.Result.POSSIBLE_EVENT_LOCATION, value(matches.get(1), "result"));
        assertNotEquals(value(matches.get(0), "start"), value(matches.get(1), "start"));
    }

    @Test
    void normalizesUnicodePreservesOriginalTextAndQuotesPlaceForms() throws Exception {
        String text = Normalizer.normalize("W Żywcu doszło do pożaru.", Normalizer.Form.NFD);
        var matches = match(text, "Żywcu");
        assertEquals(1, matches.size());
        assertEquals(text, value(matches.getFirst(), "originalText"));
        assertEquals("W Żywcu doszło do pożaru.", value(matches.getFirst(), "normalizedText"));
        assertEquals(1, match("W A.* doszło do pożaru.", "A.*").size());
        assertTrue(match("W ABC doszło do pożaru.", "A.*").isEmpty());
        assertTrue(match(null, "Żywcu").isEmpty());
    }

    @Test
    void titleAndDescriptionDistinguishNoClassificationFromMentionAndPreferPossibleEventLocation() throws Exception {
        var place = Place.builder().name("Katowice").aliases(List.of("Katowicach", "Katowic")).build();
        for (String name : List.of("matchTitle", "matchDescription")) {
            var method = FeedService.class.getDeclaredMethod(name,
                    String.class, Place.class, LocationRules.class);
            method.setAccessible(true);
            assertEquals(Optional.empty(), method.invoke(service, null, place, rules));
            assertEquals(Optional.empty(), method.invoke(service, " ", place, rules));
            assertEquals(Optional.empty(), method.invoke(service, "Katowice w wiadomościach.", place, rules));
            assertEquals(Optional.of(LocationRules.Result.MENTION), method.invoke(service,
                    "Strażacy z Katowic przyjechali na miejsce.", place, rules));
            assertEquals(Optional.of(LocationRules.Result.NEGATED_EVENT_LOCATION), method.invoke(service,
                    "Nie doszło do wypadku w Katowicach.", place, rules));
            assertEquals(Optional.of(LocationRules.Result.POSSIBLE_EVENT_LOCATION), method.invoke(service,
                    "W Katowicach doszło do pożaru.", place, rules));
            assertEquals(Optional.of(LocationRules.Result.POSSIBLE_EVENT_LOCATION), method.invoke(service,
                    "Strażacy z Katowic potwierdzają, że doszło do pożaru w Katowicach.", place, rules));
        }
    }

    private List<?> match(String text, String name) throws Exception {
        var method = FeedService.class.getDeclaredMethod("matchTextAgainstRules",
                String.class, Place.class, LocationRules.class);
        method.setAccessible(true);
        return (List<?>) method.invoke(service, text, Place.builder().name(name).build(), rules);
    }

    private Object value(Object match, String field) throws Exception {
        var accessor = match.getClass().getDeclaredMethod(field);
        accessor.setAccessible(true);
        return accessor.invoke(match);
    }
}
