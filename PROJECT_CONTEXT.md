# Eagle Eye Project Context

Eagle Eye is a Java Spring Boot application that stores public news reports in MongoDB and serves feed history. The separate `eagle-eye-collector` repository owns provider requests, source configuration, and scheduling. Poland and Italy collectors publish to `eagle-eye.raw-reports.pl` and `eagle-eye.raw-reports.it` respectively.

## Report flow

The `rawReports-in-0` Kafka binding receives `RawReport` JSON when `EAGLE_EYE_KAFKA_ENABLED=true`. `FeedListener` parses the report, checks for a `messageId`, and uses `FeedMapper` and `FeedService` to save it. The listener waits up to 30 seconds for MongoDB and propagates failures to the binder. The binder routes exhausted failures to the input topic plus `.dlq` by default. DLQ records retain the original value.

The current mapper uses `messageId` as the Mongo history ID. Redelivery with the same ID saves to the same document, while observations of the same article with different IDs remain distinct. Existing history is untouched by this mapping. `requestedArea` records the collection context. Publisher metadata and AI mentions alone do not establish event location.

## HTTP interfaces

| Endpoint | Behavior |
| --- | --- |
| `GET /api/feeds` | Lists history for required `nationId` and optional `regionId`, `cityId`, and `keyword`. A city requires its region. |
| `GET /api/feeds/search` | Searches by required `keyword`. Known locality names use configured location rules; other keywords use literal text search. |
| `POST /internal/geonames/import` | Imports places from the instance's configured GeoNames file for its country. |

Both feed endpoints return JSON arrays and default to `page=0` and `size=20`, with a maximum size of 100. MongoDB sorts by `collectedAt` descending, then `id` descending.

## Where to work

- `src/main/java/com/osint` contains the entry point, controllers, services, Mongo repositories, ingestion, and GeoNames code. Keep history repository access behind `FeedService`.
- `docs/*.asyncapi.yaml` describes the Kafka contracts. Edit `docs/schemas/allnewsapi-article.schema.json` to change generated article records. Maintain `RawReport` and `RequestedArea` alongside their shared wire schema.
- `src/main/resources/application.yml` defines runtime defaults. `compose.eagle-eye.yaml` deploys separate country projects with country-specific topics, groups, and Mongo collections. The shared `backbone` network connects them to host-managed infrastructure.

## Local development

Use JDK `27.0.1.1+4` and the Maven `3.9.16` Wrapper. Run `./mvnw verify` for the build and tests or `./mvnw spring-boot:run` for local startup. Startup leaves Kafka consumption disabled by default. Set `EAGLE_EYE_TEST_MONGODB_URI` to run the Mongo integration tests. The recovery test starts an embedded Kafka broker. Use `python3 -m unittest discover -s .github/tests -v` for workflow and runner checks.

See [README.md](README.md) for setup and [AGENTS.md](AGENTS.md) for contributor instructions.
