package com.osint.service;

import com.osint.db.model.FeedHistoryEntry;
import com.osint.db.model.Place;
import com.osint.db.model.PlaceType;
import com.osint.db.repository.FeedHistoryRepository;
import com.osint.db.repository.PlaceRepository;
import com.osint.model.AllNewsApiArticle;
import com.osint.model.RssItem;
import com.osint.service.FeedService;
import com.osint.service.PlaceService;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

class FeedLocationSearchTest {
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void includesTitleDescriptionAndNegatedMentionsAndFiltersBeforePaging() {
        var titleAfterOrigin = article("title-after-origin", "W Katowicach doszło do pożaru.",
                "Strażacy z Katowic przyjechali na miejsce.");
        var negated = article("negated", "W Katowicach doszło do pożaru.",
                "Nie doszło do pożaru w Katowicach.");
        var titleOnly = article("title", "W Katowicach doszło do pożaru.", null);
        var descriptionFirst = article("description", "Nie doszło do pożaru w Katowicach.",
                "Komunikat służb. W Katowicach doszło do pożaru.");
        var rss = FeedHistoryEntry.builder().id("rss")
                .rssItem(new RssItem("Komunikat", null, "W Katowicach doszło do pożaru.", null, null)).build();
        var noEvidence = article("mention", "Katowice w wiadomościach.", "Komunikat służb.");
        var unrelated = article("unrelated", "Komunikat służb.", null);
        var service = service(List.of(unrelated, titleAfterOrigin, negated, titleOnly, descriptionFirst, rss, noEvidence));
        assertEquals(List.of("title-after-origin", "negated", "title", "description", "rss", "mention"),
                service.searchFeeds(null, null, null, "Katowice", 0, 20)
                        .map(FeedHistoryEntry::id).collectList().block(Duration.ofSeconds(5)));
        assertEquals(List.of("negated"),
                service.searchFeeds(null, null, null, "Katowice", 1, 1)
                        .map(FeedHistoryEntry::id).collectList().block(Duration.ofSeconds(5)));
    }

    @Test
    void returnsBielskoBialaTrainingReportUsingItsDescriptionAndInflectedAlias() {
        String description = "We wtorek w siedzibie Komendy Miejskiej Policji w Bielsku-Białej "
                + "przy ulicy Wapiennej odbyło się szkolenie, którego głównym celem było przygotowanie "
                + "policjantów do działania w sytuacjach bezpośredniego zagrożenia życia i zdrowia.";
        var training = FeedHistoryEntry.builder().id("training")
                .rssItem(new RssItem("Policjanci szkolili się z żołnierzami 18 Bielskiego Batalionu "
                        + "Powietrznodesantowego", null, description, null, null)).build();
        var cancelled = article("cancelled", "W Bielsku-Białej odbędzie się szkolenie.",
                "Nie odbędzie się szkolenie w Bielsku-Białej.");
        var origin = article("origin", "Szkolenie", "Strażacy z Bielska-Białej pojechali na szkolenie.");
        var place = Place.builder().geoId("3103402").name("Bielsko-Biała")
                .placeType(PlaceType.LOCALITY).build();
        var otherPlace = Place.builder().geoId("other").name("Bielsko").placeType(PlaceType.LOCALITY).build();
        var service = service(List.of(training, cancelled, origin), place, otherPlace);
        for (String keyword : List.of("Bielsko-Biała", "Bielsko", "Bielsku-Białej")) {
            assertEquals(List.of("training", "cancelled", "origin"), service.searchFeeds("pl", null, null, keyword, 0, 20)
                    .map(FeedHistoryEntry::id).collectList().block(Duration.ofSeconds(5)), keyword);
        }

        var inflectedRecord = Place.builder().geoId("3103402").name("Bielsku-Białej")
                .placeType(PlaceType.LOCALITY).build();
        assertEquals(List.of("training"), service(List.of(training), inflectedRecord)
                .searchFeeds("pl", null, null, "bielsko biala", 0, 20)
                .map(FeedHistoryEntry::id).collectList().block(Duration.ofSeconds(5)));
    }

    @Test
    void spacedAsciiCitySearchMatchesRegisteredInflectionsButRejectsPartialCompoundNames() {
        var city = Place.builder().geoId("bielsko-biala").name("Bielsko-Biała")
                .aliases(List.of("Bielsku", "Bielsku-Białej")).build();
        var reports = List.of(
                article("short-alias", "Szkolenie", "Odbyło się szkolenie w Bielsku."),
                article("full-alias", "Szkolenie", "Odbyło się szkolenie w Bielsku-Białej."),
                article("different-place", "Szkolenie", "Odbyło się szkolenie w Bielsku-Północnym."));
        var found = service(reports, city).searchFeeds("pl", null, null, "bielsko biala", 0, 20)
                .map(FeedHistoryEntry::id).collectList().block(Duration.ofSeconds(5));
        assertEquals(List.of("short-alias", "full-alias"), found);

        var withoutShortAlias = Place.builder().name("Bielsko-Biała")
                .aliases(List.of("Bielsku-Białej")).build();
        assertEquals(List.of("full-alias"),
                service(reports, withoutShortAlias).searchFeeds("pl", null, null, "bielsko biala", 0, 20)
                        .map(FeedHistoryEntry::id).collectList().block(Duration.ofSeconds(5)));
    }

    @Test
    void findsRealTrainingAndConcertReportsByTheirVenuesOrMentionedPoliceHeadquarters() {
        var training = FeedHistoryEntry.builder().id("c3c9f273-6d96-4aa4-a761-8fe43320ef31")
                .rssItem(new RssItem("Wiedza i współpraca w walce z handlem ludźmi", null,
                        "Wczoraj w Komendzie Miejskiej Policji w Sosnowcu odbyło się szkolenie "
                                + "poświęcone problematyce handlu ludźmi. W przedsięwzięciu udział wzięli "
                                + "funkcjonariusze Placówki Straży Granicznej w Sosnowcu oraz podkom. "
                                + "Szymon Czysz z Wydziału Prewencji Komendy Wojewódzkiej Policji w Katowicach.",
                        null, null)).build();
        var concert = FeedHistoryEntry.builder().id("be8e50c2-9245-4ae2-a3e7-805ec485a6fe")
                .rssItem(new RssItem("Koncert Równościowy – muzyka, która łączy kultury "
                        + "i przypomina o prawach człowieka", null,
                        "W Jastrzębiu-Zdroju odbył się Koncert Równościowy zorganizowany z okazji "
                                + "Międzynarodowego Dnia Praw Człowieka. Wydarzenie, którego współorganizatorem "
                                + "była Komenda Wojewódzka Policji w Katowicach, połączyło muzykę, śpiew "
                                + "i prezentację kulturowego dziedzictwa mniejszości narodowych.",
                        null, null)).build();
        var reports = List.of(training, concert);
        var sosnowiec = Place.builder().geoId("3085128").name("Sosnowiec").placeType(PlaceType.LOCALITY).build();
        var jastrzebie = Place.builder().geoId("3097391").name("Jastrzębie Zdrój")
                .placeType(PlaceType.LOCALITY).aliases(List.of("Jastrzębie-Zdrój")).build();
        assertEquals(List.of(training.id()), service(reports, sosnowiec)
                .searchFeeds("pl", null, null, "Sosnowiec", 0, 20)
                .map(FeedHistoryEntry::id).collectList().block(Duration.ofSeconds(5)));
        assertEquals(List.of(concert.id()), service(reports, jastrzebie)
                .searchFeeds("pl", null, null, "jastrzebie zdroj", 0, 20)
                .map(FeedHistoryEntry::id).collectList().block(Duration.ofSeconds(5)));
        assertEquals(List.of(training.id(), concert.id()),
                service(reports).searchFeeds("pl", null, null, "Katowice", 0, 20)
                        .map(FeedHistoryEntry::id).collectList().block(Duration.ofSeconds(5)));
    }

    @Test
    void includesLocalTopicsVisitsAndIncidentsAndUsesTitleAfterAnOriginMention() {
        var topic = article("transport", "Katowice: Kierowcy coraz częściej korzystają z centrów przesiadkowych",
                "Ponad 347 tys. wjazdów na parkingi przy katowickich centrach przesiadkowych.");
        var visit = article("hospital", "Śląscy policjanci wspólnie dla małych pacjentów",
                "Śląscy policjanci po raz kolejny odwiedzili dzieciaki przebywające na oddziałach "
                        + "w Górnośląskim Centrum Zdrowia Dziecka w Katowicach.");
        String html = "<p>Strażacy i pirotechnicy przeprowadzili dziś działania na terenie Wydziału "
                + "Nauk Przyrodniczych Uniwersytetu Śląskiego w Katowicach.</p>";
        var campus = FeedHistoryEntry.builder().id("campus")
                .rssItem(new RssItem("Akcja strażaków i pirotechników na Uniwersytecie Śląskim", null,
                        html, null, null)).build();
        var assault = article("assault", "Pobicie w Katowicach. Policja podejrzewa tych mężczyzn",
                "Policjanci z Katowic próbują ustalić tożsamość trzech mężczyzn podejrzewanych o udział w pobiciu.");
        var crossing = article("crossing", "Wjechała na przejazd podczas opuszczania rogatek",
                "Niebezpieczna sytuacja na przejeździe kolejowym w Katowicach.");
        var institution = article("organization", "Komendant spotkał się z laureatami konkursów",
                "Komendant Wojewódzki Policji w Katowicach spotkał się z policjantami.");
        var airport = article("airport", "Służby ćwiczyły działania na miejscu katastrofy lotniczej",
                "W Porcie Lotniczym Katowice-Pyrzowice odbyło się szkolenie.");
        var reports = List.of(topic, visit, campus, assault, crossing, institution, airport);
        var found = service(reports).searchFeeds("pl", null, null, "Katowice", 0, 20)
                .collectList().block(Duration.ofSeconds(5));
        assertNotNull(found);
        assertEquals(List.of("transport", "hospital", "campus", "assault", "crossing", "organization"),
                found.stream().map(FeedHistoryEntry::id).toList());
        assertEquals(html, found.get(2).rssItem().description());
    }

    @Test
    void includesTheBytomProsthesisReportWithoutAnEventRuleAndRejectsPartialPlaceNames() {
        var bytom = Place.builder().geoId("3101950").name("Bytom")
                .placeType(PlaceType.LOCALITY).build();
        var prosthesis = FeedHistoryEntry.builder().id("e13efb6e-8d54-47d5-a662-255b398e1476")
                .rssItem(new RssItem("Nowoczesna proteza nadgarstka po raz pierwszy w Bytomiu", null,
                        "<p>Ortopedzi z bytomskiego Szpitala Specjalistycznego nr 4 wykonali pierwszy zabieg "
                                + "wszczepienia protezy nadgarstka MOTEC.</p>",
                        "Thu, 17 Dec 2026 07:59:57 +0000", null)).build();
        var descriptionOnly = article("description-only", "Nowa usługa", "Informacje dla mieszkańców Bytomia.");
        var partial = article("partial", "Bytomianka otrzymała nagrodę", "Nowości w Bytomiu-Północnym.");
        var unrelated = article("unrelated", "Nowa proteza", null);
        var service = service(List.of(partial, prosthesis, unrelated, descriptionOnly), bytom);
        for (String keyword : List.of("Bytom", "Bytomiu", "bytomia")) {
            assertEquals(List.of(prosthesis.id(), "description-only"),
                    service.searchFeeds("pl", null, null, keyword, 0, 20)
                            .map(FeedHistoryEntry::id).collectList().block(Duration.ofSeconds(5)), keyword);
        }
        assertEquals(List.of("description-only"),
                service.searchFeeds("pl", null, null, "Bytom", 1, 1)
                        .map(FeedHistoryEntry::id).collectList().block(Duration.ofSeconds(5)));
    }

    private FeedHistoryEntry article(String id, String title, String description) {
        var fields = new java.util.HashMap<String, String>(Map.of("title", title));
        if (description != null) fields.put("description", description);
        return FeedHistoryEntry.builder().id(id)
                .article(mapper.convertValue(fields, AllNewsApiArticle.class)).build();
    }

    private FeedService service(List<FeedHistoryEntry> observations) {
        return service(observations, Place.builder().geoId("3096472").name("Katowice")
                .placeType(PlaceType.LOCALITY).aliases(List.of("Katowice", "Katowicy")).build());
    }

    private FeedService service(List<FeedHistoryEntry> observations, Place... localities) {
        var places = (PlaceRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{PlaceRepository.class}, (proxy, method, args) -> {
                    if (method.getName().equals("findById")) {
                        return Stream.of(localities).filter(candidate -> args[0].equals(candidate.geoId())).findFirst();
                    }
                    assertEquals("searchByNameOrAliases", method.getName());
                    var pattern = Pattern.compile((String) args[0], Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
                    return Stream.of(localities).filter(place -> {
                        var aliases = place.aliases() == null ? Stream.<String>empty() : place.aliases().stream();
                        return Stream.concat(Stream.of(place.name()), aliases)
                                .anyMatch(name -> pattern.matcher(name).matches());
                    }).toList();
                });
        var history = (FeedHistoryRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{FeedHistoryRepository.class}, (proxy, method, args) -> {
                    assertEquals("search", method.getName());
                    assertNull(args[3], "Inflected names must reach location matching");
                    var pageable = (Pageable) args[4];
                    assertTrue(pageable.isUnpaged(), "Apply paging after location matching");
                    assertEquals(Sort.by(Sort.Direction.DESC, "collectedAt", "id"), pageable.getSort());
                    return Flux.fromIterable(observations);
                });
        var service = new FeedService(history, mapper, com.osint.support.PlaceServices.withRepository(places));
        ReflectionTestUtils.setField(service, "locationRulesFile", "docs/research/poland-event-location-rules.json");
        return service;
    }
}
