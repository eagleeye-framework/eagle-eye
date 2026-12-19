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

When a keyword resolves to a locality in the configured places collection, search uses
the location rules to filter candidate feeds. Full names and aliases take priority.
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
Each description is evaluated sentence by sentence. A possible event location, explicit
local-news topic, or explicit event-location negation takes priority. An incidental
mention or absent classification allows title fallback. Feeds classified as
`POSSIBLE_EVENT_LOCATION` or `LOCAL_NEWS` are returned, with pagination applied after
matching. Update the application and mounted rules JSON together when adding result categories.
Location rules match whole names and aliases from the resolved locality. The optional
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

The next implementation task is deliberate message validation, recovery and idempotent storage.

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
