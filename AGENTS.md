# Eagle Eye contributor instructions

## Identity and layout

- One Java Spring Boot application. Display name Eagle Eye; Maven coordinates
  `com.osint:eagle-eye`; Spring application name `eagle-eye`; root package `com.osint`.
- `EagleEyeApplication` is the entry point. pom.xml uses a pinned Boot parent,
  explicit Java release and a compatible pinned Spring Cloud BOM.
- `com.osint.api.FeedController` reads Mongo history through FeedService;
  GET /api/feeds requires nonblank nationId, regionId and cityId. Preserve its JSON
  array response, zero-based page=0, size=20 (maximum 100), invalid parameters=400,
  and Mongo Pageable sorting collectedAt descending then id descending.
- GET /api/feeds/search accepts a nonblank keyword with the same paging limits and
  ordering. Search literal substrings case-insensitively across article title,
  description/content and RSS title/description. Quote user keywords before Mongo
  regex matching. Search does not require area IDs or resolve event geography.
- `com.osint.db.model.FeedHistoryEntry` and reactive FeedHistoryRepository retain
  article observations. Queries include parent-scoped nation/region/city IDs.
  Keep repositories behind FeedService in application code. Do not migrate old
  data, infer missing requestedArea, or change stored history semantics without assignment.
- `com.osint.mapper.FeedMapper` is the generated Spring MapStruct projection from
  history to SourceDefinition, which is an API item, not a configured source.
- `com.osint.model.RawReport` is the Kafka transport record matching the collector.
  RequestedArea is search/collection context, never resolved event location.
  SourceDefinition is the existing API response; it is not the Kafka envelope.
- `com.osint.source` retains GeographicScope, SourceChannel and PublisherClassification.
  Source metadata, source registry, provider clients, search requests and schedulers
  belong in eagle-eye-collector, not this application.
- `docs/collector-raw-reports-outbound.asyncapi.yaml` describes the collector's send;
  `docs/eagle-eye-raw-reports-inbound.asyncapi.yaml` describes Eagle Eye's receive.
  Both reference `docs/schemas/raw-report.schema.json`, which references the shared
  `allnewsapi-article.schema.json`. Do not define a separate processed-feed event.
- Name future AsyncAPI files after their source/domain and responsibility using
  the `.asyncapi.yaml` suffix. Keep wire contracts independent of persistence DTOs.
- `tools/model-generation` contains pinned Modelina/YAML tooling and its lockfile.
  Maven installs Node/npm under target, generates provider article records from
  the article schema, and registers target/generated-sources/articles for compilation.
  Edit schemas rather than generated Java. RawReport and RequestedArea remain hand-maintained
  records matching the wire schema; upstream article records are generated.
- Standard src/test/java/com/osint/unit and integration packages contain contract,
  API, mapper and opt-in Mongo regressions. Add tests for concrete regressions,
  not boilerplate field accessors. The Mongo integration test uses
  EAGLE_EYE_TEST_MONGODB_URI and deletes only records it created.
- compose.eagle-eye.yaml is the committed application-only deployment on external
  backbone. The general compose.yaml is ignored and host-local; it includes Mongo,
  Kafka KRaft and standalone APISIX. APISIX runtime/routes stay inline in that file.
  Never stage compose.yaml, .local/, populated .env files, IDE files or generated output.
  .env.example is the committed deployment template. Docker must exclude secrets.

## Build and verification

Use JDK 27, selected patch 27.0.1.1+4, and Wrapper Maven 3.9.16 (Wrapper 3.3.4).
Retain Maven 3.9.16 for Eagle Eye's IntelliJ Maven importer compatibility: 3.10.3
produced ProjectUtils sync errors. Do not silently downgrade tools. Use the same
JDK for IDE SDK, IDE Maven runner and command-line builds.

```bash
./mvnw --version
./mvnw generate-sources
./mvnw verify
./mvnw spring-boot:run
java -jar target/eagle-eye-0.1.0.jar
python3 -m unittest discover -s .github/tests -v
```

Windows uses mvnw.cmd. Default startup must reach Started EagleEyeApplication
without credentials, a Kafka broker or provider requests. Stop smoke processes.
Keep tests appropriate to the change; no fake endpoints or dummy health beans.

Versions: Boot 4.2.0, Cloud 2026.0.0 / Stream 5.1.0, JDK 27.0.1.1+4, Maven 3.9.16.
Cloud manages its dependencies, Boot manages its supported dependencies/plugins;
only unmanaged tools use explicit stable pins. When changing versions, verify
release notes, compatibility and Maven Central; exclude prereleases/snapshots,
floating ranges and early-access builds. Record selections, constraints and gaps
in README. Keep compiler, Wrapper, CI and Docker versions aligned. CI's Temurin
selector is 27.0.1+100000004, corresponding to JDK 27.0.1.1+4; the four-component
input gets normalized to an unavailable build. Docker uses 27.0.1.1_4-resolute tags.

## Boundary and semantics

Follow KISS, DRY and YAGNI. Prefer records, enums, direct configuration and small
interfaces, creating packages only for concrete types, all under com.osint.
Use Boot-managed Jackson 3 and inject JsonMapper when JSON behavior is implemented.
Keep Lombok on the compiler processor path and excluded from the runtime JAR.
MapStruct 1.6.3 and lombok-mapstruct-binding 0.2.0 are pinned processors; unmapped
mapping target fields must fail compilation. Never edit generated implementations.

The opt-in rawReports consumer reads JSON, maps it to history and waits for the Mongo
write before logging success. It uses a 30-second write timeout and propagates errors.
No idempotency or complete recovery policy is implemented; Kafka replay can create
duplicate observations. Preserve failure propagation and do not log payloads.
Use Spring Cloud Stream's regular Kafka binder. The rawReports function is explicitly
selected, with function autodetection and binding auto-startup disabled by default.
Do not add an Eagle Eye outbound binding: the outbound contract describes the collector.
The rawReports-in-0 Kafka consumer enables binder-managed DLQ routing to the input
topic plus .dlq, overridable through EAGLE_EYE_KAFKA_DLQ_TOPIC. Keep failures propagated
to the binder; do not add a custom StreamBridge DLQ publisher or swallow exceptions.
The DLQ retains original record values, including malformed input; its contract is
docs/eagle-eye-raw-reports-dead-letter.asyncapi.yaml. No replay consumer is implemented.

Enable binder auto-create-topics for country destinations; disable auto-add-partitions,
Boot Kafka admin auto-create and consumer allow.auto.create.topics. Broker-side
`auto.create.topics.enable` may stay false: the binder provisions via Kafka Admin.
MongoDB creates the configured country history collection on its first successful insert. Do not add NewTopic beans or automatic partition changes. Kafka security is configured through standard binder settings;
never store credentials or print credential-bearing URIs.

Preserve each RawReport field: messageId UUID identifies an observation, nationId/sourceId
identify collection provenance, requestedArea is context, collectedAt is collection time,
channel and publisherClassification are independent, and article retains provider fields.
The current collector labels API/OFFICIAL by owner instruction; this does not verify claims.
A national topic is not evidence that the event happened there. AllNewsAPI country/region
are publisher metadata; AI entities are unresolved mentions, not geographic IDs or proof.
Keep upstream timestamp strings and truncated content unchanged. Do not infer article IDs,
a default timezone or fallback article text. Unknown article/publisher fields survive
through generated Jackson any-getter/any-setter annotations. Optional article fields may
be null on Kafka because missing upstream fields bind to nullable Java record components.
The Kafka record has a sourceId string key and UTF-8 JSON value without Java type headers.
Acks, delivery retry, offset commits, replay, message validation and idempotent storage
are future implementation work; do not claim guarantees from a schema alone.

Existing Mongo history and API do not gain transport IDs or migrations in this change.
Repeated URL observations remain distinct when stored with new IDs. There is no source
registry or provider credential requirement in this application. Configuration must be
bound or framework-declared, follow Spring conventions and contain no secrets. A local
profile is needed only for settings that differ. Preserve unrelated work and Git history.

## Deployment and automation

Use Compose 2.20+ for the application manifest; the host-local general manifest's inline
APISIX configs require 2.23.1+. Validate compose.eagle-eye.yaml with .env.example before
shipping. The application publishes no host port and joins the external network backbone.
Create backbone once if absent. Mongo uses a persistent volume and no host-published port.
Kafka is one persistent KRaft broker with no host ports, a stable KAFKA_CLUSTER_ID and
binder-provisioned topics. Never replace a cluster ID for an existing data volume.

The general stack's APISIX route forwards GET /api/feeds to eagle-eye:8080. Keep route
configuration in the same compose.yaml, preserve #END and unrelated routes. Host-local
infra stays outside Git and CI. The optional .env import uses unquoted Java properties
syntax. Compose explicitly forwards Mongo and Spring Cloud Kafka environment settings.
Do not pass provider API keys, polling targets or cron settings to Eagle Eye.

.github/workflows provides CI, verified-JAR deployment and tagged releases using the
Wrapper/JDK 27. CI runs Mongo integration tests, the disabled startup smoke, deployment
regressions, Compose validation and Docker build. There is no Kafka broker requirement
because the consumer is disabled by default. The shared deploy action packages exactly one
verified JAR and updates only each country application service; it never deploys general infra.
CI and release publication run on GitHub-hosted ubuntu-24.04. Deployment requires
self-hosted/linux/eagle-eye/contabo labels; never remove the contabo label from the
deployment selector while both old and temporary hosts have runners registered.
The host must be prepared before merging migration changes, because merged PRs trigger
deployment. Keep migration secrets, infrastructure and maintenance scripts host-local.
EAGLE_EYE_ENV_DIR defaults to /etc/eagle-eye; pl.env and it.env configure independent country projects using one database and separate collections. Preserve
the host-file Docker fallback and temporary-secret cleanup. Do not print or shell-source
server secrets. --wait reports container state, not broker or database readiness.

setup-runner.sh uses organization registration at https://github.com/eagleeye-framework,
configurable scope/group and self-hosted/linux/eagle-eye labels. Add the contabo label
to the new host's runner in organization settings. Org runner-group access
must include this repository. Preserve persistent registration, host networking, identical
workspace paths, safe full-line hidden token reading, stdin transfer, CRLF handling and
shell-tracing secrecy. Never pass tokens in command arguments, Docker environment or logs.

Country deployments use the same image, separate `eagle-eye-pl` and `eagle-eye-it`
Compose projects, separate environment files, country topics, groups and Mongo collections in one database.
Expose unique `eagle-eye-pl` and `eagle-eye-it` network aliases. Do not silently redirect
or remove the existing APISIX route or old service; its routing/migration is host-managed.
The API itself does not enforce nation access. Kafka consumption is opt-in.

The repository maps FeedHistoryEntry to the configured `eagle-eye.mongo.history-collection`
(default feed_history_pl). Compose forwards EAGLE_EYE_MONGO_COLLECTION and country
examples use the shared eagle_eye database with feed_history_pl / feed_history_it.
Deployment rejects a collection name that mismatches the selected country. Preserve
existing data: no implicit migration or deletion of older collections/databases.
Collections group data but do not enforce security isolation or event geography.

Deployment and smoke checks use pinned composite actions in the private
`eagleeye-framework/eagle-eye-actions` repository. Keep deployment orchestration
tests alongside the shared action scripts; do not reintroduce local copies.
