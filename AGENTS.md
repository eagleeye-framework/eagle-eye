# Eagle Eye contributor instructions

## Identity and layout

- One Java Spring Boot application. Display name: Eagle Eye. Maven coordinates:
  `com.osint:eagle-eye`. Application name: `eagle-eye`.
- `pom.xml`: dependency/plugin management through the pinned Spring Boot parent;
  Java release is explicit. `.mvn/wrapper/`, `mvnw`, and `mvnw.cmd`: pinned Maven.
- `src/main/java/com/osint/EagleEyeApplication.java`: application entry point.
- `src/main/java/com/osint/EagleEyeProperties.java`: application configuration binding.
- `com.osint.source`: source metadata and category enums.
- `com.osint.source.SourceMetadata`: configured source registry entries.
- `com.osint.model.SourceDefinition`: one stored-article response item for the
  owner-implemented Eagle Eye API; FeedMapper.toResponse(entry) projects a history record.
- `com.osint.model.FeedSearchRequest` and `RequestedArea`: Eagle Eye's search
  expression and selected area; distinct from the provider's query parameters.
- `com.osint.mapper.FeedMapper`: MapStruct-generated Spring component for individual
  provider articles → history observations → response DTOs. Inject the interface.
- `com.osint.ingestion`: the manually invoked AllNewsAPI FeedListener.
- `com.osint.allnewsapi.AllNewsApiProperties`: bound endpoint and API key settings.
- `com.osint.db.model.FeedHistoryEntry`: Mongo article snapshots with collection time.
- `com.osint.db.repository.FeedHistoryRepository`: reactive Mongo history storage/lookup.
- `src/main/resources/application.yml`: default settings and environment placeholders.
- `compose.eagle-eye.yaml`: committed application-only deployment on external
  backbone; Dockerfile uses the Maven Wrapper and selected JDK/JRE.
- `compose.yaml`: host-local general stack, ignored by Git and absent from fresh
  clones. This host's stack includes Eagle Eye, MongoDB, and standalone APISIX;
  Kafka is commented out. APISIX runtime settings and routes are inline configs
  inside that same general Compose file; do not create separate host config files.
  Never stage either the general manifest or `.local/`.
- `.env.example`: committed deployment template. `.env`: host-specific, ignored by
  Git and excluded from the Docker build context. Never stage it or force-add it.
- `docs/imgw-weather-warning-ingestion.asyncapi.yaml`: IMGW weather warning ingestion
  contract, upstream schemas, planned Kafka publication, and descriptive field mappings.
- `docs/allnewsapi-news-search-response.asyncapi.yaml`: AllNewsAPI HTTP search
  response schemas and supplied sample metadata only. Keep this provider contract
  independent of application models and future internal transport.
- `tools/model-generation/`: pinned Modelina/YAML dependencies, npm lockfile, and
  a build-only record generation script. Maven installs Node/npm under `target/`,
  runs generation in `generate-sources`, and registers
  `target/generated-sources/allnewsapi/` as a compile source root.
- `com.osint.model`: generated provider response records and the
  hand-maintained AllNewsApiSearchRequest query record in src/main/java. Edit the
  response contract rather than generated Java files; do not commit generated output or node_modules.
- Name future AsyncAPI files after their source or domain and responsibility, using
  the `.asyncapi.yaml` suffix. `docs/examples/`: supplied upstream samples.
- `src/test/java/com/osint/unit/` and `src/test/java/com/osint/integration/`:
  reserved test packages under Maven's standard test source root.
- Create packages only when there is a concrete type to put in them. Keep all
  application packages under `com.osint`.

## Build and run

Use JDK 27 (selected patch: 27.0.1.1); set `JAVA_HOME` and `PATH` accordingly.
The wrapper supplies Maven 3.9.16 for compatibility with the current IntelliJ
Maven importer; see README.md for the ProjectUtils error on Maven 3.10.3.
Do not silently downgrade Java or Maven to
match an installed tool. IDE project SDK and Maven runner must also use JDK 27.

```bash
./mvnw --version
./mvnw generate-sources
./mvnw verify
./mvnw spring-boot:run
# Alternatively, after verify:
java -jar target/eagle-eye-0.1.0.jar
```

On Windows use `mvnw.cmd`. Stop a foreground run with Ctrl+C. A smoke check must
reach `Started EagleEyeApplication` with default settings, no credentials,
an empty source registry, and no Kafka broker. Stop the process afterward.
FeedController exposes the city-history GET /api/feeds endpoint. The generated-model regression test
deserializes the supplied response with Jackson 3 and checks unknown-field retention.
Add tests for concrete behavior or
regressions; avoid tests that simply restate records and enums.

For containers use Docker Compose 2.20 or newer. Run
`docker compose --env-file .env -f compose.eagle-eye.yaml config --quiet` before
`docker compose --env-file .env -f compose.eagle-eye.yaml up -d --build`.
Configure a reachable MongoDB URI. The ignored general stack is optional and local.
Create the shared network once with `docker network create backbone` if absent.
The general stack provides MongoDB at mongo:27017 with a persistent mongo-data
volume and a mongosh ping health check; no database host port is published.
Application-only deployment requires a reachable MongoDB URI on backbone.
Kafka is disabled in both manifests. Its retained service configuration is one
persistent KRaft node with no host-published ports and topic auto-creation disabled.
KAFKA_CLUSTER_ID is required only when that service is uncommented; preserve its
cluster ID with its data volume after enabling it.
Do not add automatic topic provisioning or a dummy application health endpoint.

When changing versions, verify the latest stable compatible Spring Boot, GA JDK,
Maven, and Wrapper releases using official release notes, compatibility docs,
and Maven Central. Exclude prereleases, snapshots, and floating ranges. Use
Boot-managed dependency/plugin versions; pin compatible stable versions only
for unmanaged tools. Record selections, constraints, and verification gaps in
README.md and keep any build/toolchain configuration consistent.

## Implementation boundary

This milestone includes framework bootstrap, configuration binding, records,
enums, the assigned AllNewsAPI URI wiring, and Mongo model/repository support.
Apply KISS, DRY, and YAGNI.
Prefer direct configuration and small types over speculative abstractions.
AsyncAPI schemas and x-imgw-mapping document contracts only;
they do not implement runtime mapping. Keep Java records and documented message shapes consistent.
The AllNewsAPI component schemas also generate compile-time Java records through
Modelina. Generation adds data types only, without acquisition or internal publication.
The small record preset emits Jackson property names and any-getter/any-setter
annotations so snake_case fields and unknown upstream fields survive binding.
Confirm upstream timestamp semantics and decide how to retain provider-specific
fields before implementing ingestion. Source coverage never establishes event location.
AllNewsAPI country/region describe publisher geography; its AI annotations do not
verify claims or resolve places. Preserve truncated content as returned without
substituting descriptions or AI summaries. Its sample has no article ID and uses
offset timestamps with a space separator; do not infer IDs or a default timezone.
Use Boot-managed Jackson 3 through its Jackson starter and inject the
auto-configured JsonMapper when JSON behavior is implemented. Keep models as
records; Lombok @Builder supplies named construction for source metadata and raw
items. Keep Lombok on the compiler's annotation processor path and excluded from
the executable jar. Do not add custom JSON adapters without a concrete need.
MapStruct and lombok-mapstruct-binding are pinned on the compiler processor path.
Run compile or verify to generate implementations in target/generated-sources/annotations;
do not edit or commit them. Unmapped target fields must fail compilation. FeedMapper
accepts collection time, independent labels, and requestedArea explicitly;
requestedArea records search context, never a resolved event location. Unknown
metadata stays null and the full provider article is retained without conversion.
Map each response article separately. Mapping does not perform I/O or save records.
FeedMapper.toAllNewsApiRequest maps FeedSearchRequest.query to q and searches
title, description, and content. Keep internal place IDs out of upstream parameters;
AllNewsAPI has no city parameter. Do not copy requested nation/region IDs into its
publisher country/region filters. Area resolution, validation, and event relevance
checking remain unimplemented; the caller supplies the place IDs and search expression.
Outbound HTTP support uses Boot-managed spring-boot-starter-webclient. FeedListener
injects Boot's WebClient.Builder and JsonMapper, builds /search query parameters
from the request record, and supplies the configured ALLNEWS_API_KEY. No shared WebClient bean is provided. Default startup must make no news requests.
An absent key fails only an explicit request; never log credential-bearing URIs.
The optional .env import uses Java properties syntax: use unquoted values.
Compose passes ALLNEWS_API_KEY, ALLNEWS_API_BASE_URL, and MONGODB_URI explicitly.
MongoDB is bundled in the ignored local general stack and external for application-only
deployment. Its reactive starter and driver versions are Boot-managed.
FeedHistoryEntry retains the full provider article and
publisher attribution, with collection time separate from publication time. Each
observation also stores channel and publisherClassification independently. Keep
undetermined classification null rather than inferring it from the aggregator.
History entries and SourceDefinition retain RequestedArea as a nested value with
scope and parent-scoped nation/region/city IDs. Repository queries target
requestedArea.* and include the nation for regions and nation+region for cities.
They group observations by collection context, not confirmed event geography.
Older flat city/region/country fields are not backfilled into requestedArea: their
meaning cannot be inferred. No event-location field is populated by the mapper.
SourceDefinition exposes stored values without database annotations, source
configuration, event geolocation, or claim verification. A new
null ID permits a separate history observation of the same URL. Keep the repository
behind FeedService. Explicit listener requests now compose saveAll and return saved
entries; automatic acquisition and retention policies remain unimplemented. The opt-in Mongo integration test uses
EAGLE_EYE_TEST_MONGODB_URI and deletes only records it created.

Beyond the assigned AllNewsAPI request wiring, leave other HTTP/RSS/social clients,
additional scheduling/polling behavior, webhook handlers, upstream
subscriptions, source discovery, parsing, geographic filtering, normalization,
deduplication, credibility scoring, AI enrichment, Kafka publishing/consumption,
topic provisioning, persistence orchestration, additional public endpoints, and SSE for the owner.
Do not add Kafka Streams, Spring Cloud Stream, fake adapters, dummy endpoints,
placeholder beans, canned results, or UnsupportedOperationException stubs.

Publisher classification and channel are independent. `OFFICIAL` + `SOCIAL`
is valid; publisher classification does not verify claims. Preserve upstream
raw fields without normalization or fallback values. Missing upstream fields
use null for absent upstream values as documented by the provider records.

SourceMetadata coverage uses GeographicScope (CITY, REGION, NATION, GLOBAL)
and GeographicCoverage with stable nation/region/city IDs. City coverage carries
all three IDs, regional coverage carries nation and region, national coverage
carries nation, and global coverage carries no area IDs. Region and city keys
are scoped by their parent areas. Unassigned coverage may be null. Keep this as
source metadata; feed grouping, source selection, report geolocation, filtering,
and access control require separate implementation.

Keep the source registry empty by default. Configuration must be declared or
bound, follow Spring Boot conventions, and contain no secrets. A local profile
is warranted only for settings that differ from the defaults. Preserve
unrelated working-tree and staged changes; do not commit local IDE metadata.

## API and automation

- com.osint.api.FeedController reads city history with required nonblank nationId,
  regionId, and cityId query parameters. Return SourceDefinition DTOs with stored
  requestedArea context; do not infer event locations or fetch upstream news here.
  Optional page defaults to 0 and size to 20 (maximum 100). Reject negative pages
  and invalid sizes with 400. Apply Pageable in Mongo with collectedAt descending,
  then id descending, retaining the JSON-array response.
- Boot-managed WebFlux enables the server on port 8080, reachable on backbone;
  the committed Compose file publishes no application port.
- FeedMapper accepts a whole AllNewsApiSearchResponse page and maps its articles
  through the individual mapping. It does not follow pagination or save results.
- .github/workflows provides CI, verified-JAR deployment, and tag releases using
  the Maven Wrapper/JDK 27. CI enables the opt-in Mongo integration test.
- .github/scripts/deploy.sh targets only compose.eagle-eye.yaml, packages exactly
  one verified JAR, and never deploys the ignored local infrastructure stack.
  EAGLE_EYE_ENV_FILE defaults to /etc/eagle-eye/eagle-eye.env on the Docker host.
- Run python3 -m unittest discover -s .github/tests -v for deployment regressions.
  Keep .github/docker/Dockerfile.runtime on the same JRE version as Dockerfile.

FeedListener accepts FeedSearchRequest or (AllNewsApiSearchRequest, RequestedArea)
and returns Mono<List<FeedHistoryEntry>> through the batch mapper. Inject FeedMapper
in its constructor. Use one collection timestamp per successful page; channel API
is known; the owner explicitly classifies this source as OFFICIAL. Compose
FeedService.storeFeed reactively and return persisted records with IDs. Saving is
triggered only by an explicit subscribed request; do not follow pagination implicitly.
Keep persistence downstream of HTTP retries to avoid replaying writes on DB errors. Unit tests cover both request paths without live HTTP.

.github/scripts/setup-runner.sh bootstraps the separate Docker runner on its Linux
host. It uses a persistent registration volume, identical host/container workspace
paths, host networking, and the host Docker socket. Keep registration tokens out of
arguments and logs. Do not start a foreign container or reuse registration from a
different repository. Test bootstrap changes through .github/tests/test_setup_runner.py;
those tests mock Docker and privilege helpers and never register a real runner.

Runner bootstrap token input uses a hidden host Bash line read and Docker stdin,
then ACTIONS_RUNNER_INPUT_TOKEN only inside the registration process. Do not use
the container's interactive token reader, pass tokens as arguments/Docker env, or
print token values. Keep full-paste, CRLF, and shell-tracing regressions covered.

Runner bootstrap defaults to organization registration at
https://github.com/eagleeye-framework (not the repository URL). Use organization
registration tokens; EAGLE_EYE_RUNNER_URL and EAGLE_EYE_RUNNER_GROUP select the scope
and group. Workflows require self-hosted, linux, and eagle-eye labels. Organization
runner-group access must include this repository.

## Scheduled collection

- com.osint.ingestion.FeedCollectionConfiguration enables scheduling only when
  eagle-eye.collection.enabled=true; startup defaults remain credential-free and
  make no upstream requests. FeedCollectionProperties binds cron, zone, timeout,
  and targets and validates enabled configuration.
- FeedCollectionJob has the no-argument @Scheduled method. Keep parameterized
  FeedListener methods unscheduled. Acquire the overlap guard at subscription time
  so Spring subscriptions run fresh acquisition and persistence on each firing.
  Mono.using with eager cleanup releases only the acquired run before terminal
  signals reach downstream. Do not release this guard in doFinally: a subscriber
  can start the next run before that callback executes.
- Defaults: disabled, hourly `0 0 * * * *`, UTC, five-minute per-target timeout,
  empty targets. Compose forwards scalar settings plus SPRING_APPLICATION_JSON for
  target configuration. The ignored local general stack imports the app manifest.
- Process targets sequentially. The overlap guard is per JVM, cleared on completion,
  failure, or cancellation. Do not claim distributed locking across replicas.
- Failures/timeouts must not block later targets or future firings; never log HTTP
  exception messages containing API keys. First-page acquisition and OFFICIAL/API
  labels remain as implemented by the listener; do not infer event locations.
- HTTP/Mongo integration tests explicitly disable collection. Add scheduler behavior
  regressions in FeedCollectionJobTest; avoid live provider requests in tests.

The ignored general compose.yaml embeds APISIX runtime and route configuration
using top-level configs with inline content (Compose 2.23.1+). GET /api/feeds routes
to eagle-eye:8080 on backbone, preserving query parameters. Keep #END and unrelated
routes; do not create separate APISIX files. Its remote copy is managed outside Git/CI.

The setup-java Temurin selector for the pinned OpenJDK 27.0.1.1+4 build is
27.0.1+100000004 (Adoptium API notation). Do not use the four-component 27.0.1.1
input: the action normalizes it to the unavailable 27.0.1+1. Keep the actual JDK,
compiler release, and Dockerfile versions aligned when changing this selector.

FeedListener retries once with jittered 60–100 second backoff only for HTTP
408/500/502/503/504 and network I/O failures. Do not retry TLS, authentication,
429 quota/rate-limit failures, or malformed responses. Preserve the original
failure on exhaustion and keep database writes outside the HTTP retry boundary.
Retry tests use Boot-managed reactor-test virtual time; never wait real backoff
intervals in unit tests.
