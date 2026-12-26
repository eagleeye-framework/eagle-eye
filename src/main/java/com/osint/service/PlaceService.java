package com.osint.service;

import com.osint.db.model.Place;
import com.osint.db.model.PlaceType;
import com.osint.db.repository.PlaceRepository;
import com.osint.geography.LocationRules;
import com.osint.model.PlaceCoverage;
import com.osint.model.PlaceInformation;
import com.osint.mapper.WikipediaPlaceMapper;
import com.osint.wikipedia.WikipediaProperties;
import com.osint.wikidata.WikidataResponse;
import java.time.Instant;
import com.osint.model.PlaceLookupResult;
import com.osint.wikidata.WikidataClient;
import com.osint.wikidata.WikidataProperties;
import com.osint.wikipedia.WikipediaClient;
import com.osint.wikipedia.WikipediaResponse;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class PlaceService {
    private static final String WORD_SEPARATOR = "[\\s\\p{Zs}\\-‐‑]+";
    private static final Pattern BETWEEN_WORDS = Pattern.compile(
            "(?<=[\\p{L}\\p{M}\\p{N}])" + WORD_SEPARATOR + "(?=[\\p{L}\\p{N}])");

    private final PlaceRepository repository;
    private final WikipediaClient wikipediaClient;
    private final WikidataClient wikidataClient;
    private final WikidataProperties wikidataProperties;
    private final WikipediaProperties wikipediaProperties;
    private final WikipediaPlaceMapper placeMapper;

    public PlaceService(PlaceRepository repository, WikipediaClient client,
                        WikidataClient wikidataClient, WikidataProperties wikidataProperties,
                        WikipediaProperties wikipediaProperties, WikipediaPlaceMapper placeMapper) {
        this.repository = repository;
        this.wikipediaClient = client;
        this.wikidataClient = wikidataClient;
        this.wikidataProperties = wikidataProperties;
        this.wikipediaProperties = wikipediaProperties;
        this.placeMapper = placeMapper;
    }

    /** Resolves imported names of any supported place type without inventing event geography. */
    public PlaceLookupResult lookup(String country, String keyword, PlaceType type, String region, LocationRules rules) {
        var countryCode = country.toUpperCase(Locale.ROOT);
        var pattern = namePattern(Normalizer.normalize(keyword.strip(), Normalizer.Form.NFC));
        var parents = new HashMap<String, Optional<Place>>();
        String regionId = null;
        if (region != null) {
            try (var regions = repository.streamForLookup(countryCode, PlaceType.REGION,
                    namePattern(Normalizer.normalize(region.strip(), Normalizer.Form.NFC)), Sort.by("geoId"))) {
                var candidates = regions.limit(2).toList();
                if (candidates.size() != 1) {
                    throw new IllegalArgumentException("Region could not be resolved uniquely; refine the region");
                }
                regionId = candidates.getFirst().geoId();
            }
        }
        var configured = new ArrayList<Place>();
        if (type == PlaceType.LOCALITY && rules != null && country.equalsIgnoreCase(rules.countryCode())) {
            var compiled = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            var ids = rules.localityAliases().entrySet().stream()
                    .filter(entry -> Stream.concat(entry.getValue().keywords().stream(), entry.getValue().mentions().stream())
                            .anyMatch(alias -> compiled.matcher(alias).matches()))
                    .map(Map.Entry::getKey).toList();
            if (!ids.isEmpty()) repository.findAllById(ids).forEach(configured::add);
        }
        var scope = regionId;
        var seen = new HashSet<String>();
        List<Place> matches;
        try (var direct = repository.streamForLookup(countryCode, type, pattern, Sort.by("name", "geoId"))) {
            matches = Stream.concat(direct, configured.stream())
                    .filter(place -> country.equalsIgnoreCase(place.countryCode()) && place.placeType() == type)
                    .filter(place -> place.geoId() != null && !place.geoId().isBlank())
                    .filter(place -> scope == null || ancestors(place, parents).stream()
                            .anyMatch(parent -> scope.equals(parent.geoId())))
                    .filter(place -> seen.add(place.geoId())).limit(21).toList();
        }
        return new PlaceLookupResult(matches.stream().limit(20).map(place -> {
            var coordinates = place.latitude() != null && place.longitude() != null
                    && Double.isFinite(place.latitude()) && Double.isFinite(place.longitude())
                    && Math.abs(place.latitude()) <= 90 && Math.abs(place.longitude()) <= 180;
            var context = ancestors(place, parents).stream()
                    .filter(parent -> parent.placeType() != PlaceType.COUNTRY)
                    .map(Place::name).filter(java.util.Objects::nonNull).distinct().toList();
            return new PlaceLookupResult.Match(place.geoId(), place.name(), country.toLowerCase(Locale.ROOT), type,
                    coordinates ? place.latitude() : null, coordinates ? place.longitude() : null, context);
        }).toList(), matches.size() > 20);
    }



    private List<Place> ancestors(Place place, Map<String, Optional<Place>> cache) {
        var result = new ArrayList<Place>();
        var visited = new HashSet<String>();
        visited.add(place.geoId());
        var parentId = place.parentGeoId();
        while (parentId != null && visited.add(parentId) && result.size() < 8) {
            var parent = cache.computeIfAbsent(parentId, repository::findById).orElse(null);
            if (parent == null || !place.countryCode().equalsIgnoreCase(parent.countryCode())) break;
            result.add(parent);
            parentId = parent.parentGeoId();
        }
        return result;
    }

    /** Bounded candidate set; no full-country locality or alias index is loaded. */
    public List<Place> markerCandidates(LocationRules rules) {
        if (rules.localityAliases().isEmpty()) return List.of();
        return repository.findAllById(rules.localityAliases().keySet()).stream()
                .filter(place -> place.placeType() == PlaceType.LOCALITY)
                .filter(place -> rules.countryCode().equalsIgnoreCase(place.countryCode()))
                .toList();
    }

    public PlaceCoverage coverage(LocationRules rules, String source) {
        var places = markerCandidates(rules);
        var imported = places.stream().map(Place::geoId).collect(Collectors.toSet());
        var missing = rules.localityAliases().keySet().stream()
                .filter(id -> !imported.contains(id)).sorted().toList();
        var invalid = places.stream().filter(place -> place.latitude() == null || place.longitude() == null
                        || !Double.isFinite(place.latitude()) || !Double.isFinite(place.longitude())
                        || Math.abs(place.latitude()) > 90 || Math.abs(place.longitude()) > 180)
                .map(Place::geoId).sorted().toList();
        return new PlaceCoverage(rules.countryCode().toLowerCase(Locale.ROOT), source,
                rules.localityAliases().size(), places.size(), missing.size(), invalid.size(),
                missing.stream().limit(20).toList(), invalid.stream().limit(20).toList());
    }

    /** Prefers exact names and aliases, then tries common Polish spelling variants. */
    public List<Place> search(String keyword) {
        return searchPlaces(keyword);
    }

    /** Runs on a worker thread: the selected registry ID must match the Wikipedia entity's GeoNames claim. */
    public PlaceInformation retrievePlaceInformation(String placeId, String nationId, String language) {
        if (placeId == null || !placeId.matches("[1-9][0-9]{0,19}")
                || nationId == null || !nationId.matches("(?i)[a-z]{2}")) {
            throw new IllegalArgumentException("Invalid place ID or country");
        }
        String edition = wikipediaProperties.defaultLanguage();
        if (language != null && !edition.equalsIgnoreCase(language)) {
            throw new IllegalArgumentException("Wikipedia language is not configured for this country");
        }
        var place = repository.findById(placeId)
                .filter(candidate -> nationId.equalsIgnoreCase(candidate.countryCode()))
                .orElseThrow(() -> new NoSuchElementException("Place not found in this country"));
        var search = checkedWikipedia(wikipediaClient.search(place.name()).block());
        if (search.query().search() == null) {
            throw new IllegalStateException("Wikipedia returned an invalid search response");
        }
        for (var hit : search.query().search()) {
            if (hit == null || hit.pageid() == null || !Integer.valueOf(0).equals(hit.ns())) continue;
            var introduction = checkedWikipedia(wikipediaClient.introduction(hit.pageid()).block());
            if (introduction.query().pages() == null) {
                throw new IllegalStateException("Wikipedia returned an invalid page response");
            }
            for (var page : introduction.query().pages()) {
                if (!usablePage(page) || !matchesPlace(page, place)) continue;
                var image = retrievePlaceImage(page);
                var source = placeMapper.toSource(page, edition, introduction.query().rightsinfo(), Instant.now());
                var section = placeMapper.toDescription(page, List.of(source.id()));
                return placeMapper.toInformation(place, edition, List.of(section), List.of(source), image);
            }
        }
        throw new NoSuchElementException("No verified Wikipedia description is available for this place");
    }

    private PlaceInformation.Image retrievePlaceImage(WikipediaResponse.Page page) {
        if (page.thumbnail() == null || page.thumbnail().source() == null
                || page.thumbnail().source().isBlank() || page.pageimage() == null
                || page.pageimage().isBlank() || "local".equals(page.imagerepository())) return null;
        // Image metadata is optional; its absence must not hide a verified description.
        var response = wikipediaClient.imageInfo(page.pageimage()).onErrorComplete().block();
        if (response == null || response.error() != null || response.query() == null
                || response.query().pages() == null) return null;
        var file = response.query().pages().stream().filter(Objects::nonNull)
                .filter(candidate -> !Boolean.TRUE.equals(candidate.missing()))
                .filter(candidate -> candidate.imageinfo() != null)
                .flatMap(candidate -> candidate.imageinfo().stream()).filter(Objects::nonNull)
                .findFirst().orElse(null);
        if (file == null) return null;
        return placeMapper.toImage(page.thumbnail(), page.pageimage(), page.title(), file,
                imageMetadata(file, "Artist"), imageMetadata(file, "Credit"),
                imageMetadata(file, "Attribution"), imageMetadata(file, "LicenseShortName"),
                imageMetadata(file, "LicenseUrl"));
    }

    private String imageMetadata(WikipediaResponse.ImageInfo file, String key) {
        var metadata = file.extmetadata() == null ? null : file.extmetadata().get(key);
        if (metadata == null || metadata.value() == null) return null;
        var text = org.springframework.web.util.HtmlUtils.htmlUnescape(
                metadata.value().replaceAll("<[^>]*>", " ")).replaceAll("[\\s\\p{Zs}]+", " ").strip();
        return text.isEmpty() ? null : text;
    }

    private WikipediaResponse checkedWikipedia(WikipediaResponse response) {
        if (response == null || response.error() != null || response.query() == null) {
            throw new IllegalStateException("Wikipedia returned an invalid response");
        }
        return response;
    }

    private boolean usablePage(WikipediaResponse.Page page) {
        return page != null && !Boolean.TRUE.equals(page.missing())
                && Integer.valueOf(0).equals(page.ns()) && page.pageid() != null
                && page.extract() != null && !page.extract().isBlank()
                && page.pageprops() != null && !page.pageprops().containsKey("disambiguation");
    }

    private boolean matchesPlace(WikipediaResponse.Page page, Place place) {
        if (!(page.pageprops().get("wikibase_item") instanceof String item)
                || !item.matches("Q[1-9][0-9]*")) return false;
        var response = wikidataClient.getEntity(item).block();
        if (response == null || response.entities() == null || response.entities().get(item) == null) {
            throw new IllegalStateException("Wikidata returned an invalid entity response");
        }
        var entity = response.entities().get(item);
        if ((entity.missing() != null && !entity.missing().isNull()) || entity.claims() == null) return false;
        if(isGeoIdMatch(entity, place)){
            return true;
        } else {
            return isParentIdMatch(entity, place);
        }
    }

    private boolean isParentIdMatch(WikidataResponse.Entity entity, Place place){
        var municipality = findMunicipalityParent(place)
                .filter(parent -> sharesPlaceName(place, parent));
        return entity.claims().getOrDefault(wikidataProperties.geonamesProperty(), List.of()).stream()
                .filter(Objects::nonNull)
                .filter(statement -> "normal".equals(statement.rank()) || "preferred".equals(statement.rank()))
                .map(WikidataResponse.Statement::mainsnak).filter(Objects::nonNull)
                .filter(snak -> "value".equals(snak.snaktype()))
                .map(WikidataResponse.Snak::datavalue).filter(Objects::nonNull)
                .filter(value -> "string".equals(value.type()) && value.value() != null && value.value().isString())
                .anyMatch(value -> municipality
                        .stream()
                        .anyMatch(location -> location.geoId().equals(value.value().asString())));
    }

    private boolean isGeoIdMatch(WikidataResponse.Entity entity, Place place){
        return entity.claims().getOrDefault(wikidataProperties.geonamesProperty(), List.of()).stream()
                .filter(Objects::nonNull)
                .filter(statement -> "normal".equals(statement.rank()) || "preferred".equals(statement.rank()))
                .map(WikidataResponse.Statement::mainsnak).filter(Objects::nonNull)
                .filter(snak -> "value".equals(snak.snaktype()))
                .map(WikidataResponse.Snak::datavalue).filter(Objects::nonNull)
                .filter(value -> "string".equals(value.type()) && value.value() != null && value.value().isString())
                .anyMatch(value -> place.geoId().equals(value.value().asString()));
    }

    private Optional<Place> findMunicipalityParent(Place place) {
        if (place.placeType() == PlaceType.LOCALITY && place.parentGeoId() != null
                && !place.parentGeoId().isBlank()) {
            var checkedPlace = repository.findById(place.parentGeoId());
            return checkedPlace
                    .filter(location -> location.placeType() == PlaceType.MUNICIPALITY
                            && location.countryCode().equals(place.countryCode()));
        }
        return Optional.empty();
    }

    private boolean sharesPlaceName(Place locality, Place municipality) {
        var localityNames = normalizedPlaceNames(locality);
        return normalizedPlaceNames(municipality).stream().anyMatch(localityNames::contains);
    }

    private Set<String> normalizedPlaceNames(Place place) {
        return Stream.concat(Stream.of(place.name()),
                        place.aliases() == null ? Stream.<String>empty() : place.aliases().stream())
                .filter(Objects::nonNull)
                .map(name -> Normalizer.normalize(name, Normalizer.Form.NFC)
                        .replaceAll("[\\s\\p{Zs}]+", " ").strip().toLowerCase(Locale.ROOT))
                .filter(name -> !name.isEmpty())
                .collect(Collectors.toSet());
    }

    private List<Place> searchPlaces(String keyword){
        if (keyword == null || keyword.isBlank()) {
            throw new IllegalArgumentException("keyword must not be blank");
        }
        String name = Normalizer.normalize(keyword.strip(), Normalizer.Form.NFC);
        var matches = repository.searchByNameOrAliases(namePattern(name));
        var exact = matches.stream().filter(place -> name.equalsIgnoreCase(place.name())
                        || (place.aliases() != null && place.aliases().stream().anyMatch(name::equalsIgnoreCase)))
                .toList();
        return exact.isEmpty() ? matches : exact;
    }

    /** Adds a uniquely configured locality to any matches from the places collection. */
    List<Place> includeConfiguredAlias(String keyword, LocationRules rules, List<Place> matches) {
        if (rules.localityAliases().isEmpty()) {
            return matches;
        }
        String name = Normalizer.normalize(keyword.strip(), Normalizer.Form.NFC);
        var pattern = Pattern.compile(namePattern(name), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        var ids = rules.localityAliases().entrySet().stream()
                .filter(entry -> Stream.concat(entry.getValue().keywords().stream(), entry.getValue().mentions().stream())
                        .anyMatch(alias -> pattern.matcher(alias).matches()))
                .map(Map.Entry::getKey)
                .limit(2)
                .toList();
        if (ids.size() != 1 || matches.stream().anyMatch(place -> ids.getFirst().equals(place.geoId()))) {
            return matches;
        }
        var configuredPlace = repository.findById(ids.getFirst())
                .filter(place -> place.placeType() == PlaceType.LOCALITY);
        return Stream.concat(matches.stream(), configuredPlace.stream()).toList();
    }

    private String namePattern(String name) {
        String spelling = BETWEEN_WORDS.splitAsStream(name)
                .map(this::polishSpelling)
                .collect(Collectors.joining(WORD_SEPARATOR));
        return "\\A" + spelling + "\\z";
    }

    private String polishSpelling(String word) {
        return word.codePoints().mapToObj(character -> switch (Character.toLowerCase(character)) {
            case 'a' -> "[aą]";
            case 'c' -> "[cć]";
            case 'e' -> "[eę]";
            case 'l' -> "[lł]";
            case 'n' -> "[nń]";
            case 'o' -> "[oó]";
            case 's' -> "[sś]";
            case 'z' -> "[zźż]";
            default -> Pattern.quote(Character.toString(character));
        }).collect(Collectors.joining());
    }
}
