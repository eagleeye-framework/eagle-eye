# Eagle Eye

A Java service for a live feed of public reports at city, regional, and country levels.

Eagle Eye is the ingestion service for Milestone 1 of a regional OSINT platform.
It will collect public reports about events in a configured region from official
institutions, unofficial publishers, and social platforms. This repository
currently contains the scaffold; the owner will implement ingestion and core logic.

## Scaffold contents

- One Spring Boot application, `com.osint.EagleEyeApplication`, with Maven
  coordinates `com.osint:eagle-eye` and application name `eagle-eye`.
- `pom.xml`, Maven Wrapper scripts/properties, `.gitignore`, and `AGENTS.md`.
- `EagleEyeProperties`, bound to the `eagle-eye` configuration prefix.
- `com.osint.source`: `SourceDefinition`, `PublisherClassification`
  (`OFFICIAL`, `UNOFFICIAL`), `SourceChannel` (`API`, `RSS`, `SOCIAL`), and
  `DeliveryMode` (`POLL`, `WEBHOOK`, `STREAM`), `GeographicScope`
  (`CITY`, `REGION`, `NATION`, `GLOBAL`), and `GeographicCoverage`.
- `com.osint.ingestion`: `RawSourceItem` and an unwired `RawItemPublisher` interface.
- Spring for Apache Kafka via Boot's Kafka starter, with no producer, consumer,
  listener, or topic provisioning implemented.
- Jackson 3 via `spring-boot-starter-jackson`, using Boot's auto-configured
  `JsonMapper` and native record support. No custom serializers or parsing logic.
- Lombok builders on `SourceDefinition`, `GeographicCoverage`, and `RawSourceItem`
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

Raw items carry a source ID, upstream item ID, original URI, title, text, upstream
publication time, and ingestion time. The upstream ID, URI, title, text, and
publication time may be null if absent upstream. Strings and URIs are retained
without normalization, and missing publication times are not replaced with the
ingestion time. Source ID and ingestion time are expected to be present; this
scaffold adds no validation or transformation logic.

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
excluded. Boot manages Spring for Apache Kafka, Jackson,
Lombok, and the build plugin versions; there are no unmanaged direct application
dependencies or build plugins. The Java compiler release and Maven distribution
version are pinned. The compiler explicitly registers Lombok for annotation
processing, as required on JDK 23 and later by
[Lombok's Maven setup](https://projectlombok.org/setup/maven).

The scaffold environment could read official release documentation and Central's
catalog through web lookup, but shell DNS access to Maven Central was unavailable.
The selected Maven distribution artifact could not be independently retrieved or
verified in Central. `./mvnw verify` was attempted and stopped at that download,
before compilation. The shell uses JDK 25; no JDK 27 installation was found, and
the JDK download also failed DNS resolution. Build and startup verification on
the selected toolchain therefore remain pending. POM XML, YAML, wrapper shell
syntax, and authored-file whitespace checks passed; these are not a successful
build or smoke test. No application process was started.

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

## Planned data flow and first implementation step

All acquisition and event processing below are planned work:

1. Configure public sources for the target region. Push-capable sources can
   deliver reports over an upstream stream or webhook. Pull-only APIs and RSS
   feeds will be polled within their documented rate and usage limits.
2. Ingestion will preserve source fields in `RawSourceItem` and hand each item to
   an implementation of `RawItemPublisher`.
3. Kafka will carry raw items internally after ingestion. Downstream processing
   will later perform geographic filtering, normalization, deduplication,
   credibility scoring, and AI enrichment as required.
4. Persistence, public APIs, and dashboard updates over SSE will be implemented
   separately. Kafka Streams and Spring Cloud Stream are outside this scaffold.

The first implementation step is to choose one public source for the target
region, document its access and delivery limits, and implement its acquisition
path to produce raw items. Implement Kafka handoff separately against the existing
publication interface. No clients, schedulers, handlers, subscriptions, parsers,
source discovery, or processing adapters are supplied here.
