package com.osint.service;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.model.Place;
import com.osint.db.repository.FeedHistoryRepository;
import com.osint.geography.LocationRules;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.util.retry.Retry;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.io.File;
import java.time.Duration;
import java.text.Normalizer;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;


@Slf4j
@Service
@RequiredArgsConstructor
public class FeedService {

    private final FeedHistoryRepository repository;
    private final JsonMapper mapper;
    private final PlaceService placeService;

    @Value("${eagle-eye.location-rules.file:}")
    private String locationRulesFile;

    /** Searches this instance's history using optional collection-area and text filters. */
    public Flux<FeedHistoryEntry> searchFeeds(String nationId, String regionId, String cityId,
                                              String keyword, int page, int size) {
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "collectedAt", "id"));
        if (keyword == null) {
            return repository.search(nationId, regionId, cityId, null, pageable);
        }

        return Flux.defer(() -> searchByKeyword(nationId, regionId, cityId, keyword, pageable))
                .subscribeOn(Schedulers.boundedElastic());
    }

    private Flux<FeedHistoryEntry> searchByKeyword(String nationId, String regionId, String cityId,
                                                   String keyword, Pageable pageable) {
        var directPlaces = placeService.search(keyword);
        var rules = loadLocationRules(!directPlaces.isEmpty());
        if (rules == null) {
            return repository.search(nationId, regionId, cityId, keyword, pageable);
        }

        var places = placeService.includeConfiguredAlias(keyword, rules, directPlaces);
        log.debug("Keyword lookup matched {} localities", places.size());
        if (places.isEmpty()) {
            return repository.search(nationId, regionId, cityId, keyword, pageable);
        }
        return repository.search(nationId, regionId, cityId, null, Pageable.unpaged(pageable.getSort()))
                .buffer(pageable.getPageSize())
                .concatMapIterable(feeds -> matchFeeds(feeds, places, rules))
                .skip(pageable.getOffset())
                .take(pageable.getPageSize());
    }

    public Mono<Void> storeHistoryFeed(FeedHistoryEntry feed) {
        return repository.save(feed)
                .then()
                .retryWhen(Retry.backoff(3, Duration.ofMillis(200)));
    }

    private List<String> extractNameAndAliases(Place place, LocationRules rules) {
        var configured = place.geoId() == null ? null : rules.localityAliases().get(place.geoId());
        var importedAliases = place.aliases() == null ? Stream.<String>empty() : place.aliases().stream();
        var extraMentions = configured == null ? Stream.<String>empty() : configured.mentions().stream();
        return Stream.concat(Stream.of(place.name()), Stream.concat(importedAliases, extraMentions))
                .filter(Objects::nonNull)
                .filter(form -> !form.isBlank())
                .distinct()
                .toList();
    }

    private String buildRulesPattern(List<String> names, LocationRules rules) {
        String forms = names.stream()
                .map(Pattern::quote)
                .collect(Collectors.joining("|"));
        return rules.matching().placePatternTemplate().replace("{{forms}}", forms);
    }

    private record RuleMatch(String originalText, String normalizedText, String placeText,
                             int start, int end, String ruleId, LocationRules.Result result) { }

    /** Matches one sentence or headline. Offsets refer to normalizedText. */
    private List<RuleMatch> matchTextAgainstRules(String text, Place place, LocationRules rules) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        var names = extractNameAndAliases(place, rules);
        if (names.isEmpty()) {
            return List.of();
        }
        var matching = rules.matching();
        String normalizedText = normalizeText(text, matching.normalization());
        String placePattern = normalizeText(buildRulesPattern(names, rules), matching.normalization());
        int flags = patternFlags(matching.javaPatternFlags());
        var matches = new ArrayList<RuleMatch>();
        for (var rule : rules.rules()) {
            String expression = rule.pattern().replace(matching.placePlaceholder(), placePattern);
            Matcher matcher = Pattern.compile(expression, flags).matcher(normalizedText);
            collectRuleMatches(text, normalizedText, rule, matcher, matching.placeCaptureGroup(), matches);
        }
        return List.copyOf(matches);
    }

    private String normalizeText(String text, String form) {
        return Normalizer.normalize(text, Normalizer.Form.valueOf(form));
    }

    private int patternFlags(List<String> names) {
        int flags = 0;
        for (String name : names) {
            flags |= switch (name) {
                case "CASE_INSENSITIVE" -> Pattern.CASE_INSENSITIVE;
                case "UNICODE_CASE" -> Pattern.UNICODE_CASE;
                case "UNICODE_CHARACTER_CLASS" -> Pattern.UNICODE_CHARACTER_CLASS;
                case "CANON_EQ" -> Pattern.CANON_EQ;
                case "COMMENTS" -> Pattern.COMMENTS;
                case "DOTALL" -> Pattern.DOTALL;
                case "LITERAL" -> Pattern.LITERAL;
                case "MULTILINE" -> Pattern.MULTILINE;
                case "UNIX_LINES" -> Pattern.UNIX_LINES;
                default -> throw new IllegalArgumentException("Unknown Java pattern flag: " + name);
            };
        }
        return flags;
    }

    /** Retains the first matching rule for each captured occurrence. */
    private void collectRuleMatches(String originalText, String normalizedText, LocationRules.Rule rule,
                                    Matcher matcher, String captureGroup, List<RuleMatch> matches) {
        while (matcher.find()) {
            int start = matcher.start(captureGroup);
            int end = matcher.end(captureGroup);
            boolean alreadyMatched = matches.stream()
                    .anyMatch(match -> match.start() == start && match.end() == end);
            if (!alreadyMatched) {
                matches.add(new RuleMatch(originalText, normalizedText, matcher.group(captureGroup),
                        start, end, rule.id(), rule.result()));
            }
        }
    }

    /** Returns feeds with event-location or local-news relevance to candidate places. */
    private List<FeedHistoryEntry> matchFeeds(List<FeedHistoryEntry> feeds, List<Place> places, LocationRules rules) {
        return feeds.stream().filter(feed -> matchesFeed(feed, places, rules)).toList();
    }

    private boolean matchesFeed(FeedHistoryEntry feed, List<Place> places, LocationRules rules) {
        if (feed.article() != null) {
            return matchesLocation(feed.article().title(), feed.article().description(), places, rules);
        }
        if (feed.rssItem() != null) {
            return matchesLocation(feed.rssItem().title(), feed.rssItem().description(), places, rules);
        }
        return false;
    }

    private boolean matchesLocation(String title, String description, List<Place> places, LocationRules rules) {
        return places.stream().map(place -> matchContent(title, description, place, rules))
                .anyMatch(result -> result == LocationRules.Result.POSSIBLE_EVENT_LOCATION
                        || result == LocationRules.Result.LOCAL_NEWS);
    }

    private LocationRules.Result matchContent(String title, String description, Place place, LocationRules rules) {
        var descriptionResult = matchDescription(description, place, rules);
        if (descriptionResult.isPresent() && descriptionResult.get() != LocationRules.Result.MENTION) {
            return descriptionResult.get();
        }
        return matchTitle(title, place, rules).or(() -> descriptionResult).orElse(rules.defaultResult());
    }

    private Optional<LocationRules.Result> matchTitle(String title, Place place, LocationRules rules) {
        return summarizeMatches(matchTextAgainstRules(title, place, rules));
    }

    private Optional<LocationRules.Result> matchDescription(String description, Place place, LocationRules rules) {
        var matches = splitSentences(description, rules.languageCode()).stream()
                .flatMap(sentence -> matchTextAgainstRules(sentence, place, rules).stream())
                .toList();
        return summarizeMatches(matches);
    }

    private List<String> splitSentences(String text, String languageCode) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        var iterator = BreakIterator.getSentenceInstance(Locale.forLanguageTag(languageCode));
        iterator.setText(text);
        var sentences = new ArrayList<String>();
        int start = iterator.first();
        for (int end = iterator.next(); end != BreakIterator.DONE; end = iterator.next()) {
            sentences.add(text.substring(start, end));
            start = end;
        }
        return sentences;
    }

    private Optional<LocationRules.Result> summarizeMatches(List<RuleMatch> matches) {
        for (var result : List.of(LocationRules.Result.POSSIBLE_EVENT_LOCATION,
                LocationRules.Result.LOCAL_NEWS, LocationRules.Result.NEGATED_EVENT_LOCATION)) {
            if (matches.stream().anyMatch(match -> match.result() == result)) {
                return Optional.of(result);
            }
        }
        return matches.isEmpty()
                ? Optional.empty()
                : Optional.of(LocationRules.Result.MENTION);
    }

    private LocationRules loadLocationRules(boolean required) {
        if (locationRulesFile == null || locationRulesFile.isBlank()) {
            if (required) {
                throw new IllegalStateException("Set EAGLE_EYE_LOCATION_RULES_FILE for locality matching");
            }
            return null;
        }
        try {
            return mapper.readValue(new File(locationRulesFile), LocationRules.class);
        } catch (JacksonException e) {
            if (required) {
                throw e;
            }
            log.warn("Could not load location rules for alias lookup. Using literal search.");
            return null;
        }
    }

}
