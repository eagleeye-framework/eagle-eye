package com.osint.service;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.model.Place;
import com.osint.model.EventLocation;
import com.osint.model.SourceDefinition;
import com.osint.model.PlaceLookupResult;
import com.osint.model.PlaceCoverage;
import com.osint.db.model.PlaceType;
import com.osint.db.repository.FeedHistoryRepository;
import com.osint.geography.LocationRules;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.util.retry.Retry;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.text.Normalizer;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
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

    @Value("${eagle-eye.geonames.country-code:pl}")
    private String locationRulesCountry = "pl";

    private RulesSnapshot rulesSnapshot;

    private record RulesSnapshot(String source, long modified, long size, LocationRules rules) { }

    /** Internal import diagnostics; does not create places or infer coordinates. */
    public Mono<PlaceCoverage> placeCoverage() {
        return Mono.fromCallable(() -> placeService.coverage(loadLocationRules(true),
                        locationRulesFile == null || locationRulesFile.isBlank() ? "bundled" : "override"))
                .subscribeOn(Schedulers.boundedElastic());
    }

    public Mono<PlaceLookupResult> lookupPlaces(String country, String keyword, PlaceType type, String region) {
        return Mono.fromCallable(() -> placeService.lookup(country, keyword, type, region, loadLocationRules(false)))
                .subscribeOn(Schedulers.boundedElastic());
    }

    public Flux<FeedHistoryEntry> retrieveTopLatestNews(String nationId, String regionId, String cityId,
                                                       String keyword, Instant asOf, int page, int size) {
        return repository.latest(nationId, regionId, cityId, keyword, asOf, PageRequest.of(page, size));
    }

    /** Searches this instance's history using optional collection-area and text filters. */
    public Flux<FeedHistoryEntry> searchFeeds(String nationId, String regionId, String cityId,
                                              String keyword, int page, int size) {
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "collectedAt", "id"));
        return searchWithLocationRules(keyword, pageable,
                (term, paging) -> repository.search(nationId, regionId, cityId, term, paging));
    }

    public Flux<FeedHistoryEntry> retrieveHistoryNews(String nationId, String regionId, String cityId,
                                                     String keyword, Instant asOf, int page, int size) {
        return Flux.defer(() -> {
            var anchor = asOf == null ? Instant.now() : asOf;
            return searchWithLocationRules(keyword, PageRequest.of(page, size),
                    (term, paging) -> repository.history(nationId, regionId, cityId, term, anchor, paging));
        });
    }

    private Flux<FeedHistoryEntry> searchWithLocationRules(String keyword, Pageable pageable,
            BiFunction<String, Pageable, Flux<FeedHistoryEntry>> reader) {
        if (keyword == null) return reader.apply(null, pageable);
        return Flux.defer(() -> searchByKeyword(keyword, pageable, reader))
                .subscribeOn(Schedulers.boundedElastic());
    }

    private Flux<FeedHistoryEntry> searchByKeyword(String keyword, Pageable pageable,
            BiFunction<String, Pageable, Flux<FeedHistoryEntry>> reader) {
        var directPlaces = placeService.search(keyword);
        var rules = loadLocationRules(!directPlaces.isEmpty());
        if (rules == null) {
            return reader.apply(keyword, pageable);
        }

        var places = placeService.includeConfiguredAlias(keyword, rules, directPlaces);
        log.debug("Keyword lookup matched {} localities", places.size());
        if (places.isEmpty()) {
            return reader.apply(keyword, pageable);
        }
        return reader.apply(null, Pageable.unpaged(pageable.getSort()))
                .buffer(pageable.getPageSize())
                .concatMapIterable(feeds -> matchFeeds(feeds, places, rules))
                .skip(pageable.getOffset())
                .take(pageable.getPageSize());
    }

    /** Enrichs one bounded API page; stored observations and collection context stay untouched. */
    public Flux<SourceDefinition> locateFeeds(Flux<SourceDefinition> feeds) {
        return feeds.collectList().flatMapMany(items -> {
            if (items.isEmpty()) return Flux.empty();
            return Mono.fromCallable(() -> locatePage(items))
                    .subscribeOn(Schedulers.boundedElastic())
                    .flatMapMany(Flux::fromIterable);
        });
    }

    private List<SourceDefinition> locatePage(List<SourceDefinition> items) {
        var rules = loadLocationRules(false);
        if (rules == null) return items;
        var candidates = placeService.markerCandidates(rules).stream()
                .map(place -> new MarkerCandidate(place, extractNameAndAliases(place, rules).stream()
                        .map(name -> normalizeText(name, rules.matching().normalization()).toLowerCase(Locale.ROOT))
                        .toList())).toList();
        return items.stream().map(item -> item.withEventLocation(locateItem(item, candidates, rules))).toList();
    }

    private EventLocation locateItem(SourceDefinition item, List<MarkerCandidate> candidates, LocationRules rules) {
        var title = item.article() != null ? item.article().title()
                : item.rssItem() != null ? item.rssItem().title() : null;
        var description = item.article() != null ? item.article().description()
                : item.rssItem() != null ? item.rssItem().description() : null;
        var text = normalizeText(Objects.toString(title, "") + " " + Objects.toString(description, ""),
                rules.matching().normalization()).toLowerCase(Locale.ROOT);
        var possible = candidates.stream()
                .filter(candidate -> candidate.forms().stream().anyMatch(text::contains))
                .map(MarkerCandidate::place)
                .filter(place -> matchContent(title, description, place, rules)
                        == LocationRules.Result.POSSIBLE_EVENT_LOCATION)
                .map(place -> new LocatedPlace(place, eventEvidence(title, description, place, rules)))
                .filter(candidate -> candidate.evidence() != null).toList();
        var descriptions = possible.stream()
                .filter(candidate -> candidate.evidence().field() == EventLocation.Field.DESCRIPTION).toList();
        var preferred = descriptions.isEmpty() ? possible : descriptions;
        // Missing coordinates must not hide a second candidate and manufacture certainty.
        if (preferred.size() != 1) return null;
        var place = preferred.getFirst().place();
        if (!validCoordinates(place)) return null;
        var evidence = preferred.getFirst().evidence();
        return new EventLocation(place.geoId(), place.name(), place.countryCode().toLowerCase(Locale.ROOT),
                place.latitude(), place.longitude(), EventLocation.Precision.CITY_CENTER, evidence);
    }

    private record MarkerCandidate(Place place, List<String> forms) { }

    private record LocatedPlace(Place place, EventLocation.Evidence evidence) { }

    private boolean validCoordinates(Place place) {
        return place.latitude() != null && place.longitude() != null
                && Double.isFinite(place.latitude()) && Double.isFinite(place.longitude())
                && Math.abs(place.latitude()) <= 90 && Math.abs(place.longitude()) <= 180;
    }

    private EventLocation.Evidence eventEvidence(String title, String description, Place place, LocationRules rules) {
        var descriptionMatch = splitSentences(description, rules.languageCode()).stream()
                .flatMap(sentence -> matchTextAgainstRules(sentence, place, rules).stream())
                .filter(match -> match.result() == LocationRules.Result.POSSIBLE_EVENT_LOCATION).findFirst();
        if (descriptionMatch.isPresent()) {
            return evidence(EventLocation.Field.DESCRIPTION, descriptionMatch.get());
        }
        return matchTextAgainstRules(title, place, rules).stream()
                .filter(match -> match.result() == LocationRules.Result.POSSIBLE_EVENT_LOCATION).findFirst()
                .map(match -> evidence(EventLocation.Field.TITLE, match)).orElse(null);
    }

    private EventLocation.Evidence evidence(EventLocation.Field field, RuleMatch match) {
        var text = match.normalizedText();
        var start = text.offsetByCodePoints(match.start(), -Math.min(120, text.codePointCount(0, match.start())));
        var end = text.offsetByCodePoints(match.end(), Math.min(120, text.codePointCount(match.end(), text.length())));
        return new EventLocation.Evidence(field, match.ruleId(), text.substring(start, end).strip());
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

    /** Returns feeds mentioning a candidate place, independently of event-marker classification. */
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
        var matching = rules.matching();
        var texts = Stream.of(title, description).filter(Objects::nonNull)
                .map(text -> normalizeText(text, matching.normalization())).toList();
        return places.stream().anyMatch(place -> {
            var names = extractNameAndAliases(place, rules);
            if (names.isEmpty()) return false;
            var expression = normalizeText(buildRulesPattern(names, rules), matching.normalization());
            var pattern = Pattern.compile(expression, patternFlags(matching.javaPatternFlags()));
            return texts.stream().anyMatch(text -> pattern.matcher(text).find());
        });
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

//TODO to modify method too long and swithc with hardcoded cases
    private synchronized LocationRules loadLocationRules(boolean required) {
        var country = locationRulesCountry.toLowerCase(Locale.ROOT);
        var overridden = locationRulesFile != null && !locationRulesFile.isBlank();
        var bundled = switch (country) {
            case "pl" -> "location-rules/poland-event-location-rules.json";
            case "it" -> "location-rules/italy-event-location-rules.json";
            default -> null;
        };
        if (!overridden && bundled == null) {
            if (required) throw new IllegalStateException("No location rules for configured country");
            return null;
        }
        var file = overridden ? new File(locationRulesFile) : null;
        var source = country + ":" + (overridden ? locationRulesFile : bundled);
        var modified = overridden ? file.lastModified() : 0L;
        var size = overridden ? file.length() : 0L;
        if (rulesSnapshot != null && rulesSnapshot.source().equals(source)
                && rulesSnapshot.modified() == modified && rulesSnapshot.size() == size) {
            return rulesSnapshot.rules();
        }
        try {
            LocationRules rules;
            if (overridden) {
                rules = mapper.readValue(file, LocationRules.class);
            } else {
                try (var input = new ClassPathResource(bundled).getInputStream()) {
                    rules = mapper.readValue(input, LocationRules.class);
                }
            }
            if (!country.equalsIgnoreCase(rules.countryCode())) {
                throw new IllegalStateException("Location rules do not match configured country");
            }
            rulesSnapshot = new RulesSnapshot(source, modified, size, rules);
            return rules;
        } catch (JacksonException | IOException e) {
            if (required) throw new IllegalStateException("Could not load configured location rules", e);
            log.warn("Could not load location rules for alias lookup. Using literal search.");
            return null;
        }
    }

}
