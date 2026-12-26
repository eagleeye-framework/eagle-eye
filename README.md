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
- `src/test/java/com/osint/`: unit tests mirror application packages (`api`,
  `service`, `db/repository`, `geography`, `ingestion`, `mapper`, `model`,
  `wikidata`); shared fixtures live in `support`.
- `tests-integration/java/com/osint/integration/`: integration tests, registered
  as an additional Maven test source directory. Their existing environment-based
  opt-in conditions and `./mvnw verify` execution are unchanged.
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
`bielsko biala` can resolve to `Bielsko-Biała`. Country PL/IT rulebooks are bundled
in the JAR and selected using `EAGLE_EYE_NATION_ID`; leaving
`EAGLE_EYE_LOCATION_RULES_FILE` empty uses the deployed version. Set that variable
only for an explicit JSON override. Overrides take precedence and must match the
instance country; refresh them separately or clear the setting to use bundled rules.
Compose still mounts `/opt/eagle-eye/location-rules` read-only at `/data/location-rules`
for overrides. The host directory must exist and be readable by container UID 10001;
no host files are automatically created. Parsed rules are cached; an override's
path, modification time or size change reloads it. Restart after a replacement that
preserves all three. No place-data cache or automatic import is introduced.
Pagination is applied after alias matching, retaining the existing collection-time/ID
sort and 24-hour publication window. For example, searching `Bytom` includes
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

Updated 20 December 2026. This section records the owner's agreed scope so work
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
phase focuses on Poland and starting Italian source integration.

### Current feed, automatic updates and history

- The main feed shows reports from a rolling 24-hour publication window.
- Newly available reports should appear automatically. Define the update
  mechanism and expected delivery delay during implementation. Preserve the
  user's current selection and reading position as updates arrive.
- Reports older than 24 hours belong in a dedicated **History** section, with
  geographic, topic, search and date-range filters. Aging out of the current feed
  preserves stored history and access to the original source.
- Use RSS `pubDate` or provider `article.publishedAt`, never `collectedAt`, for
  the rolling 24-hour cutoff. Exclude missing, invalid, timezone-free and future
  publication dates. Preserve original timestamp strings.
  Recollecting an old article must not by itself make that article current again.
- Apply the current/history boundary consistently in the API, Gateway, feed,
  map and graph, including pagination and transitions as reports age.

### Implementation order

1. **Agree on geographic and graph contracts.** Explain proposed matching and
   relationship rules to the owner before implementing inference. Reuse place
   aliases and existing location rules. Agree on fields for location precision,
   source evidence, publication time and reported incident time. Keep collection
   context, publisher geography and event location explicit throughout the flow.
2. **Add live geographic markers.** Resolve sufficiently supported Polish city
   locations in Eagle Eye, expose them through Gateway, and plot them in the
   frontend. Label city-center coordinates as approximate. Keep ambiguous
   locations available in the feed. Start verification with Bielsko-Biała and
   Chorzów, including inflected names and aliases.
3. **Expand Polish cities and local sources.** Add Chorzów, explicitly requested
   by the owner, and further cities with relevant source coverage. Update the
   frontend hierarchy, map centers and locality queries together. Preserve
   parent-scoped country, region and city IDs.
4. **Integrate Italian RSS sources.** Research and verify national and independent
   outlets, regional newsrooms, municipal updates and civil-protection alerts.
   Add region/city coverage in the collector and matching frontend choices. Check
   actual feed responses with the existing parser and preserve source attribution.
5. **Add politics and warnings.** Support political news, public-safety alerts,
   weather warnings and transport disruptions relevant to the selected area.
   Surface source, issue time, affected area, severity and validity period when
   supplied. Agree on categorization and handling of expired alerts with the owner.
6. **Implement real story graphs.** Connect related reports from different sources
   using agreed event, location or topic relationships. Explain each connection
   in the interface. Clicking a node should show headline, source, timestamp,
   summary when available and original article link. Synchronize the selected
   story across feed, map and graph. Preserve the underlying history observations.
7. **Improve the frontend throughout the phase.** Refine navigation, geographic
   selection, search, topic filters, loading/empty/error states, mobile layout
   and keyboard access. Keep the dark slate-blue/lavender dashboard, coral
   epicenter, light street basemap and visible provider attribution. Markers and
   connections must follow geographic coordinates during panning and zooming.
   Respect reduced motion. Include the current-feed and History views described
   above, with automatic arrival of new reports.

### Verification and delivery

Verify a complete flow through an expanded Polish area, live feed results,
supported map markers, coverage details, graph selection and global reset.
Check mobile layout, marker anchoring, aliases, cursor continuation and unavailable
sources. Verify at least one Italian locality through collection and the UI.
Check reports just inside and outside the 24-hour publication boundary, automatic arrival
of a new report, an old report collected again, timestamp edge cases and access
to older reports through History.
Document each feature's live-data support and any remaining sample behavior.

Create feature branches, run the checks required by each repository, commit,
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
The window is inclusive from 24 hours ago through request time; unknown or future
publication dates are excluded. History records and original timestamps remain intact.

Mongo applies area/text predicates and the existing `collectedAt`, `id` descending
sort. Publication strings are parsed in the reactive stream **before** page offset
and limit, so old recollected reports do not consume page slots. This can scan many
observations as history grows; an indexed normalized publication field would require
a separately agreed storage change. Gateway inherits the country API filter. The
frontend independently expires visible stories every minute. History browsing is available through `/api/feeds/history`; this change adds no deletion or migration.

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
rules file (1,757 Polish / 8,374 Italian locality IDs), fetched from imported places once per page.
Aliases are normalized once per page; no full-country locality cache or external
geocoder is introduced. Missing rules, imports or valid coordinates leave locations
empty. Candidate coverage is incomplete, so a marker is possible city-level evidence,
not proof of a unique incident location. Bundled country rules are selected automatically;
imported places with valid source coordinates remain required. Neither collection context
nor publisher location
is used as event evidence. Source history, Kafka contracts and publication filtering stay intact.

Gateway forwards the field unchanged. Frontend markers remain geographically anchored,
respect reduced motion, show approximate city labels and evidence, and focus the map
without rewriting search filters. Same-city reports share a city point; clustering and
independent related-coverage locations remain future work. See
[the location contract](docs/contracts/feed-event-location.md).

### Italian location coverage

The owner requested Italian rule matching alongside the free Italy source expansion.
`docs/research/italy-event-location-rules.json` contains 23 ordered Italian rules and
17,445 sourced name forms for 8,374 locality IDs across all 20 first-level Italian
administrative groups. The existing matcher handles them with locale `it`; no new
recognition engine or geocoder is added. Negation/cancellation, institutional mentions,
origins and destinations stay separate from possible event venues. The approved
description-first, title-fallback and ambiguity policy remains in effect.

Names include Roma/Rome, Milano/Milan, Firenze/Florence, Bolzano/Bozen, Forlì/Forli
and apostrophe forms for L'Aquila. `Reggio` deliberately remains ambiguous between
Emilia and Calabria. New candidates are GeoNames municipal seats; populated-place districts and
non-administrative quarters remain excluded from automatic expansion.
See [provenance and setup](docs/research/italian-location-rules.md). Deploy the
application, clear stale overrides or refresh them, and import IT.txt explicitly.
The read-only GeoNames directory bind preserves the existing PL.txt path while allowing
IT.txt. No host files or populated environment files were edited here. The collector's
companion expansion contains 49 Italian RSS feeds and CAP bulletin research.
Civil Protection alert-zone identifiers remain distinct from GeoNames city IDs.

### General place lookup for map navigation

GET `/api/places` resolves country-scoped imported place names and aliases, with
optional region scope, bounded ambiguous results and nullable city coordinates.
It supports any imported place, independently of the frontend's curated list and
article event evidence. Configured locality inflections participate in lookup.
See [the public lookup contract](docs/contracts/place-lookup.md). The country API
must be deployed before the companion Gateway and frontend. Existing GeoNames
imports are required; no reimport/migration or external geocoder is introduced.

### Latest/history and place information contracts

`FeedController` implements `FeedTimelineApi`: `/api/feeds/latest` defaults to ten
items and `/api/feeds/history` to twenty. Both return `PublishedFeed` items containing
the existing observation projection and normalized `publishedAt`. Latest covers
`[asOf - 24 hours, asOf]`; History is strictly older than that cutoff, without a
30-day limit. This chronological Latest view is temporary; importance ranking
belongs to the future enricher. Missing/invalid publication dates are excluded.

Shared repository code handles publication parsing, timeline sorting and pagination.
Shared service code preserves locality-rule matching for current and archived searches.
The history keyword path stays in the archive. Controller validation and mapping are
also shared. Existing `/api/feeds` and `/api/feeds/search` retain collection ordering;
the owner's requested current window is 24 hours. Original source values stay intact.

The companion Gateway merges country pages and retains normalized timestamps. The
frontend opens History in a modal window with country/place scope, local keyword
search, paging and original coverage. Ongoing events has a separate development
modal. Deploy country services, then Gateway, then frontend; APISIX routes remain
host-managed. See [the timeline contract](docs/contracts/feed-timeline.md).

Timeline sorting buffers matching observations in memory. An indexed publication
field and snapshot pagination remain future work; no migration is introduced here.
`GET /api/places/{placeId}/about?nationId=it` returns verified Wikipedia article text
with source attribution. The future enricher remains separate work.


### Timeline geographic markers

Latest and History now call the existing page-level event-location enrichment before
wrapping observations with normalized publication time. This fixes missing map markers
in the global Top news view while preserving order, dates and ambiguous reports.
The frontend shows identified city/country names and source attribution. Reports
without a supported city show country coverage; no topic or event coordinates are
inferred from collection context. Deploy country services before the companion frontend.
Country GeoNames imports are required; PL/IT use bundled rules unless explicitly overridden.
No rule changes, new geocoder or ongoing-event classification is added.

### Locality coverage and import diagnostics (24 December 2026)

Polish rules now retain 1,757 locality IDs and 6,642 supplemental forms, including
municipal seats that require no extra inflection. Italian rules retain 8,374
GeoNames municipal-seat records and 17,445 name forms, including Amatrice, Norcia,
Positano and Riomaggiore. These are source snapshot records, not an assertion that
all are current independent municipalities or that every alias/village is covered.
The existing matcher now also handles subject-before-verb and time-adverb wording,
with negation, unconfirmed reports and risk-only Italian wording kept separate.
No severity, active-event status, demonym inference or geocoder was added.

GET `/internal/geonames/coverage` reports the loaded rule source (`bundled` or
`override`), configured/imported city counts, missing imports and invalid coordinates,
with at most 20 sample IDs per problem. It reads only and stays internal; it does
not create coordinates, import files at startup or rewrite history. See
[refresh commands and deployment checklist](docs/research/locality-coverage-operations.md).
The wider candidate set is still fetched from Mongo once per nonempty response page;
no benchmark or test suite was run for this expansion. Performance under concurrent
traffic remains an operator validation item.

### Wikipedia place information

`eagle-eye.wikipedia` binds one instance-specific Action API `endpoint`,
a country-based default language, User-Agent and timeout. The endpoint defaults
to the configured language edition. Use `prop.endpoint()` in the client.
Optional settings are `EAGLE_EYE_WIKIPEDIA_ENDPOINT`,
`EAGLE_EYE_WIKIPEDIA_DEFAULT_LANGUAGE`, `EAGLE_EYE_WIKIPEDIA_USER_AGENT` and
`EAGLE_EYE_WIKIPEDIA_TIMEOUT`. Full article responses use a bounded 2MB buffer,
overridable with `EAGLE_EYE_WIKIPEDIA_MAX_IN_MEMORY_SIZE`. Wikimedia's free public API needs no API key.

`WikipediaClient` implements search and article-text retrieval methods.
The Boot-managed WebClient starter supplies the injected `WebClient.Builder`
in web and non-web application contexts.
`WikipediaResponse` maps `formatversion=2` search hits, page lists, URLs, revision
IDs, extracts, page properties, coordinates, licence metadata and API errors.
The About endpoint resolves the selected GeoNames ID in the country registry,
searches that instance's configured Wikipedia edition, and returns full extracted article text
only when the linked Wikidata entity has a matching GeoNames claim. Disambiguation
pages, deprecated claims and results about other places are excluded. It supports
countries, regions and cities; it never accepts merely finding another local ID.

Example (through the Gateway):

```bash
curl 'http://127.0.0.1:9080/api/places/3177438/about?nationId=it'
```

The optional `language` must match the instance's configured edition. Invalid
parameters return 400, an unknown place or missing verified description returns 404,
and provider failures return 502 from Eagle Eye (the Gateway reports upstream
unavailability). Blocking registry/provider work runs on a bounded-elastic worker,
not the WebFlux event loop. The Description section includes the verified article text, including any history
or culture contained in that article. Separate curated sections and travel hints
are not generated.

Request defaults live in `application.yml` under `common-parameters`,
`search-parameters` and `introduction-parameters`, bound by `WikipediaProperties`.
These configure the JSON version, namespace, extracts and source metadata.
The existing `introduction-parameters` key now requests full plain-text article
content: `exintro` is omitted and section headings use plain formatting.
TextExtracts omits some page elements, including inline images.
The client combines common and operation parameters, supplying `srsearch`
for the place name or `pageids` for the selected article at request time.
See [Search](https://www.mediawiki.org/wiki/API:Search),
[TextExtracts](https://www.mediawiki.org/wiki/Extension:TextExtracts) and
[Siteinfo](https://www.mediawiki.org/wiki/API:Siteinfo).

`WikipediaPlaceMapper` provides declarative projections for the About window:

- `toSource(page, language, rights, retrievedAt)` maps article attribution,
  revision, URL, licence metadata and retrieval time.
- `toDescription(page, sourceIds)` maps the complete selected extract into a
  DESCRIPTION section titled Description.
- `toInformation(place, language, sections, sources)` maps the resolved GeoNames
  identity and the caller's content lists into the frontend response.

The service owns article selection, validation, API errors, empty-content handling
and section/source list assembly. HISTORY, CULTURE and TRAVEL_TIPS use the existing
section structure when the service supplies those sections.
See the [response example](docs/examples/place-information.json), whose angle-bracket
values are placeholders. The frontend can render the section list and resolve
attribution links using each section's `sourceIds` and the response's `sources`.

### Wikidata verification groundwork

`WikidataClient.getEntity(entityId)` retrieves claims for a Wikipedia
`pageprops.wikibase_item` Q identifier. `eagle-eye.wikidata` in `application.yml`
configures one endpoint, User-Agent, timeout, request parameters and the GeoNames
property identifier `P1566`. Environment and Compose settings support instance
configuration. The User-Agent inherits the Wikipedia setting by default.

`WikidataResponse` maps `entities`, property-grouped claim lists, statement ranks,
snak types, typed data values and API errors. Heterogeneous data values use
`JsonNode` so object-valued claims can coexist with GeoNames ID strings. Missing
entity markers are preserved as returned. Missing claims and unavailable values
remain for the service to interpret.

The concrete Spring client builds its WebClient from the Boot-configured builder.
It accepts canonical positive Q identifiers, sends the configured User-Agent,
applies the configured timeout and limits response buffering using
`max-in-memory-size` (default 2MB). HTTP failures, API error bodies, empty bodies
and responses lacking the requested entity propagate as errors. Missing-entity
markers remain in the returned DTO for the service to interpret.

The configuration requests `wbgetentities` with `props=claims`; the client supplies
`ids=<Q identifier>` at request time. `PlaceService` receives the client through
constructor injection. The service owns
claim/rank selection and comparison with `Place.geoId()`.
The service verifies a normal or preferred GeoNames claim before mapping the description. See
[Wikibase API](https://www.mediawiki.org/wiki/Wikibase/API) and
[Wikidata JSON format](https://www.wikidata.org/wiki/Wikidata:Data_formats).


About requests have an overall `eagle-eye.place-information.timeout` deadline of
55 seconds, configured with `EAGLE_EYE_PLACE_INFORMATION_TIMEOUT` in each country
env file and forwarded by Compose. The controller cancels the worker subscription
on expiry and returns 504. Individual Wikipedia/Wikidata timeouts remain 5 seconds.
The companion Gateway allows 60 seconds for About only, and the frontend and its
Nginx proxy allow 65 seconds. News timeouts are unchanged.


### Wikipedia image metadata groundwork

The existing article request includes `pageimages`, requesting a free-image
thumbnail (up to 960 pixels wide) and its filename. `WikipediaResponse.Page`
maps optional `thumbnail` URL/dimensions and `pageimage`; places without an image
leave those fields absent.

`eagle-eye.wikipedia.image-info-endpoint` defaults to
`https://commons.wikimedia.org/w/api.php` and binds to `imageInfoEndpoint()`.
Override it with `EAGLE_EYE_WIKIPEDIA_IMAGE_INFO_ENDPOINT` in the country env file;
Compose forwards the setting. The `image-info-parameters` map configures
`imageinfo` URL, dimensions, MIME type and extended metadata, including artist,
credit, attribution and licence information. `WikipediaClient.imageInfo(fileName)` combines the common
parameters with these settings, encodes the supplied bare filename as
`titles=File:<pageimage>`, and applies the configured User-Agent, response buffer
and timeout. HTTP and decoding failures propagate; API error fields remain in
the response for the caller to handle.
`WikipediaResponse` also maps file responses and raw extended-metadata values,
which may contain HTML.

PlaceInformation exposes an optional `image` record with a thumbnail URL, filename,
plain-text alternative description, dimensions, file source URL, artist, credit,
attribution and image licence. `WikipediaPlaceMapper.toImage(...)` projects these
fields from the thumbnail, file information and caller-prepared plain-text credits.
The five-argument `toInformation(..., image)` includes it in the API response; the
existing four-argument overload supplies a null image.

PlaceService retrieves Commons metadata for the verified article's image filename,
converts credit markup to plain text, and supplies the mapped image in its response.
Missing images, missing metadata or image-provider failures leave the description
available without an image. Files absent from Commons and explicitly local files
are omitted. The frontend renders the optional image and attribution
in the About window and hides broken images. The image's
metadata remains separate from the article's source/licence information.
