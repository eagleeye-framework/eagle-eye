# Eagle Eye

Eagle Eye provides stored public-report history for city, regional and country feeds.
The collection architecture now separates the country workers from this history/API
application. Poland and Italy collectors publish one shared raw-report message to:

```text
Poland collector -> eagle-eye.raw-reports.pl --+
                                             +-> planned Eagle Eye consumer -> MongoDB -> feed API
Italy collector  -> eagle-eye.raw-reports.it --+
```

An opt-in Kafka consumer maps raw reports into MongoDB history. The existing
MongoDB history API remains available. The [collector](https://github.com/eagleeye-framework/eagle-eye-collector)
owns AllNewsAPI HTTP requests, source metadata, country configuration and scheduling;
those responsibilities have been removed from this repository.

## Stack and build

| Tool | Version |
| --- | --- |
| Spring Boot | 4.2.0 |
| Spring Cloud BOM | 2026.0.0 |
| Spring Cloud Stream / regular Kafka binder | Cloud-managed 5.1.0 |
| Java release / selected JDK | 27 / 27.0.1.1+4 |
| Maven / Wrapper | 3.9.16 / 3.3.4 only-script |
| Jackson / Lombok | Boot-managed 3.1.8 / 1.18.48 |
| MapStruct / Lombok binding processor | 1.6.3 / 0.2.0 |
| Frontend Maven plugin | 2.0.2 |
| Model-generation Node / npm | 26.15.0 / 12.2.3 |
| Modelina / YAML | 5.10.1 / 2.9.1 |

Use JDK 27 for command-line builds and the IDE SDK/Maven runner. Maven 3.9.16 is retained
for the IntelliJ importer compatibility constraint: Maven 3.10.3 produced
`org/apache/maven/project/ProjectUtils` sync failures. No Java downgrade is made.
Boot and Cloud manage their dependencies/plugins; unmanaged build tools are pinned.
Generated implementations and provider records are not committed; Lombok is excluded
from the executable JAR.

Spring Cloud selection was verified on 2026-12-13 against the
[official 2026.0.0 release](https://github.com/spring-cloud/spring-cloud-release/releases/tag/v2026.0.0),
[project page](https://spring.io/projects/spring-cloud/),
[Maven Central BOM](https://central.sonatype.com/artifact/org.springframework.cloud/spring-cloud-dependencies),
and [Stream reference](https://docs.spring.io/spring-cloud-stream/reference/).
The BOM targets Spring Boot 4.2.0 and manages Stream 5.1.0. Existing Java/Maven/Boot
pins remain aligned with the collector. No prereleases, snapshots or floating ranges
are selected. Direct Maven XML retrieval is restricted in this environment; the Central
listing and official release API/docs were available. Existing Node/npm/Modelina/YAML
and frontend-plugin latest-release checks were not repeated; their pins are unchanged.

```bash
./mvnw --version
./mvnw generate-sources
./mvnw verify
./mvnw spring-boot:run
# Or, after verify:
java -jar target/eagle-eye-0.1.0.jar
```

Windows uses mvnw.cmd. Default startup requires no provider credentials or running Kafka
broker. Stop foreground runs with Ctrl+C. MongoDB must be reachable to query real history.
The shared smoke action checks default startup and stops the application afterward.

## Layout

- `com.osint.EagleEyeApplication`: application entry point.
- `com.osint.api.FeedController` / `service.FeedService`: history reads.
- `com.osint.db.model.FeedHistoryEntry` / `db.repository.FeedHistoryRepository`: existing
  reactive Mongo history model and queries, without automatic migrations or retention.
- `com.osint.mapper.FeedMapper`: MapStruct-generated raw-report-to-history and history-to-response projections. The current history entity has no messageId, nationId or sourceId fields; those transport fields are not stored by this mapping. New history IDs remain null. Mapping performs no I/O or deduplication.
- `com.osint.model.RawReport`: incoming transport record; `RequestedArea`: collection
  context; `SourceDefinition`: API response item, not a configured source.
- `com.osint.source`: GeographicScope, SourceChannel and PublisherClassification.
- `tools/model-generation`: generate provider article records from
  `docs/schemas/allnewsapi-article.schema.json` into target/generated-sources/articles.
- `src/test/java/com/osint/unit` and `integration`: standard Maven test packages.
- `compose.eagle-eye.yaml`: application-only deployment; `compose.yaml` is ignored,
  host-local general infrastructure, with inline APISIX configuration.

Removed collector-only components include AllNewsAPI connection/request classes,
FeedListener, cron configuration/jobs, source registry/coverage metadata, acquisition
mapping/write orchestration, HTTP search-envelope generation and obsolete weather docs.
Those removals do not change existing database documents or the city API response.

## Inbound and outbound contracts

The two AsyncAPI files describe opposite application perspectives on **one payload**:

| Document | Application | Operation |
| --- | --- | --- |
| docs/collector-raw-reports-outbound.asyncapi.yaml | Collector | send RawReport |
| docs/eagle-eye-raw-reports-inbound.asyncapi.yaml | Eagle Eye | receive RawReport |

Both reference `docs/schemas/raw-report.schema.json`; it references the shared provider
article schema. There is no separate processed-feed event or Eagle Eye producer binding.
`docs/examples/collector-raw-report.json` is a synthetic transport envelope around an
article from the user's supplied provider sample, not a new live fetch.

Topics are `eagle-eye.raw-reports.<nationId>`, initially pl and it. The Kafka key is sourceId
(currently allnewsapi); the value is UTF-8 JSON without Java-specific type headers.
RawReport contains:

- messageId: UUID identifying this collection observation, not an upstream article/event.
- nationId and sourceId: collection country and acquisition source.
- requestedArea: scope and parent-scoped nation/region/city IDs selected for the search.
- collectedAt: collection Instant, separate from the upstream publication string.
- channel and publisherClassification: independent provenance labels.
- article: the full original provider article, attribution, AI annotations and unknown fields.

Collection country, selected area and publisher geography do not establish event location.
The current collector's API/OFFICIAL labels follow owner policy and do not verify claims.
AI location mentions are unresolved evidence. Preserve strings, truncation markers,
unknown article/publisher fields and upstream timestamps as supplied. No inferred ID,
default timezone, replacement description/summary or event geography is added.
Optional provider fields can be null on Kafka because generated records represent absent
upstream values as null. The shared payload schema describes this wire behavior rather
than inventing guarantees about the provider's HTTP API.

The listener maps and saves each received report. Schema validation and deliberate
replay handling remain future work; binder-managed dead-letter routing is configured
below. A supplied messageId maps to Mongo's ID rather than a separate field. Existing
history is not migrated. The stored entity does not retain nationId or sourceId as
separate fields.

## Spring Cloud Stream configuration

Eagle Eye uses the regular Kafka binder, not Kafka Streams. The reserved inbound binding
is `rawReports-in-0`. The `rawReports` consumer is explicitly selected; its binding
is disabled by default. It waits up to 30 seconds for the Mongo write and logs success
only afterward. Parsing and write failures must propagate to the binder for recovery.
Replay behavior and end-to-end recovery guarantees still require verification.

| Setting | Environment variable | Default |
| --- | --- | --- |
| spring.mongodb.uri | MONGODB_URI | mongodb://localhost:27017/eagle_eye |
| eagle-eye.mongo.history-collection | EAGLE_EYE_MONGO_COLLECTION | feed_history_pl |
| eagle-eye.mongo.places-collection | EAGLE_EYE_MONGO_PLACES_COLLECTION | locations_pl |
| spring.cloud.stream.kafka.binder.brokers | KAFKA_BOOTSTRAP_SERVERS | localhost:9092 |
| spring.cloud.stream.bindings.rawReports-in-0.destination | EAGLE_EYE_KAFKA_TOPICS | eagle-eye.raw-reports.pl |
| spring.cloud.stream.bindings.rawReports-in-0.group | KAFKA_CONSUMER_GROUP_ID | eagle-eye-history-pl |
| spring.cloud.stream.bindings.rawReports-in-0.consumer.auto-startup | EAGLE_EYE_KAFKA_ENABLED | false |
| spring.cloud.stream.kafka.bindings.rawReports-in-0.consumer.dlq-name | EAGLE_EYE_KAFKA_DLQ_TOPIC | input topic + .dlq |
| spring.cloud.stream.bindings.rawReports-in-0.content-type | framework setting | application/json |

Dead-letter routing is enabled on `rawReports-in-0`: after the binder's retry policy
is exhausted, failed records are routed to `eagle-eye.raw-reports.pl.dlq` or
`eagle-eye.raw-reports.it.dlq` for the corresponding country deployment. The default
follows the configured input destination; `EAGLE_EYE_KAFKA_DLQ_TOPIC` overrides it.
The binder provisions the DLQ when the enabled consumer starts, using the input
topic's partition count. There is no new output binding, custom publisher, automatic
replay or DLQ consumer. This does not change consumer retry settings. The listener
must propagate failures so binder recovery can run; it must not swallow them or
attempt a separate StreamBridge send. The original value can be malformed JSON;
the DLQ contract is [documented separately](docs/eagle-eye-raw-reports-dead-letter.asyncapi.yaml).
See the [Kafka binder DLQ options](https://docs.spring.io/spring-cloud-stream/reference/kafka/kafka-binder/config-options.html).

Compose defaults point to mongo:27017 and kafka:9092 on backbone. Setting
Set EAGLE_EYE_KAFKA_ENABLED=true to start the consumer. The Kafka binder automatically creates missing topics when the binding starts;
partition expansion, Boot Kafka admin topic creation and consumer broker-side auto-topic
creation remain disabled. Broker-side auto.create.topics.enable can remain false because
the binder provisions explicitly through Kafka Admin. A rawReports consumer is supplied. MongoDB creates the configured database and country history collection on the
first successful insert; this cannot occur until storage processing is implemented. Configuration semantics follow the
[binding reference](https://docs.spring.io/spring-cloud-stream/reference/spring-cloud-stream/binding-properties.html)
and [Kafka binder options](https://docs.spring.io/spring-cloud-stream/reference/kafka/kafka-binder/config-options.html).

Copy .env.example to the deployment host's env file, with secrets kept out of Git. The
optional JVM .env import uses unquoted Java properties syntax. Provider API keys, source
search targets and cron schedules belong in the collector's env files, not Eagle Eye's.
The Kafka cluster ID belongs only to the general broker stack and must remain stable
with its persistent volume. Existing local secrets/configuration are preserved.

## Feed history API

```bash
curl --fail-with-body --get 'http://localhost:9080/api/feeds' \
  --data-urlencode 'nationId=pl' \
  --data-urlencode 'regionId=slaskie' \
  --data-urlencode 'cityId=katowice' \
  --data-urlencode 'page=0' \
  --data-urlencode 'size=20'
```

APISIX forwards GET /api/feeds to eagle-eye:8080 on backbone. Direct container calls use
port 8080; the application publishes no host port. Country ID is required. Region and city IDs are optional and must be nonblank when supplied.
A city ID requires a region ID. An optional nonblank `keyword` narrows results by literal text. Page defaults to 0; size defaults to 20, from 1 to 100. Invalid values return
400. Mongo applies paging and collectedAt/id descending sorting. No history or an exhausted
page returns 200 with []. Results are SourceDefinition items representing stored search
context, not confirmed event geography. Offset pages can shift as new observations arrive.
The endpoint does not fetch provider data or consume Kafka.

Country and region queries use the same endpoint, for example
`GET /api/feeds?nationId=pl&regionId=slaskie&keyword=pożar`.
Area and keyword filters are combined before MongoDB sorting and pagination.
All queries read this instance's configured history collection.

When a keyword resolves to a locality in the configured places collection, search includes
feeds whose title or description contains a whole registered name or alias, independently
of event classification. Full names and aliases take priority during locality lookup.
Lookup also accepts spaces in place of hyphens and omitted Polish accents, so
`bielsko biala` can resolve to `Bielsko-Biała`. Set
`EAGLE_EYE_LOCATION_RULES_FILE` to a readable rules JSON file, such as
`docs/research/poland-event-location-rules.json` for local Polish development.
Compose mounts the host directory `/opt/eagle-eye/location-rules` read-only at
`/data/location-rules`. Before deploying this manifest, create the host directory
and place the country rules files there with read permissions for container UID 10001.
For Poland, copy the supplied JSON to `/opt/eagle-eye/location-rules/pl.json` and set
`EAGLE_EYE_LOCATION_RULES_FILE=/data/location-rules/pl.json` in `/etc/eagle-eye/pl.env`.
Configure each country instance with its own rules file. The mount requires the host
directory to exist and disables automatic directory creation.
Pagination is applied after alias matching, retaining the existing collection-time/ID
sort and seven-day publication window. For example, searching `Bytom` includes
`Nowoczesna proteza nadgarstka po raz pierwszy w Bytomiu` through the configured
`Bytomiu` alias even without an event-rule match. Plain mentions, institutional references
and reports negating an event remain searchable; inclusion does not establish event geography.
Map markers still require the existing possible-event rules, description priority and
ambiguity checks described below. Search matching uses the same whole-name boundaries,
normalization and case-insensitive flags from the country rules. The optional
`localityAliases` section adds forms by GeoNames locality ID. `keywords` adds query
shorthand alongside any direct matches, and `mentions` adds forms to look
for in articles. The Polish rules include `Bielsko` as query shorthand for GeoNames
locality `3103402`, with article forms such as `Bielsku` and `Bielsku-Białej`. The
locality must exist in the configured places collection. This path can scan history
within the supplied collection-area filters. Results retain their stored fields.
The Polish rules include city inflections compared against the GeoNames import.
See [Polish alias sources and refresh instructions](docs/research/polish-locality-aliases.md).

Keyword search is available at `GET /api/feeds/search?keyword=Katowice&page=0&size=20`.
For keywords without a locality match, it searches titles, descriptions and content in stored AllNewsAPI articles, and titles
and descriptions in RSS items. Matching is a case-insensitive literal substring; regex
characters in the keyword are treated literally. Keywords must not be blank. Pagination,
sorting and the JSON-array response follow the city endpoint. Search covers only this
instance's configured Mongo collection and does not require area IDs or assign geography.
The host-managed APISIX configuration needs a route for `/api/feeds/search` before this
path is available through the gateway. Unanchored substring searches can scan the collection;
this is not an indexed full-text search.

## Deployment and checks

Use Compose 2.20+ for application-only deployment; the ignored general stack's inline
APISIX configs require 2.23.1+. Create backbone once if absent and keep MongoDB/Kafka
reachable there. The general stack has persistent Mongo/Kafka volumes and no host ports
for those services. Never replace a Kafka cluster ID for an existing data volume.

```bash
docker compose --env-file .env -f compose.eagle-eye.yaml config --quiet
docker compose --env-file .env -f compose.eagle-eye.yaml up -d --build
python3 -m unittest discover -s .github/tests -v
```

CI runs Maven verify, Mongo integration tests (EAGLE_EYE_TEST_MONGODB_URI), default-startup
smoke, deployment/bootstrap regressions, Compose validation and Docker build. No Kafka
broker is required for default disabled startup. The existing org runner uses
self-hosted/linux/eagle-eye/contabo labels for deployment. CI and release publishing
use GitHub-hosted ubuntu-24.04 runners. Runner group access must include this repository.
Temurin's setup-java selector remains 27.0.1+100000004 for JDK 27.0.1.1+4.
Pull requests run CI once; push-triggered CI is limited to main. The image check packages
the verified JAR with the runtime Dockerfile and removes its temporary image afterward,
avoiding a second Maven/Node build inside Docker on the shared runner.

Temporary Contabo deployment preparation and rollback are described in
[docs/contabo-migration.md](docs/contabo-migration.md). Prepare the new host before
merging the migration branch: a merged PR triggers deployment. Application logs use
the json-file driver with a 10 MB limit and three files per container.

Deployment verifies the JAR before packaging it in the runtime image, then updates only
the application service. EAGLE_EYE_ENV_DIR defaults to /etc/eagle-eye on the Docker host; the script supports socket-mounted runners without host filesystem mounts,
cleans temporary secrets and does not deploy general infrastructure. Tag releases publish
verified JARs. Existing runner bootstrap retains org registration, safe hidden full-line
registration-token input over stdin, configurable group and persistent state. --wait
confirms container state rather than broker/database readiness. No production deployment,
provider call or database migration is part of this refactor.

Further ingestion work includes deliberate message validation, recovery and idempotent storage. The next agreed product phase is recorded below under "Next phase and handoff".

### Automatic releases

Updates to `main` trigger the release workflow, which verifies that commit and
publishes its executable JAR under the next patch tag. For example, `v0.1.0`
advances to `v0.1.1`. Push an explicit stable `vMAJOR.MINOR.PATCH` tag to choose
a different version. Publication runs are serialized and existing releases are
preserved when a job is rerun.

Version selection, verified artifact download and publication use the pinned
`eagle-eye-actions/release` action shared by Eagle Eye, Collector, Gateway and Frontend.

Write reviewed release notes in `docs/releases/<tag>.md` before merging. If the
version has no notes file, GitHub generates notes from merged PRs using the
categories in `.github/release.yml`. The release version identifies the verified
commit; the attached JAR retains the filename produced by that commit's Maven build.

## Geographic dictionary reader definition

Apache Commons CSV 1.14.1 is pinned for reading the GeoNames tab-separated file.
It is not managed by the selected Boot BOM. This stable release requires Java 8+
and is listed in the [Apache releases](https://commons.apache.org/csv/download_csv.cgi)
and [Maven Central](https://central.sonatype.com/artifact/org.apache.commons/commons-csv/1.14.1).

`GeoNamesPlaceReader.read()` imports the configured country file when triggered.
The reader injects instance configuration through `@Value` fields:

Spring Data MongoDB automatic index creation is enabled for annotated document indexes,
including the `Place.adminKey` index. MongoDB must be reachable and the application
account must have permission to create indexes when an index is initialized.

- `EAGLE_EYE_GEONAMES_FILE`: path to the extracted UTF-8 country file, blank by default.
- `EAGLE_EYE_NATION_ID`: instance country code, default `pl`.

For example, set `EAGLE_EYE_GEONAMES_FILE=/data/geonames/PL.txt` in the Polish
instance's host-only environment file. Docker also needs a read-only bind mount
making that file accessible at `/data/geonames/PL.txt`; setting the environment
variable alone does not copy or mount it. No dictionary mount is enabled by default,
and default startup does not read a file.

Trigger an import with `POST /internal/geonames/import` on the selected instance.
It returns HTTP 204 after the import completes. The endpoint has no authentication;
restrict access to trusted internal clients and do not expose it through public routes.

## Country instances

Run the same image in separate Compose projects with one MongoDB database and separate country collections, topics, and consumer groups. Copy `.env.pl.example` and `.env.it.example` to host-only files
`/etc/eagle-eye/pl.env` and `/etc/eagle-eye/it.env` and adjust Mongo credentials.
Protect them with directory mode 700 and file mode 600. Both default to database `eagle_eye`, with collections `feed_history_pl` and
`feed_history_it`. Set `EAGLE_EYE_MONGO_COLLECTION` per instance; existing
`feed_history`, `eagle_eye_pl`, and `eagle_eye_it` history is not migrated automatically.

```bash
docker compose --env-file /etc/eagle-eye/pl.env -f compose.eagle-eye.yaml --project-name eagle-eye-pl config --quiet
docker compose --env-file /etc/eagle-eye/it.env -f compose.eagle-eye.yaml --project-name eagle-eye-it config --quiet
docker compose --env-file /etc/eagle-eye/pl.env -f compose.eagle-eye.yaml --project-name eagle-eye-pl up -d --build
docker compose --env-file /etc/eagle-eye/it.env -f compose.eagle-eye.yaml --project-name eagle-eye-it up -d --build
```

Automatic deployment reads these two files and updates each project sequentially;
`EAGLE_EYE_ENV_DIR` changes their directory. Each instance has a distinct network
alias `eagle-eye-pl` or `eagle-eye-it`. Configure APISIX routing explicitly for each
alias before retiring the existing service: its current `eagle-eye:8080` route does
not select a country. The existing city API does not enforce nation-specific access;
separate Mongo collections provide the intended grouping when configured correctly;
they are not access-control boundaries.
Enable the Kafka binding only after Kafka and MongoDB are reachable.
Do not stop the old project until routing and any required history migration are ready.

After a successful country deployment, the deployment script removes unused older
commit-tagged images for this application. Images referenced by any container and
the current image are retained. Cleanup never removes volumes or unrelated images;
it reports cleanup failures without marking a successful service update as failed.

Deployment and startup smoke checks use pinned composite actions from the private
`eagleeye-framework/eagle-eye-actions` repository. Their deployment regression tests
run in that repository. Organization Actions access must permit this repository to
use the shared actions. The pinned commit is reviewed in the shared actions PR.

## Next phase and handoff

Updated 21 December 2026. This section records the owner's agreed scope so work
can resume in a new conversation. The items below describe future work unless
listed in the completed baseline. Read each repository's `AGENTS.md` and inspect
the working tree before making changes.

### Completed baseline

| Repository | Responsibility and current behavior |
| --- | --- |
| [eagle-eye-collector](https://github.com/eagleeye-framework/eagle-eye-collector) | Java/Spring worker collecting raw observations into country Kafka topics. The opt-in Polish RSS registry has 46 feeds after 44 additions, covering all 16 voivodeships and 22 cities with dedicated city feeds. Sources include independent outlets, local newsrooms, regional broadcasters, city editions and official bulletins. |
| [eagle-eye](https://github.com/eagleeye-framework/eagle-eye) | Mongo history, country feed API, place aliases and location-rule matching. Existing rules find locality-relevant reports and can expose one possible event city with approximate GeoNames coordinates and evidence. Real related-story groups remain pending. |
| [eagle-eye-gateway](https://github.com/eagleeye-framework/eagle-eye-gateway) | Kotlin/Gradle shared `GET /api/news` endpoint. Calls the Poland and Italy services, validates queries, returns country provenance and cursor pagination, and reports unavailable countries with HTTP 503. |
| [eagle-eye-frontend](https://github.com/eagleeye-framework/eagle-eye-frontend) | Public React/TypeScript/Vite dashboard using MapLibre. Includes a rotating globe, street map, country/region/city selection, feed, coverage details and graph view. Poland currently has 16 voivodeships and 58 city choices. Gateway mode is the default. |

The collector and frontend published `v0.1.0` with curated release notes and
verified artifacts after collector PR #6 and frontend PR #1 merged. Both merge
deployment jobs succeeded. Local verification covered collector Maven tests,
frontend build and adapter tests, browser flows, and XML parsing of the new feeds.

The frontend's Porto demonstration uses explicitly labeled fictional stories,
coverage groups and coordinates. Live Gateway observations appear in the feed.
Supported single-city reports receive approximate live markers; ambiguous reports
remain in the feed. Real related-story groups are still unresolved.

### Agreed product goal

Selecting an area should give a current picture of local events, political
developments, reported incidents and active public warnings, with links to the
original sources. The owner used Ukraine and its war situation as an example of
this experience. Dedicated Ukraine coverage belongs to a future phase. This
phase focuses on stabilizing the existing Poland/Italy services and completing
Eagle Eye-owned read features. AI and event enrichment belong to a later phase.

### Current feed, automatic updates and history

- The main feed shows reports from a rolling seven-day publication window.
- Newly available reports should appear automatically. Define the update
  mechanism and expected delivery delay during implementation. Preserve the
  user's current selection and reading position as updates arrive.
- Reports older than seven days belong in a dedicated **History** section, with
  geographic, topic, search and date-range filters. Aging out of the current feed
  preserves stored history and access to the original source.
- Use RSS `pubDate` or provider `article.publishedAt`, never `collectedAt`, for
  the rolling seven-day cutoff. Exclude missing, invalid, timezone-free and future
  publication dates. Preserve original timestamp strings.
  Recollecting an old article must not by itself make that article current again.
- Apply the current/history boundary consistently in the API, Gateway, feed,
  map and graph, including pagination and transitions as reports age.

### Current phase: stabilize Eagle Eye and finish its read features

This order supersedes the earlier expansion-first plan. It is a roadmap, not
permission to implement new inference, change contracts or modify a running host.
The owner requested **roadmap only** for Wikipedia/place information on 21 December.

1. **Stabilize collection-to-read behavior.** Verify Poland and Italy independently
   through collection, Kafka consumption, Mongo storage and the country/Gateway APIs.
   Keep collector source acquisition in the collector. In Eagle Eye, make storage,
   validation, failure propagation and operational diagnostics predictable. Preserve
   observations and document retry/replay/duplicate behavior; do not silently deduplicate,
   migrate or delete history. Verify restarts and existing persistence configuration.
2. **Finish general place navigation.** Use imported country-scoped names, aliases,
   parent links and coordinates for every supported imported place, rather than adding
   individual frontend city patches. Keep ambiguous choices, missing coordinates,
   stale lookup responses and unavailable-country behavior explicit. Navigation is
   independent of article event evidence and never creates an event marker by itself.
3. **Integrate About this place, starting with Wikipedia.** Eagle Eye owns the
   selected-place knowledge lookup and its response contract; Gateway exposes it
   through configured country services, and the frontend renders the existing popup.
   Resolve the correct encyclopedia entity using the selected registry place,
   country and parent context; do not accept the first title match or an ambiguous
   page. Preserve redirects and stable article/entity identifiers. Start with a
   sourced introduction and original-page link, then expose history/culture content
   where the source actually supplies it. Do not invent missing sections.
   Wikipedia's [TextExtracts API](https://www.mediawiki.org/wiki/Extension:TextExtracts/en)
   supports text extracts, and [Wikidata page properties/sitelinks](https://www.mediawiki.org/wiki/API:Presenting_Wikidata_knowledge)
   can support entity identity and language links; agree the matching contract before
   implementation. This is reference-content retrieval, not AI news enrichment.
4. **Make place information dependable and attributable.** Plan language preference
   and fallback, source URLs, article revision/retrieval timestamps, attribution and
   applicable reuse-license details. Use bounded requests, caching, meaningful
   application identification and error handling consistent with
   [Wikimedia API access policy](https://www.mediawiki.org/wiki/Wikimedia_APIs/Access_policy).
   Keep news/map use available during Wikipedia timeouts, missing pages or ambiguity.
   Display supplied text safely. Travel tips are a subsequent part of About this place:
   assess free, attributable travel sources such as Wikivoyage before choosing an API.
   An encyclopedia introduction does not automatically supply tourism advice, current
   opening hours, prices, accessibility details or live travel conditions.
5. **Complete current-news and History reads.** Keep the seven-day publication-time
   boundary consistent before pagination across country APIs, Gateway and frontend.
   Add deliberate archive/date-range access to preserved older observations. Keep
   search, aliases, source links, cursor continuation and unavailable-country errors
   consistent. Investigate performance with growing history, but require an explicit
   plan before introducing normalized publication fields or data migrations.
6. **Finish presentation using available data.** Improve readable sidebar/popup
   layouts, mobile behavior, keyboard focus, loading/empty/error states, geographic
   selection and update behavior without resetting the user's reading position.
   Topic/date/source filtering may consume existing agreed metadata; automatic topic
   inference is not part of this phase. Keep the single map/graph switch and approximate
   location labels. Show real relationships only when supplied; never fabricate nodes
   or connections to fill the graph. Keep existing markers anchored during pan/zoom.

### Responsibility split and deferred enrichment phase

- **Collector:** source registries, polling, provider requests and raw observations.
- **Eagle Eye:** country history/read APIs, registry place lookup, existing approved
  conservative geographic projection, archive/search behavior, and future sourced
  About this place retrieval. Do not add a new scoring/classification engine here.
- **Gateway:** public routing/composition, validation, country provenance, cursors
  and availability errors; preserve configured upstream boundaries.
- **Frontend:** map/feed/graph presentation, sidebar and place popup, attribution,
  explicit unresolved states, and accessibility. Do not infer event facts in the browser.
- **Future shared enricher:** AI-assisted fact/context extraction, news importance
  and event severity classification/scoring, automatic categorization, story/event
  grouping and relationship creation, and inferred ongoing/resolved event state.
  Agree its transport/persistence contracts and evidence policy separately after
  Eagle Eye is stable. Existing raw storage must remain independent of enrichment.

The [Italian JSON rulebook](docs/research/italy-news-event-rulebook.json) remains a
disabled, unconnected draft for that later phase. Its patterns, levels, weights,
time limits and activation require owner review; no values are approved implicitly.

The initial global panel is intended for **ten hottest stories total across all
available countries**, not a separate Top news section or ten per country. Ranking
is deferred to enrichment, so retain **In development** instead of labeling an
ordinary/latest feed as hottest. Ongoing events likewise remain **In development**
until supported status data is supplied. Official alert metadata may be preserved
and displayed as source-provided information, without inferring an active incident,
severity or affected city from a recent article or warning mention.

Dev/prod separation is a separate deferred task. When resumed, the requested
mapping is automatic dev deployment from `develop` and production from `main`.
No host environment, deployment workflow or secrets are changed by this roadmap.

### Verification and delivery

Verify a complete flow through an expanded Polish area, live feed results,
supported map markers, coverage details, graph selection and global reset.
Check mobile layout, marker anchoring, aliases, cursor continuation and unavailable
sources. Verify at least one Italian locality through collection and the UI.
For future place information, check ambiguous/localized names, page identity,
language fallback, attribution, missing content, cache behavior and Wikipedia
outages; a place-information failure must not block news browsing.
Check reports just inside and outside the seven-day publication boundary, automatic arrival
of a new report, an old report collected again, timestamp edge cases and access
to older reports through History.
Document each feature's live-data support and any remaining sample behavior.

The owner currently runs test suites; do not execute them without a new instruction.
The verification items above are acceptance criteria for future work, not permission
to run tests or implement deferred features now.

Create feature branches, perform the authorized checks for each repository, commit,
push and open PRs. The owner approves merges. Publish releases after the relevant
PRs merge, with reviewed notes describing changes and limitations. Collector and
frontend tag workflows read `docs/releases/<tag>.md` when supplied and otherwise
generate notes. Continue using the pinned shared `eagle-eye-actions` composites
and the Contabo deployment conventions.

### Operational context for resuming

- Application services share the external Docker network `backbone`. Internal
  names include `eagle-eye-pl:8080`, `eagle-eye-it:8080`,
  `eagle-eye-gateway:8080` and `eagle-eye-frontend:8080`.
- APISIX runs from host-local `/opt/eagle-eye-infra/compose.yaml`, published on
  server loopback port 9080. The owner's working local SSH forward uses port 9081.
  `/api/news` routes to Gateway and the website catch-all routes to the frontend.
  Host-local infrastructure and populated environment files stay outside Git.
- Gateway's server configuration is `/etc/eagle-eye-gateway/.env`. The shared
  deploy action can read it through host Docker when the runner lacks that mount.
  Collector server files are `/etc/eagle-eye-collector/pl.env` and `it.env`.
- The frontend's ignored development `.env` uses
  `EAGLE_EYE_GATEWAY_PROXY_TARGET=http://127.0.0.1:9081` for the working forward.
  Production browser requests use the same origin and internal service routing.
- A later smoke check returned results for Bielsko-Biała but HTTP 503 for Gdańsk
  and Wrocław through Gateway. The cause remains unconfirmed. Verify current
  behavior before diagnosing it. An earlier failure was traced by the owner to
  Bruno. These observations refer to separate checks.
- Gateway has uncommitted diagnostic logging and integration-test changes on
  `fix/gateway-upstream-diagnostics`. Inspect and preserve that working tree
  before starting new Gateway edits.

### Publication-time filtering

Current-feed searches use RSS `rssItem.pubDate` or provider `article.publishedAt`.
Supported inputs are RFC 1123 RSS dates, ISO offset timestamps and the provider's
`yyyy-MM-dd HH:mm:ss+HH:mm` form. No JVM timezone or collection-time fallback is used.
The window is inclusive from seven days ago through request time; unknown or future
publication dates are excluded. History records and original timestamps remain intact.

Mongo applies area/text predicates and the existing `collectedAt`, `id` descending
sort. Publication strings are parsed in the reactive stream **before** page offset
and limit, so old recollected reports do not consume page slots. This can scan many
observations as history grows; an indexed normalized publication field would require
a separately agreed storage change. Gateway inherits the country API filter. The
frontend independently expires visible stories every minute. History browsing remains
planned; this change adds no deletion or migration.

### Official-source research handoff (20 December 2026)

The collector's `feat/official-government-sources` branch adds verified first-party
UOKiK and IMGW feeds for Poland, plus an opt-in Italian registry for Governo Italiano
and four Protezione Civile feeds. Its `docs/research/official-government-sources.md`
records actual parser checks, sizes and timestamp formats. Primary KPRM decisions,
Sejm proceedings/API and RCB warnings are identified for deliberate adapters where
usable first-party RSS was not verified. These are source observations, not an
automatic political assessment or an active-warning inference engine. Italy requires
an operator to select its registry; existing server files are unchanged.

### Live geographic markers

`GET /api/feeds` and `/api/feeds/search` add nullable response-only `eventLocation`
with GeoNames place ID, name/country, latitude/longitude, `CITY_CENTER` precision
and evidence (`TITLE`/`DESCRIPTION`, rule ID and normalized text excerpt). The
approved policy uses existing `POSSIBLE_EVENT_LOCATION` rules only. Description
matches take priority across candidate cities; the title is a fallback. More than
one preferred candidate leaves a report unresolved, including when a second city
has no coordinates. `LOCAL_NEWS`, plain mentions and negations do not create markers.

The initial candidate set is bounded to locality IDs configured in the selected
rules file (760 in the Polish file), fetched from imported places once per page.
Aliases are normalized once per page; no full-country locality cache or external
geocoder is introduced. Missing rules, imports or valid coordinates leave locations
empty. Candidate coverage is incomplete, so a marker is possible city-level evidence,
not proof of a unique incident location. Italian rules and aliases are available
separately; Italy needs its own matching rules file and imported places configured
before it can emit city locations. Neither collection context nor publisher location
is used as event evidence. Source history, Kafka contracts and publication filtering stay intact.

Gateway forwards the field unchanged. Frontend markers remain geographically anchored,
respect reduced motion, show approximate city labels and evidence, and focus the map
without rewriting search filters. Same-city reports share a city point; clustering and
independent related-coverage locations remain future work. See
[the location contract](docs/contracts/feed-event-location.md).

### Italian location coverage

The owner requested Italian rule matching alongside the free Italy source expansion.
`docs/research/italy-event-location-rules.json` adds 15 ordered Italian rules and
1,294 sourced name forms for 159 locality IDs across all 20 first-level Italian
administrative groups. The existing matcher handles them with locale `it`; no new
recognition engine or geocoder is added. Negation/cancellation, institutional mentions,
origins and destinations stay separate from possible event venues. The approved
description-first, title-fallback and ambiguity policy remains in effect.

Names include Roma/Rome, Milano/Milan, Firenze/Florence, Bolzano/Bozen, Forlì/Forli
and apostrophe forms for L'Aquila. `Reggio` deliberately remains ambiguous between
Emilia and Calabria. Candidate districts and non-administrative quarters were excluded.
See [provenance and setup](docs/research/italian-location-rules.md). Deploy the rule
file, configure the Italy instance and import IT.txt explicitly. The read-only GeoNames
directory bind preserves the existing PL.txt path while allowing IT.txt. No host files
or populated environment files were edited here. The collector's companion branch
`feat/italian-source-expansion` contains the 31 free feeds and CAP bulletin research;
Civil Protection alert-zone identifiers remain distinct from GeoNames city IDs.

### General place lookup for map navigation

GET `/api/places` resolves country-scoped imported place names and aliases, with
optional region scope, bounded ambiguous results and nullable city coordinates.
It supports any imported place, independently of the frontend's curated list and
article event evidence. Configured locality inflections participate in lookup.
See [the public lookup contract](docs/contracts/place-lookup.md). The country API
must be deployed before the companion Gateway and frontend. Existing GeoNames
imports are required; no reimport/migration or external geocoder is introduced.

### Draft Italian news/event rulebook

[italy-news-event-rulebook.json](docs/research/italy-news-event-rulebook.json) is a
standalone, disabled draft for owner review. It defines Italian wording/regexes,
clause-scoped exclusions, required evidence and context guards, and candidate
importance, severity and event-status classifications. It covers hazards, public
services, health, transport, government/legal stages, economics and community news.
Official warning levels remain separate from observed incidents and internal severity.

The 31 candidate rules, eight context rules and 16 synthetic review examples are
policy material only: no matcher, scorer, ingestion, runtime binding or migration
is added. Unknown evidence stays unknown; grouping, weights, temporal thresholds
and activation require explicit approval. It does not replace the existing
Italian geographic matching file. Source references are recorded inside the JSON.
