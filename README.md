# Eagle Eye

A Java service for a live feed of public reports at city, regional, and country levels.

Eagle Eye is the ingestion service for Milestone 1 of a regional OSINT platform.
It will collect public reports about events in a configured region from official
institutions, unofficial publishers, and social platforms. This repository
contains the framework, provider models, a manually invoked AllNewsAPI HTTP path,
and a Mongo history model/repository. The owner implements ingestion orchestration
and core logic.

## Scaffold contents

- One Spring Boot application, `com.osint.EagleEyeApplication`, with Maven
  coordinates `com.osint:eagle-eye` and application name `eagle-eye`.
- `pom.xml`, Maven Wrapper scripts/properties, `.gitignore`, and `AGENTS.md`.
- `EagleEyeProperties`, bound to the `eagle-eye` configuration prefix.
- `com.osint.source`: `SourceMetadata`, `PublisherClassification`
  (`OFFICIAL`, `UNOFFICIAL`), `SourceChannel` (`API`, `RSS`, `SOCIAL`), and
  `DeliveryMode` (`POLL`, `WEBHOOK`, `STREAM`), `GeographicScope`
  (`CITY`, `REGION`, `NATION`, `GLOBAL`), and `GeographicCoverage`.
- `com.osint.ingestion.FeedListener`: configured AllNewsAPI GET /search calls.
- `com.osint.db.model.FeedHistoryEntry` and `FeedHistoryRepository`: Mongo article
  history records and a reactive repository; explicit listener requests save each fetched page.
- `com.osint.model.SourceDefinition`: one stored-history item for an Eagle Eye
  response, returned by the city-history endpoint.
- `com.osint.mapper.FeedMapper`: a MapStruct Spring component mapping individual
  listener articles to Mongo observations and stored observations to response DTOs.
- `com.osint.model.FeedSearchRequest` and `RequestedArea`: Eagle Eye search context,
  kept separate from AllNewsAPI's supported query parameters and publisher geography.
- Spring for Apache Kafka via Boot's Kafka starter, with no producer, consumer,
  listener, or topic provisioning implemented.
- Jackson 3 via `spring-boot-starter-jackson`, using Boot's auto-configured
  `JsonMapper` and native record support. No custom serializers or parsing logic.
- Spring WebClient via Boot-managed `spring-boot-starter-webclient`, with Reactor
  Netty for outbound HTTP. Inject Boot's auto-configured `WebClient.Builder` and
  build the client where needed; Boot does not provide a `WebClient` instance bean.
  The separate WebFlux starter enables the city-history HTTP endpoint.
- AllNewsAPI response records generated from its AsyncAPI component schemas during
  Maven's `generate-sources` phase, in package `com.osint.model`.
- Lombok builders on `SourceMetadata`, `SourceDefinition`, `GeographicCoverage`, `AllNewsApiSearchRequest`,
  and `FeedHistoryEntry`
  for named construction.
  Records retain their canonical constructors and immutable components. Lombok
  is a compile-time dependency and annotation processor, excluded from the
  executable application jar.

Publisher classification describes who publishes; channel describes the medium.
A municipality's social account is `OFFICIAL` and `SOCIAL`. Classification does
not establish whether an individual claim is verified.

Each source can declare geographic coverage for future feed grouping. Area IDs
are stable application-defined keys. A city feed carries city, region, and nation
IDs; a regional feed carries region and nation IDs; a national feed carries its
nation ID. Global coverage has no area IDs. Coverage can be null while unassigned;
no area is inferred automatically. These are metadata contracts, without validation
logic in this scaffold.

For example, the coverage portion of a city source's external configuration is:

```yaml
coverage:
  scope: CITY
  nation-id: pl
  region-id: malopolskie
  city-id: krakow
```

This permits future grouping by nation ID, by the nation/region pair, or by the
nation/region/city triple. `REGION` represents regional coverage and `NATION`
represents national coverage. Coverage describes the source feed; individual
report locations, grouping operations, and rules for including broad sources in
local feeds remain planned work. This geographic scope does not control access.

Provider articles retain their original title, content, publication string,
publisher attribution, link, and other fields. History entries wrap that complete
article with a separate collection time and Mongo ID. No event location, source
verification, normalization, or missing publication time is inferred.

## Selected versions

Release information checked on 2026-12-12:

| Component | Selected version | Verification |
| --- | --- | --- |
| Spring Boot | 4.2.0 | [Release announcement](https://spring.io/blog/2026/11/19/spring-boot-4-2-0-available-now/), [Maven Central parent](https://central.sonatype.com/artifact/org.springframework.boot/spring-boot-starter-parent) |
| JDK | 27, selected patch 27.0.1.1 | [Current Java downloads](https://www.oracle.com/java/technologies/downloads/), [patch release notes](https://www.oracle.com/java/technologies/javase/27-0-1-1-relnotes.html) |
| Maven | 3.9.16 | [Maintained release lines](https://maven.apache.org/docs/history), [release notes](https://maven.apache.org/docs/3.9.16/release-notes.html); IDE compatibility constraint below |
| Maven Wrapper tooling | 3.3.4, `only-script` | [Current stable release](https://maven.apache.org/tools/wrapper/download.cgi), [Maven Central plugin](https://central.sonatype.com/artifact/org.apache.maven.plugins/maven-wrapper-plugin/3.3.4) |
| Jackson | 3.1.8, Boot-managed | [Managed dependency coordinates](https://docs.spring.io/spring-boot/appendix/dependency-versions/coordinates.html), [JSON integration](https://docs.spring.io/spring-boot/reference/features/json.html) |
| Lombok | 1.18.48, Boot-managed | [Managed dependency coordinates](https://docs.spring.io/spring-boot/appendix/dependency-versions/coordinates.html), [JDK 27 support](https://projectlombok.org/changelog), [Maven Central](https://central.sonatype.com/artifact/org.projectlombok/lombok/1.18.48) |
| MapStruct | 1.6.3 | [Latest stable release](https://mapstruct.org/documentation/reference-guide/), [Maven Central](https://central.sonatype.com/artifact/org.mapstruct/mapstruct/1.6.3); 1.7 beta excluded |
| Lombok–MapStruct binding | 0.2.0, annotation processor only | [Compatibility/setup](https://mapstruct.org/documentation/stable/reference/html/#_lombok), [Maven Central](https://central.sonatype.com/artifact/org.projectlombok/lombok-mapstruct-binding) |
| Spring Data MongoDB / MongoDB Java driver | 5.2.0 / 5.13.0, Boot-managed | [Boot Mongo support](https://docs.spring.io/spring-boot/reference/data/nosql.html), [managed coordinates](https://docs.spring.io/spring-boot/appendix/dependency-versions/coordinates.html) |
| Modelina | 5.10.1 | [Official stable release](https://github.com/asyncapi/modelina/releases/tag/v5.10.1), [npm package](https://www.npmjs.com/package/%40asyncapi/modelina) |
| YAML parser for generation | 2.9.1 | [Official release](https://github.com/eemeli/yaml/releases/tag/v2.9.1) |
| Node / npm for generation only | 26.15.0 / 12.2.3 | [Node distribution index](https://nodejs.org/dist/index.json), [npm release](https://github.com/npm/cli/releases/tag/v12.2.3); Node 27 is Alpha and excluded |
| Frontend Maven Plugin | 2.0.2 | [Maven Central](https://central.sonatype.com/artifact/com.github.eirslett/frontend-maven-plugin/2.0.2), [release tag](https://github.com/eirslett/frontend-maven-plugin/releases/tag/frontend-plugins-2.0.2) |
| Build Helper Maven Plugin | 3.6.2, Boot-managed | [Official plugin documentation](https://www.mojohaus.org/build-helper-maven-plugin/), [Maven Central](https://central.sonatype.com/artifact/org.codehaus.mojo/build-helper-maven-plugin/3.6.2) |
| Container build / runtime | Temurin `27.0.1.1_4-jdk-resolute` / `27.0.1.1_4-jre-resolute` | [Official image tags](https://github.com/docker-library/official-images/blob/master/library/eclipse-temurin) |
| Bundled Kafka broker | 4.4.0 | [Official release and Docker image](https://kafka.apache.org/downloads/), [single-node example](https://github.com/apache/kafka/blob/4.4.0/docker/examples/docker-compose-files/single-node/plaintext/docker-compose.yml) |
| Local MongoDB server | 9.0.9, `mongo:9.0.9-resolute` | [Official image tags](https://github.com/docker-library/official-images/blob/master/library/mongo), [Java driver 5.13 compatibility](https://www.mongodb.com/docs/drivers/compatibility/?driver-language=java&java-driver-framework=java-sync) |

[Boot 4.2.0 supports Java through 27 and Maven 3.6.3 or later](https://docs.spring.io/spring-boot/system-requirements.html).
[Maven 3.9 requires Java 8 or later](https://maven.apache.org/download.cgi).
Maven 3.10.3 is the newest stable release, but the installed IntelliJ IDEA 2026.3
Maven importer fails to sync it with `NoClassDefFoundError:
org/apache/maven/project/ProjectUtils` in `Maven3ServerEmbedder`. Local jar
inspection found that class in Maven 3.9's `maven-compat` and absent from the
Maven 3.10.3 distribution. [Maven 3.9.16 retains this compatibility class](https://github.com/apache/maven/blob/maven-3.9.16/maven-compat/src/main/java/org/apache/maven/project/ProjectUtils.java).
The wrapper therefore uses the latest maintained
3.9 release, 3.9.16, as an IDE compatibility constraint. Revisit this pin when
the IDE importer supports Maven 3.10. Maven 4 remains a prerelease and is
excluded. Boot manages Spring for Apache Kafka, Jackson, Spring WebClient,
Reactor Netty, Lombok, the test starter, and the existing build plugins, including
Build Helper. Frontend Maven Plugin is pinned separately; Modelina, YAML, Node,
and npm are build-only tools, with npm dependencies locked in package-lock.json.
There are no unmanaged direct application dependencies. The Java compiler release and Maven distribution
version are pinned. The compiler explicitly registers Lombok for annotation
processing, as required on JDK 23 and later by
[Lombok's Maven setup](https://projectlombok.org/setup/maven).

The host shell uses JDK 25 and cannot resolve Maven Central, so a native host build
remains unverified. The Docker build successfully downloaded pinned Maven 3.9.16
and ran `./mvnw -B -ntp verify` on Temurin JDK 27.0.1.1. The resulting container
reached `Started EagleEyeApplication` with the default profile, an empty source
registry, no credentials, and no Kafka broker. Those earlier checks predate the
generated-model regression tests and do not verify the current in-progress client code.
POM XML, YAML, wrapper shell syntax, AsyncAPI/sample validation, and whitespace
checks also passed.

## Configuration

Defaults are in `src/main/resources/application.yml`; no local profile is needed.

| Key | Environment variable | Default / purpose |
| --- | --- | --- |
| `spring.application.name` | Standard Boot overrides | `eagle-eye` |
| `spring.main.keep-alive` | Standard Boot overrides | `true`; keeps the application running without a web server or background ingestion jobs |
| `spring.kafka.bootstrap-servers` | `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` |
| `spring.kafka.admin.auto-create` | Standard Boot overrides | `false`; no startup topic provisioning |
| `eagle-eye.raw-item-topic` | `EAGLE_EYE_RAW_ITEM_TOPIC` | `eagle-eye.raw-items`; bound for future publishing |
| `eagle-eye.sources` | Standard Boot external configuration | Empty list; bound source metadata only |
| `eagle-eye.allnewsapi.base-url` | `ALLNEWS_API_BASE_URL` | `https://api.allnewsapi.com` |
| `eagle-eye.allnewsapi.api-key` | `ALLNEWS_API_KEY` | Empty; required only when requesting articles |
| `spring.mongodb.uri` | `MONGODB_URI` | `mongodb://localhost:27017/eagle_eye` |

Source entries bind `source-id`, `display-name`, `endpoint`,
`publisher-classification`, `channel`, `delivery-mode`, and optional `coverage`
(`scope`, `nation-id`, `region-id`, `city-id`). The registry is empty
by default, and adding metadata currently triggers no acquisition. When needed,
supply configuration through Spring Boot's external configuration mechanisms.
Do not put credentials in the registry or repository. Source coverage binds
metadata only; geographic filtering settings will accompany their implementation.

With no publisher implementation, listeners, or topic definitions, default startup
requires no credentials, enabled sources, or running Kafka broker. The bootstrap
address is configuration for future transport use. No HTTP server or public
endpoint is included.

## Build and startup

Install JDK 27 (selected patch 27.0.1.1) and set `JAVA_HOME` to its installation
directory. Ensure `PATH` uses that JDK's `bin` directory. When importing into an
IDE, select JDK 27 for both the project SDK and Maven runner. Local IDE metadata
is ignored. The wrapper downloads pinned Maven 3.9.16 on its first run; dependency
downloads require access to Maven Central.

```bash
java -version
./mvnw --version
./mvnw verify
./mvnw spring-boot:run
```

Alternatively, after `verify`:

```bash
java -jar target/eagle-eye-0.1.0.jar
```

Use `mvnw.cmd` on Windows. For a smoke check, leave all environment overrides
unset, keep Kafka stopped, and look for `Started EagleEyeApplication` with no
startup error. Stop the application afterward with Ctrl+C. There is no HTTP
health endpoint to call. No tests are added merely to restate the boilerplate types.

To regenerate the wrapper using its pinned tooling:

```bash
./mvnw org.apache.maven.plugins:maven-wrapper-plugin:3.3.4:wrapper -Dmaven=3.9.16 -Dtype=only-script
```

If IntelliJ reports `org/apache/maven/project/ProjectUtils` during sync, open
Settings → Build, Execution, Deployment → Build Tools → Maven, select **Use Maven
wrapper** for the Maven home path, then reload all Maven projects. Check that the
resolved Maven version is 3.9.16, rather than a manually selected 3.10 installation.
The project SDK, Maven importer JDK, and Maven runner JRE must use JDK 27 for the
selected Java release; the local JDK 25 cannot compile Java release 27.

## AllNewsAPI connection and Mongo history

Put `ALLNEWS_API_KEY` in the ignored `.env`, using an unquoted value. Spring loads
the working directory's `.env` through an optional properties-file import; exported
environment variables override the file. Compose explicitly forwards the key to
the application. `.env.example` contains only a blank template. The configured
key takes precedence over any `apiKey` in the request object.

FeedListener builds `https://api.allnewsapi.com/search` with the request record's
non-null query parameters. URI template expansion encodes reserved characters in
keys and query expressions. For the supplied example, pass a request with
`q=technology`, `lang=en`, `country=us`, and `max=10`; those filters are not global
client defaults. No credentials or news requests are needed at startup. Do not log
the expanded URI, because the provider authenticates through a query parameter.

AllNewsAPI has no `city` parameter. Eagle Eye's own request carries a selected area
and a separate search expression. For example, a future Eagle Eye endpoint could accept:

```json
{
  "requestedArea": {
    "scope": "CITY",
    "nationId": "pl",
    "regionId": "slaskie",
    "cityId": "katowice"
  },
  "query": "Katowice"
}
```

This is the `FeedSearchRequest` shape; no endpoint is implemented. Place IDs are
application keys, scoped by their parent areas. REGION requires nation and region;
NATION requires nation; GLOBAL has no area IDs. Resolving/validating these IDs and
selecting search aliases remain caller responsibilities. Do not use a raw place
name alone as a globally unique ID.

`feedMapper.toAllNewsApiRequest(request)` creates provider parameters
`q=Katowice&attributes=title,description,content`. It does not send `city`, internal
IDs, or `requestedArea`, and does not infer publisher-country or region filters
from the selected area. The existing provider DTO can still be constructed directly
for advanced provider filters. The listener accepts FeedSearchRequest, or a provider DTO plus RequestedArea for advanced filters.
The requested area is stored alongside each article as search context: collecting
an article during a Katowice search does not establish that its event happened there.
Publisher geography and optional AI place mentions remain upstream metadata;
event location/relevance resolution is separate, unimplemented work.

`FeedHistoryEntry` in `com.osint.db.model` stores one article observation in
`feed_history`: its Mongo `id`, `requestedArea`, `collectedAt` Instant, `channel`, independent
`publisherClassification`, and the complete generated article record, including
the original publisher and unknown provider fields. Classification can remain
null when undetermined; AllNewsAPI's aggregator role does not classify the
original article publisher or establish claim verification.
Insert a new record with null ID to retain another observation of the same URL;
this is not an immutable audit log and saving an existing ID can update it.
`FeedHistoryRepository` is reactive and queries the stored requested-area IDs.
City queries include nation, region, and city; regional queries include nation
and region; national queries include nation. These group collection contexts,
without asserting event relevance. The city API applies bounded, newest-first pagination. Earlier flat geography
fields are not migrated automatically; existing records without requestedArea
read it as null and will not match a selected-area query. Backfill would require
knowing the original search context.

`com.osint.model.SourceDefinition` is the response DTO for one stored observation:
`id`, `requestedArea`, `collectedAt`, `channel`, `publisherClassification`, and `article`. The city endpoint returns a JSON array of these items. Project retrieved records
with the injected `FeedMapper` using `feedMapper.toResponse(entry)` or a reactive
`.map(feedMapper::toResponse)`;
this copies stored values without inferring classification, claim status, or event
location. It has no Mongo annotations or source-configuration fields. No endpoint
is added by the DTO itself; FeedController exposes the city lookup.

Inject `com.osint.mapper.FeedMapper` into the service that orchestrates ingestion.
For a provider response page, call the batch mapper, or map an individual article with
`feedMapper.toHistory(article, collectedAt, channel, publisherClassification, request.requestedArea())`.
Supply a collection `Instant` and independent metadata; leave undetermined values
null. The mapper leaves the Mongo ID null for a new observation and retains the
complete article, including unknown fields, truncated content, and original
publication strings. AllNewsAPI's country/region are publisher geography and are
never copied into requestedArea. Search keywords or filters alone do not establish
an event location. The response exposes requestedArea under that explicit name,
alongside the stored article and independent labels. No event location is inferred.

MapStruct generates the Spring implementation during Maven compilation under
`target/generated-sources/annotations`; run `./mvnw compile` or `./mvnw verify`
and reload Maven in the IDE. Maven configures both MapStruct and the Lombok binding
processor. Generated code is ignored by Git. Unmapped target fields fail the build.
Mapping performs no HTTP requests or repository saves; FeedListener composes mapping
and FeedService.storeFeed to persist each explicitly requested page. The mapper tests cover Spring injection, all ten sample
articles, unknown fields, independent labels, search-context round trips, and
provider requests without unsupported city/internal area parameters.

The former configured-source `SourceDefinition` is now `SourceMetadata` in
`com.osint.source`. Its seven metadata fields and the `eagle-eye.sources` YAML
shape are unchanged. Coverage belongs to configuration metadata and is not added
to the stored-article response. Existing history records without the new labels
read them as null; the schema change does not backfill classifications.

For the requested-area change, JDK 27.0.1.1 compiled all production and test Java
sources with MapStruct 1.6.3, Lombok 1.18.48, and binding 0.2.0. Eight unit regression
methods passed through a direct runner, including Spring mapper discovery, request
encoding, and source configuration binding. Spring Data also parsed all nested
requested-area query paths successfully. Full `./mvnw verify` is currently blocked
by missing frontend-plugin dependencies and the read-only local Maven cache;
the first missing artifact is `com.github.eirslett:frontend-plugin-core:2.0.2`.
The listener now persists each fetched page through FeedService; startup makes no requests.
Earlier real-Mongo validation predates requestedArea. The updated integration test,
including same-city-ID isolation across nations, was compiled but not rerun because
Docker access is unavailable in this session. No authenticated upstream call was made.

The listener saves on explicit subscription to feedsUpdate. It retries once, with
jittered exponential backoff between 60 and 100 seconds, for HTTP 408, 500, 502,
503, and 504 or network I/O failures. TLS failures, authentication errors, HTTP
429 (rate limits), other HTTP errors, and malformed responses fail immediately.
Exhaustion returns the original failure. Persistence is downstream of retries,
so a database error never refetches the page or replays writes. This backoff is
separate from the opt-in collection schedule described below. No deduplication, expiry, or automatic indexes
are added. The general Compose stack supplies MongoDB at `mongo:27017`; otherwise
set `MONGODB_URI` to a reachable server. From a container, localhost addresses that
container, not the host.

Run the optional real-Mongo repository check against a dedicated test database:

```bash
EAGLE_EYE_TEST_MONGODB_URI=mongodb://localhost:27017/eagle_eye_test ./mvnw -Dtest=FeedHistoryRepositoryIntegrationTest test
```

It checks mapper output, distinct history IDs, city lookup, and full article round trips, then deletes
its own records. Without that variable the integration test is skipped. Unit tests
check URI encoding, configured credentials, omitted parameters, and missing-key behavior
without contacting AllNewsAPI.

Validation on 2026-12-12 passed Maven `verify` on JDK 27.0.1.1, four unit checks,
the separately enabled repository test against a disposable MongoDB 8.0.17 server,
and both Compose configuration checks. Default startup reached
`Started EagleEyeApplication` without an API key, broker, or Mongo server; the
Mongo driver reported the unavailable default localhost connection, as expected.
No authenticated AllNewsAPI call was made. Test containers were stopped and removed.

## Generated AllNewsAPI response models

Run `./mvnw generate-sources`, or any later lifecycle phase such as `compile` or
`verify`. Maven installs pinned Node/npm in `target/model-generation/`, runs
`npm ci` using the committed lockfile, and invokes Modelina. A separate system
Node installation is not needed. First use requires access to Maven Central,
nodejs.org, and the npm registry. Node is used only while building; the application
runtime remains Java.
On Linux, Node 26 requires `libatomic.so.1` (the `libatomic1` package on Debian/
Ubuntu). The Docker build stage installs it; it is not added to the runtime image.

Generation reads the response component and its references directly from
`docs/allnewsapi-news-search-response.asyncapi.yaml`. It produces five records
under `target/generated-sources/allnewsapi/com/osint/model`, including:

```java

```

Build Helper registers that directory with Maven for compilation and IDE import.
After generation, reload the Maven project in the IDE. `clean` removes generated
sources; the next lifecycle build regenerates them. Edit the contract, not the
generated files. Generated Java and `tools/model-generation/node_modules/` are
ignored by Git. Both the Docker build and local Maven builds use this workflow.

Models keep provider timestamp and URL values as strings. Jackson annotations
preserve wire names such as `ai_sentiment` while Java accessors use `aiSentiment()`;
unknown provider fields are retained in each record's `additionalProperties()` map.
The generation preset adds annotations, not custom runtime JSON adapters. The
regression tests check the supplied ten-article response, snake_case fields,
nullable pagination, and unknown fields with Jackson 3. No HTTP or Kafka code is
generated, and no broker configuration is added to the AllNewsAPI contract.

`com.osint.model.AllNewsApiSearchRequest` is a hand-maintained record
in `src/main/java`, alongside the generated response types in the same Java
package. Its Lombok builder covers all 18 documented search parameters. Optional
values stay null so the future HTTP client can omit them and use provider defaults;
boxed `Boolean`/`Integer` distinguish omission from explicit values. Date-only and
date-time inputs, comma-separated filters, and query expressions remain strings.
Wire names such as `apikey`, `sortby`, and `ai_entity_name` have Jackson property
annotations. Supply the API key externally; record and builder diagnostics redact
it. This DTO does not encode a URL or issue requests, and JSON annotations alone
do not bind query parameters in WebClient. The caller must request `format=json`
or omit it when decoding into the generated JSON response model.

Generation validation on 2026-12-12 used JDK 27.0.1.1 and the pinned Maven Wrapper
in Docker. A temporary copy excluding only the unfinished `FeedListener` passed
`./mvnw verify` with both JSON regression tests and default startup without a broker.
That earlier draft has since been completed by the owner; current validation is
described with the AllNewsAPI and Mongo changes. Validation containers were stopped
and removed.

## Container deployment

The committed `compose.eagle-eye.yaml` deploys Eagle Eye alone on the shared
external Docker network `backbone`. Create that network once if it does not exist:

```bash
docker network create backbone
```

Copy `.env.example` to the ignored `.env` on each host and configure `MONGODB_URI`
for a MongoDB server reachable from backbone. The template's `mongo:27017` address
matches the local general stack; external deployments must supply their own URI.
The Dockerfile builds through the Maven Wrapper on the selected JDK and runs on
its matching JRE. Deploy with Docker Compose 2.20 or newer:

```bash
docker compose --env-file .env -f compose.eagle-eye.yaml config --quiet
docker compose --env-file .env -f compose.eagle-eye.yaml up -d --build
```

For a published image, set EAGLE_EYE_IMAGE to its versioned tag or digest, pull it,
and use `up -d --no-build` with the same file flag. Supply `.env` outside Git.

The general `compose.yaml` is host-local and ignored by Git; it is not included in
fresh clones. On this host it includes the application manifest, persistent MongoDB,
and Apache APISIX on backbone. APISIX runtime settings and routes are embedded
in that same Compose file through inline configs; no separate gateway files are needed. Validate this optional local stack with
`docker compose --env-file .env config --quiet` before starting it.

Local APISIX uses pinned `apache/apisix:3.21.0-debian`, verified against the
[official image tags](https://hub.docker.com/r/apache/apisix/tags) and
[release downloads](https://apisix.apache.org/downloads/). It runs in
[file-driven standalone mode](https://apisix.apache.org/docs/apisix/deployment-modes/)
without etcd or an Admin API, and publishes HTTP port 9080. The local GET /api/feeds
route forwards query parameters unchanged to eagle-eye:8080. Other paths and
methods remain unrouted. Edit configs.apisix-routes.content in the local compose.yaml
when adding routes, preserving the required `#END` marker.

The local MongoDB service has a persistent mongo-data volume and ping health check,
with no published database port or configured authentication. Data survives `down`;
`down -v` deletes it. The external backbone network is not managed by Compose.
Kafka's service, volume, and application forwarding are commented out for now;
KAFKA_CLUSTER_ID is unused until Kafka is enabled.

Both manifests passed Compose configuration validation. Rendered checks cover
network membership, local APISIX mounts/port, MongoDB persistence, and disabled
Kafka. Container startup remains unverified because Docker daemon access is denied.

## Planned data flow and first implementation step

The selected first news provider is AllNewsAPI, with worldwide acquisition coverage.
[allnewsapi-news-search-response.asyncapi.yaml](docs/allnewsapi-news-search-response.asyncapi.yaml)
documents the `/search` response envelope, every article field observed in the
[user-supplied response](docs/examples/allnewsapi-news-search-response.json), and
the upstream endpoint metadata. This is a schema-only AsyncAPI component catalog
for an HTTP response. It declares no servers, channels, operations, internal
messages, or mapping to application models. No API client, credentials, scheduler,
or source registry entry is added by the contract. Hourly polling is the intended
initial cadence; pagination adds requests and provider indexing adds delay.

Each `articles[]` entry represents one upstream article. The sample supplies no
article ID, and `content` contains literal truncation markers. Preserve these
values without substituting `description` or `ai_summary`. The sample's
`publishedAt` uses a space separator and explicit UTC offset; retain that format
in the upstream schema rather than labelling it as RFC 3339.

The upstream schema includes the original publisher's name/homepage in `source`,
alongside the other article fields. `country` and `region`
describe publisher geography, not event location; `americas` is not an application
administrative region ID. Provider AI sentiment, entities, and summaries remain
separate annotations, not claim verification or resolved places. The contract is
sample-based and does not infer a complete provider taxonomy or required fields.

The proposed IMGW path is documented in
[imgw-weather-warning-ingestion.asyncapi.yaml](docs/imgw-weather-warning-ingestion.asyncapi.yaml),
using [AsyncAPI 3.1.0](https://www.asyncapi.com/docs/reference/specification/v3.1.0).
It defines the planned Kafka raw-item message, the IMGW response array and all
fields observed in the [user-supplied sample](docs/examples/imgw-warnings.json).
AsyncAPI filenames identify their source or domain and responsibility, followed
by `.asyncapi.yaml`, so additional contracts can be distinguished by filename.
Numeric-looking upstream values remain strings. The HTTP polling endpoint is
described as upstream metadata, without representing it as a Kafka input channel.

The historical `x-imgw-mapping` extension describes a proposed `RawSourceItem`
projection; that Java type has since been removed. It performs no transformation
or Java code generation. IMGW is
a proposed source and has not been added to the default registry. Publication
time conversion awaits confirmation of the provider timezone. No individual item
link is supplied, so `originalUri` maps to null. The complete upstream sample
retains severity, probability, validity times, commentary, issuing office, and
TERYT identifiers. Revisit the projection and retention design before implementing
this weather source.

Reserved test directories are `src/test/java/com/osint/unit/` and
`src/test/java/com/osint/integration/`, with `.gitkeep` files so Git preserves them.
The unit package contains JSON binding and HTTP URI regression tests using Boot's
test starter. The integration package contains the opt-in Mongo history test.
Both run through Surefire; directory names do not configure a separate Maven phase.

The broader ingestion flow remains planned work:

1. Configure public sources for the target region. Push-capable sources can
   deliver reports over an upstream stream or webhook. Pull-only APIs and RSS
   feeds will be polled within their documented rate and usage limits.
2. Explicit AllNewsAPI requests now collect and persist mapped history observations.
   The internal publication contract and automatic acquisition remain separate tasks.
3. Kafka will carry raw items internally after ingestion. Downstream processing
   will later perform geographic filtering, normalization, deduplication,
   credibility scoring, and AI enrichment as required.
4. Persistence orchestration, public APIs, and dashboard updates over SSE will be implemented
   separately. Kafka Streams and Spring Cloud Stream are outside this scaffold.

Scheduled collection can now trigger explicit requests within the provider's access and delivery limits; pagination and internal Kafka publication remain separate tasks. Polling,
application processing, and internal publication remain separate tasks.

## City history API

`GET /api/feeds?nationId=pl&regionId=slaskie&cityId=katowice` returns a JSON array
of SourceDefinition items from MongoDB. All three IDs are required and must be
nonblank. Unknown cities return HTTP 200 with `[]`; invalid parameters return 400.
IDs are matched as supplied, without normalization. Results describe the area
requested during collection, not confirmed event locations.
Use optional zero-based `page` (default `0`) and `size` (default `20`, range `1–100`),
for example `&page=0&size=20`. MongoDB sorts by `collectedAt` descending and then
`id` descending for stable ties, and applies the page limit before returning
records. Negative pages, invalid sizes, and non-integer values return 400.
An exhausted page returns `[]`; the response remains a JSON array. New inserts
can shift offset-based pages between requests.
The endpoint does not fetch AllNewsAPI or populate history. Use the
container's port 8080 from backbone; no application host port is published.

FeedMapper.toHistory(response, collectedAt, channel, publisherClassification,
requestedArea) maps one AllNewsApiSearchResponse page to a list of new history
entries. It delegates each article to MapStruct, preserving original fields and
null IDs. Empty article lists produce empty results; the response and article
list must be present. Pagination is not followed and no persistence is performed.

## GitHub workflows

CI uses the existing self-hosted runner selection, JDK 27.0.1.1 and the Maven
Wrapper. The Linux runner needs Docker, Python 3, and libatomic1 for the pinned
Node generation tooling. CI starts a disposable MongoDB service on a dynamic port,
enables the HTTP/Mongo integration test, runs deployment-script tests and Maven
clean verify, validates the committed application-only manifest, and checks the
Docker build. Artifacts are named eagle-eye-COMMIT_SHA; local infrastructure files
are never required.

Deployment runs after a merge to main, or manually from main, using the production
GitHub environment. It packages the verified JAR in the pinned JRE image through
.github/docker/Dockerfile.runtime and updates only the eagle-eye service. Configure
EAGLE_EYE_ENV_FILE as a repository/environment variable (default:
/etc/eagle-eye/eagle-eye.env). That server file supplies MONGODB_URI and any API
credentials. For socket-mounted runners, the script can read the Docker host's
file through a short-lived network-disabled container without logging its contents.
The host must already provide backbone and MongoDB. MongoDB/APISIX infrastructure
is not deployed or removed. Compose --wait checks container running state; there
is no readiness endpoint. Version tags v* verify and publish the JAR as a GitHub
release; creating a tag does not deploy it.

Local workflow validation: actionlint and Bash syntax checks, seven deployment
orchestration tests, and focused Java controller/mapper checks. Full Maven execution
and real HTTP/Mongo integration still require the runner environment; the local
Maven cache lacks build dependencies and Docker daemon access is denied. The completed listener is included in the Java checks.

FeedListener now returns Mono<List<FeedHistoryEntry>>. Its FeedSearchRequest overload
uses the request mapper for q; its provider-request overload also takes RequestedArea.
After a successful response it maps all articles with one collection Instant,
SourceChannel.API, OFFICIAL publisher classification (the owner-selected policy for
this source), and the supplied search context. It saves entries through FeedService
and returns the persisted records with MongoDB IDs. It does not follow nextPage. Example:

```java
listener.feedsUpdate(new FeedSearchRequest(area, "Katowice"));
```

Final focused validation compiled production/test Java on JDK 27 and ran 15 unit
regression methods through a direct runner. Seven deployment tests, actionlint,
Bash syntax, and the application Compose check passed. Full Maven verification
remains blocked by missing frontend-plugin dependencies in the local cache;
real HTTP/Mongo integration is configured in CI but was not run locally.

Persistence is composed with flatMap and collectList: completion waits for saveAll,
and database errors propagate to the caller. HTTP retries run before mapping and
saving, so a save failure never refetches or replays the page automatically. A batch
is not transactional; a failure can leave some observations stored. OFFICIAL is a
source classification policy, independent of claim verification. Other source
mappings can still supply different or undetermined classifications.

## Docker runner bootstrap

On the remote Linux Docker host, run the self-contained bootstrap script:

```bash
bash .github/scripts/setup-runner.sh
```

It builds a runner image from ghcr.io/actions/actions-runner:2.339.0 with Python,
GitHub CLI, and libatomic1; reads the registration token through a hidden host Bash prompt and registers unattended; and starts eagle-eye-runner
with restart-unless-stopped. Obtain the short-lived registration token from this
organization's Settings → Actions → Runners → New self-hosted runner and enter it
when prompted. The script does not accept or store the token in command arguments.
Registration credentials persist in the eagle-eye-runner-state Docker volume.

The shared workspace defaults to /opt/eagle-eye-runner/_work and is mounted at the
same absolute path inside the runner. Creating it can require sudo. Host networking
allows CI to reach the dynamically published MongoDB service port. The Docker
socket is mounted and its host group is added, so only trusted workflows should
use this runner: jobs can control the Docker host. It does not need to join backbone.

Rerunning starts an existing runner without rebuilding or registering again.
Existing container labels and saved registration must match the organization URL;
conflicting configurations fail without replacing them. Run --help for optional
runner name, registration URL, runner group, and workspace overrides. The optional
EAGLE_EYE_RUNNER_DOCKER_SOCKET selects a different local Unix socket.

```bash
docker logs -f eagle-eye-runner
```

Look for Listening for Jobs and confirm Idle in GitHub. Application deployment
still requires backbone, MongoDB, and /etc/eagle-eye/eagle-eye.env on the Docker
host. The bootstrap does not deploy or remove those services.

Bootstrap validation passed Bash syntax and seven new mocked-Docker tests; all
14 Python orchestration tests passed together. Actual image build, registration,
and runner startup require the remote host and were not performed locally.

The bootstrap reads the complete pasted token as one line in the host shell, strips
an optional clipboard carriage return, and reports only its character count. It
passes the token through stdin to ACTIONS_RUNNER_INPUT_TOKEN inside the temporary
registration process, without a Docker TTY or a token in command arguments/container
configuration. This uses the runner's [environment input support](https://github.com/actions/runner/blob/v2.339.0/src/Runner.Listener/CommandSettings.cs).
Shell tracing is disabled before reading secrets. Blank input, whitespace, and
incomplete lines fail before registration. Update the script and rerun after an
unsuccessful registration; existing registration state is preserved.

Token-input validation passed 17 Python orchestration tests, including complete
pasted-token delivery, CRLF handling, invalid input, and no secret leakage with
shell tracing. Real GitHub registration was not performed locally.

The bootstrap registers organization runners at https://github.com/eagleeye-framework
by default, using an organization registration token and the Default runner group.
EAGLE_EYE_RUNNER_URL and EAGLE_EYE_RUNNER_GROUP override those values; the older
EAGLE_EYE_RUNNER_REPO variable remains a compatibility alias for the URL. Existing
repository-scoped registrations are not silently replaced or repurposed.
Workflows select [self-hosted, linux, eagle-eye] to target these labeled runners.
In organization Settings → Actions → Runner groups, ensure the selected group's
repository access includes eagle-eye. See [GitHub runner group access](https://docs.github.com/en/actions/how-tos/manage-runners/self-hosted-runners/manage-access).
Organization-default and custom-group regressions passed with all 18 Python tests.

## Scheduled collection

FeedCollectionJob is the no-argument reactive scheduled entry point. The parameterized
FeedListener methods remain callable and have no scheduling annotations. Spring
subscribes to a deferred publisher for each cron firing; mapping and persistence
are included in that subscription. See [Spring reactive scheduling](https://docs.spring.io/spring-framework/reference/integration/scheduling.html#scheduling-annotation-support-scheduled-reactive).

Collection is disabled by default, with an empty target list and no startup fetch.
When enabled, it defaults to `0 0 * * * *` (hourly on the hour) in UTC. Spring cron
has six fields, including seconds. To run twice daily at midnight and noon, use
`0 0 0,12 * * *`. `-` disables cron firings; the enabled flag can disable the whole
scheduler configuration. EAGLE_EYE_COLLECTION_ZONE can be Europe/Warsaw if desired.

For the Docker deployment, set these values in the ignored server env file. Replace
the target IDs/search expression with your chosen area and supply ALLNEWS_API_KEY:

```dotenv
EAGLE_EYE_COLLECTION_ENABLED=true
EAGLE_EYE_COLLECTION_CRON=0 0 * * * *
EAGLE_EYE_COLLECTION_ZONE=UTC
EAGLE_EYE_COLLECTION_TIMEOUT=PT5M
SPRING_APPLICATION_JSON={"eagle-eye":{"collection":{"targets":[{"requestedArea":{"scope":"CITY","nationId":"pl","regionId":"slaskie","cityId":"katowice"},"query":"Katowice"}]}}}
```

Compose forwards these variables to the application. For a JVM started outside
Docker, export SPRING_APPLICATION_JSON as a real environment variable or configure
`eagle-eye.collection.targets` through an external Spring YAML file; importing an
.env properties file alone does not provide Spring's early JSON environment setup.
Enabled collection fails startup when the key is blank, targets are empty, required
area IDs/query are missing, or schedule/zone/timeout settings are invalid. CITY
requires nation, region, and city IDs; REGION requires nation and region; NATION
requires nation. Search context never establishes an event location.

The job processes targets sequentially and skips cron firings while a prior run
is active in the same application instance. Run a single scheduled instance unless
cross-instance coordination is added later. Each target has a configurable timeout
(default five minutes), including HTTP retries and persistence. Errors/timeouts
are logged without credential-bearing exception messages; later targets and future
firings continue. Cancelling a run releases its overlap guard. A timed-out save can
leave partial history because batch writes are not transactional.

The first collection occurs at the next cron firing, not immediately on startup.
Each target fetches only the first provider response page and uses its default page
size; this does not guarantee complete hourly coverage. Existing API queries read
those stored observations independently. No host cron, ingestion endpoint, Kafka
publication, or automatic topic provisioning is added.

Scheduler validation covers default-disabled startup, live Spring registration and
configuration binding, missing credentials/targets, fresh subscriptions, overlap,
failures, timeouts, and cancellation. The integration test explicitly disables
collection so it cannot make unintended upstream calls. No live scheduled request
was made during development.

## Local APISIX city-feed route

The ignored general compose.yaml contains both APISIX runtime settings and routes
under top-level configs.apisix-runtime.content and configs.apisix-routes.content.
The service mounts those inline configs at the paths APISIX expects internally;
there are no separate host-side configuration files. Inline content requires
[Docker Compose 2.23.1 or newer](https://docs.docker.com/reference/compose-file/configs/).

The route configuration inside the same Compose file is:

```yaml
configs:
  apisix-routes:
    content: |
      routes:
        - id: eagle-eye-city-feeds
          uri: /api/feeds
          methods:
            - GET
          upstream:
            type: roundrobin
            nodes:
              "eagle-eye:8080": 1
      #END
```

This is an excerpt; keep the existing inline apisix-runtime config and the service's
configs references. The general Compose file is intentionally ignored and is not
deployed by CI. Copy the updated compose.yaml to the remote host. The application
and gateway must both join backbone. Recreate only APISIX to apply the config mounts:

```bash
docker compose --env-file .env config --quiet
docker compose --env-file .env up -d --force-recreate apisix
```

Then test on the remote Docker host:

```bash
curl --fail-with-body --get 'http://localhost:9080/api/feeds' \
  --data-urlencode 'nationId=pl' \
  --data-urlencode 'regionId=slaskie' \
  --data-urlencode 'cityId=katowice'
```

Query parameters are forwarded unchanged. A successful empty feed is HTTP 200 with
[]; missing required IDs return 400. From another machine, replace localhost with
the remote host address. Newly acquired history appears after scheduled collection
is enabled with targets and reaches a cron firing. Rendered Compose and inline YAML
checks passed; live gateway traffic remains unverified without Docker daemon access.

CI selects the pinned Temurin 27.0.1.1+4 release using setup-java's exact Adoptium
API version `27.0.1+100000004`. Passing `27.0.1.1` was normalized to `27.0.1+1`,
which does not exist in the provider inventory. This changes only the action's
selector notation, not the Java release or Docker image versions. The stable
[Temurin release tag](https://github.com/adoptium/temurin27-binaries/releases/tag/jdk-27.0.1.1%2B4)
confirms the selected patch/build; the action's available-version inventory lists
the encoded API version. A missing Maven cache is informational on a first run.

The overlap guard is managed with subscription-time acquisition and eager
Mono.using cleanup, so it is released before completion reaches subscribers and
also released on cancellation. A deterministic chained-subscription regression
reproduces the previous doFinally race without timing assumptions. The standalone
Spring configuration test supplies its own TaskScheduler; its earlier missing-bean
message referred to Spring's fallback scheduler, not a failed cron registration.
After the fix, all 24 focused Java regression methods passed through the direct
runner, including failure/timeout continuation and immediate subsequent runs.
