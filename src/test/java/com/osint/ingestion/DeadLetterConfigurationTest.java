package com.osint.ingestion;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.cloud.stream.binder.kafka.properties.KafkaExtendedBindingProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.*;

class DeadLetterConfigurationTest {
    @Test
    void eachCountryUsesItsOwnDlqWithoutNeedingAnExplicitOverride() throws Exception {
        assertDlq(null, null, "eagle-eye.raw-reports.pl.dlq");
        assertDlq("eagle-eye.raw-reports.it", null, "eagle-eye.raw-reports.it.dlq");
    }

    @Test
    void explicitDlqDestinationOverridesTheDerivedCountryDefault() throws Exception {
        assertDlq("eagle-eye.raw-reports.it", "custom-history-errors", "custom-history-errors");
    }

    private void assertDlq(String input, String override, String expected) throws Exception {
        var environment = new MockEnvironment();
        if (input != null) environment.setProperty("EAGLE_EYE_KAFKA_TOPICS", input);
        if (override != null) environment.setProperty("EAGLE_EYE_KAFKA_DLQ_TOPIC", override);
        for (var source : new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"))) {
            environment.getPropertySources().addLast(source);
        }
        var properties = Binder.get(environment)
                .bind("spring.cloud.stream.kafka", KafkaExtendedBindingProperties.class).get();
        var consumer = properties.getExtendedConsumerProperties("rawReports-in-0");
        assertTrue(consumer.isEnableDlq());
        assertEquals(expected, consumer.getDlqName());
    }
}
