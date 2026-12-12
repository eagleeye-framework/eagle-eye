# Eagle Eye contributor instructions

## Identity and layout

- One Java Spring Boot application. Display name: Eagle Eye. Maven coordinates:
  `com.osint:eagle-eye`. Application name: `eagle-eye`.
- `pom.xml`: dependency/plugin management through the pinned Spring Boot parent;
  Java release is explicit. `.mvn/wrapper/`, `mvnw`, and `mvnw.cmd`: pinned Maven.
- `src/main/java/com/osint/EagleEyeApplication.java`: application entry point.
- `src/main/java/com/osint/EagleEyeProperties.java`: application configuration binding.
- `com.osint.source`: source metadata and category enums.
- `com.osint.ingestion`: raw source items and the unwired publication interface.
- `src/main/resources/application.yml`: default settings and environment placeholders.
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
./mvnw verify
./mvnw spring-boot:run
# Alternatively, after verify:
java -jar target/eagle-eye-0.1.0.jar
```

On Windows use `mvnw.cmd`. Stop a foreground run with Ctrl+C. A smoke check must
reach `Started EagleEyeApplication` with default settings, no credentials,
an empty source registry, and no Kafka broker. Stop the process afterward.
No HTTP endpoint exists in this scaffold. Add tests for concrete behavior or
regressions; avoid tests that simply restate records and enums.

When changing versions, verify the latest stable compatible Spring Boot, GA JDK,
Maven, and Wrapper releases using official release notes, compatibility docs,
and Maven Central. Exclude prereleases, snapshots, and floating ranges. Use
Boot-managed dependency/plugin versions; pin compatible stable versions only
for unmanaged tools. Record selections, constraints, and verification gaps in
README.md and keep any build/toolchain configuration consistent.

## Implementation boundary

This milestone implements only framework bootstrap, configuration binding,
records, enums, and the publication interface. Apply KISS, DRY, and YAGNI.
Prefer direct configuration and small types over speculative abstractions.
Use Boot-managed Jackson 3 through its Jackson starter and inject the
auto-configured JsonMapper when JSON behavior is implemented. Keep models as
records; Lombok @Builder supplies named construction for source metadata and raw
items. Keep Lombok on the compiler's annotation processor path and excluded from
the executable jar. Do not add custom JSON adapters without a concrete need.

Leave HTTP/RSS/social clients, scheduling, polling, webhook handlers, upstream
subscriptions, source discovery, parsing, geographic filtering, normalization,
deduplication, credibility scoring, AI enrichment, Kafka publishing/consumption,
topic provisioning, persistence, public endpoints, and SSE for the owner.
Do not add Kafka Streams, Spring Cloud Stream, fake adapters, dummy endpoints,
placeholder beans, canned results, or UnsupportedOperationException stubs.

Publisher classification and channel are independent. `OFFICIAL` + `SOCIAL`
is valid; publisher classification does not verify claims. Preserve upstream
raw fields without normalization or fallback values. Missing upstream fields
use null as documented on RawSourceItem.

SourceDefinition coverage uses GeographicScope (CITY, REGION, NATION, GLOBAL)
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
