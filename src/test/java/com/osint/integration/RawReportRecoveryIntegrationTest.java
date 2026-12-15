package com.osint.integration;

import com.osint.db.repository.FeedHistoryRepository;
import com.osint.model.RawReport;
import com.osint.model.RequestedArea;
import com.osint.model.RssItem;
import com.osint.source.GeographicScope;
import com.osint.source.PublisherClassification;
import com.osint.source.SourceChannel;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.ReactiveMongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;

/** Real Kafka binder and MongoDB; only this test's documents and collection validator are changed. */
@EnabledIfEnvironmentVariable(named = "EAGLE_EYE_TEST_MONGODB_URI", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.config.import=", "spring.main.keep-alive=false",
        "spring.cloud.stream.bindings.rawReports-in-0.consumer.auto-startup=true",
        "spring.cloud.stream.bindings.rawReports-in-0.consumer.max-attempts=2",
        "spring.cloud.stream.bindings.rawReports-in-0.consumer.back-off-initial-interval=10",
        "spring.cloud.stream.bindings.rawReports-in-0.consumer.back-off-max-interval=10",
        "spring.cloud.stream.bindings.rawReports-in-0.consumer.back-off-multiplier=1"
})
@EmbeddedKafka(partitions = 1, brokerProperties = "auto.create.topics.enable=false",
        bootstrapServersProperty = "spring.cloud.stream.kafka.binder.brokers")
@DirtiesContext
class RawReportRecoveryIntegrationTest {
    private static final String SUFFIX = UUID.randomUUID().toString();
    private static final String INPUT = "eagle-eye.raw-reports.pl.test-" + SUFFIX;
    private static final String DLQ = INPUT + ".dlq";
    private static final String COLLECTION = "feed_recovery_" + SUFFIX;
    private static final Duration WRITE_TIMEOUT = Duration.ofSeconds(10);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry properties) {
        properties.add("spring.mongodb.uri", () -> System.getenv("EAGLE_EYE_TEST_MONGODB_URI"));
        properties.add("eagle-eye.mongo.history-collection", () -> COLLECTION);
        properties.add("spring.cloud.stream.bindings.rawReports-in-0.destination", () -> INPUT);
        properties.add("spring.cloud.stream.bindings.rawReports-in-0.group", () -> "recovery-test-" + SUFFIX);
    }

    @Autowired EmbeddedKafkaBroker broker;
    @Autowired FeedHistoryRepository repository;
    @Autowired ReactiveMongoTemplate mongo;
    @Autowired JsonMapper json;

    private final Set<String> ownIds = new HashSet<>();
    private KafkaProducer<String, String> producer;

    @BeforeEach
    void setUp() {
        if (!Boolean.TRUE.equals(mongo.collectionExists(COLLECTION).block(WRITE_TIMEOUT))) {
            mongo.createCollection(COLLECTION).block(WRITE_TIMEOUT);
        }
        producer = new KafkaProducer<>(Map.<String, Object>of(
                "bootstrap.servers", broker.getBrokersAsString(), "acks", "all"),
                new StringSerializer(), new StringSerializer());
    }

    @AfterEach
    void cleanUp() {
        try {
            setValidator(new Document());
            repository.deleteAllById(ownIds).block(WRITE_TIMEOUT);
        } finally {
            if (producer != null) producer.close(Duration.ofSeconds(5));
        }
    }

    @Test
    void replayUsesOneMongoIdWhileAnotherObservationOfTheSameItemRemainsDistinct() throws Exception {
        String upstreamId = "upstream-" + UUID.randomUUID();
        var first = report(upstreamId);
        var nextObservation = report(upstreamId);
        var barrier = report("barrier-" + UUID.randomUUID());

        send(first);
        send(first);
        send(nextObservation);
        send(barrier); // Same partition: stored only after both deliveries of first were handled.
        awaitStored(barrier);

        var found = mongo.find(Query.query(Criteria.where("rssItem.guid").is(upstreamId)),
                com.osint.db.model.FeedHistoryEntry.class).collectList().block(WRITE_TIMEOUT);
        assertNotNull(found);
        assertEquals(2, found.size(), "Replay must not add another observation");
        assertEquals(Set.of(first.messageId().toString(), nextObservation.messageId().toString()),
                found.stream().map(com.osint.db.model.FeedHistoryEntry::id).collect(java.util.stream.Collectors.toSet()));
        assertTrue(found.stream().allMatch(entry -> entry.rssItem().equals(first.rssItem())));
        assertTrue(found.stream().allMatch(entry -> entry.collectedAt().equals(first.collectedAt())));
    }

    @Test
    void malformedAndMissingIdMessagesReachTheDlqAndDoNotBlockTheNextRecord() throws Exception {
        try (var consumer = dlqConsumer()) {
            String malformed = "not-json-" + UUID.randomUUID();
            var missingId = json.valueToTree(report("missing-id"));
            ((tools.jackson.databind.node.ObjectNode) missingId).remove("messageId");
            String missingIdJson = json.writeValueAsString(missingId);
            long before = repository.count().block(WRITE_TIMEOUT);
            send("malformed-source", malformed);
            send("missing-id-source", missingIdJson);
            var barrier = report("after-invalid-input");
            send(barrier);

            var failed = awaitDeadLetters(consumer, Set.of(malformed, missingIdJson));
            assertOriginal(failed.get(malformed), "malformed-source", malformed);
            assertOriginal(failed.get(missingIdJson), "missing-id-source", missingIdJson);
            awaitStored(barrier);
            assertEquals(before + 1, repository.count().block(WRITE_TIMEOUT),
                    "Invalid records must not create generated Mongo IDs");
        }
    }

    @Test
    void rejectedMongoWriteReachesTheDlqAndCanBeReplayedAfterRecovery() throws Exception {
        try (var consumer = dlqConsumer()) {
            var report = report("retry-after-mongo-recovery");
            String payload = json.writeValueAsString(report);
            // Actual Mongo rejection, isolated to this unique test collection.
            setValidator(new Document("__required_only_for_this_test", new Document("$exists", true)));
            send(report.sourceId(), payload);

            var failed = awaitDeadLetters(consumer, Set.of(payload)).get(payload);
            assertOriginal(failed, report.sourceId(), payload);
            assertFalse(Boolean.TRUE.equals(repository.existsById(report.messageId().toString()).block(WRITE_TIMEOUT)));

            setValidator(new Document());
            // Manual replay in this test only; no automatic replay application is added.
            send(failed.key(), failed.value());
            send(failed.key(), failed.value());
            var barrier = report("after-mongo-recovery");
            send(barrier);
            awaitStored(barrier);
            var saved = repository.findById(report.messageId().toString()).block(WRITE_TIMEOUT);
            assertNotNull(saved);
            assertEquals(report.rssItem(), saved.rssItem());
            assertEquals(report.collectedAt(), saved.collectedAt());
            assertEquals(2L, repository.count().block(WRITE_TIMEOUT));
        }
    }

    private RawReport report(String upstreamId) {
        UUID id = UUID.randomUUID();
        ownIds.add(id.toString());
        return RawReport.builder().messageId(id).nationId("pl").sourceId("slaska-policja")
                .requestedArea(new RequestedArea(GeographicScope.NATION, "pl", null, null))
                .collectedAt(Instant.parse("2026-12-15T10:00:00Z"))
                .channel(SourceChannel.RSS).publisherClassification(PublisherClassification.OFFICIAL)
                .rssItem(new RssItem("Żywiec", "https://example.test/report", "Original text",
                        "Tue, 15 Dec 2026 10:00:00 +0100", upstreamId)).build();
    }

    private void send(RawReport report) throws Exception {
        send(report.sourceId(), json.writeValueAsString(report));
    }

    private void send(String key, String payload) throws Exception {
        producer.send(new ProducerRecord<>(INPUT, 0, key, payload)).get(10, java.util.concurrent.TimeUnit.SECONDS);
    }

    private void awaitStored(RawReport report) {
        await().atMost(Duration.ofSeconds(45)).untilAsserted(() ->
                assertTrue(Boolean.TRUE.equals(repository.existsById(report.messageId().toString()).block(WRITE_TIMEOUT))));
    }

    private KafkaConsumer<String, String> dlqConsumer() {
        var consumer = new KafkaConsumer<>(Map.<String, Object>of(
                "bootstrap.servers", broker.getBrokersAsString(), "group.id", "dlq-test-" + UUID.randomUUID(),
                "auto.offset.reset", "earliest", "enable.auto.commit", false),
                new StringDeserializer(), new StringDeserializer());
        assertEquals(consumer.partitionsFor(INPUT).size(), consumer.partitionsFor(DLQ).size(),
                "Binder must provision the DLQ with the source partition count");
        consumer.subscribe(List.of(DLQ));
        return consumer;
    }

    private Map<String, ConsumerRecord<String, String>> awaitDeadLetters(KafkaConsumer<String, String> consumer,
                                                                       Set<String> expected) {
        var found = new java.util.HashMap<String, ConsumerRecord<String, String>>();
        long deadline = System.nanoTime() + Duration.ofSeconds(45).toNanos();
        while (found.size() < expected.size() && System.nanoTime() < deadline) {
            for (var record : consumer.poll(Duration.ofMillis(200))) {
                if (expected.contains(record.value())) found.put(record.value(), record);
            }
        }
        assertEquals(expected, found.keySet(), "Failed records must reach the configured DLQ");
        return found;
    }

    private void assertOriginal(ConsumerRecord<String, String> record, String key, String payload) {
        assertNotNull(record);
        assertEquals(DLQ, record.topic());
        assertEquals(key, record.key());
        assertEquals(payload, record.value());
        assertEquals(INPUT, new String(record.headers().lastHeader("x-original-topic").value(), StandardCharsets.UTF_8));
        assertNotNull(record.headers().lastHeader("x-exception-message"));
        assertNotNull(record.headers().lastHeader("x-exception-stacktrace"));
    }

    private void setValidator(Document validator) {
        mongo.executeCommand(new Document("collMod", COLLECTION).append("validator", validator)
                .append("validationLevel", "strict").append("validationAction", "error")).block(WRITE_TIMEOUT);
    }
}
