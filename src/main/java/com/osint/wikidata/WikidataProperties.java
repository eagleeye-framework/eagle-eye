package com.osint.wikidata;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/** Instance-bound connection and request settings for the Wikidata API client. */
@ConfigurationProperties("eagle-eye.wikidata")
public record WikidataProperties(URI endpoint, String userAgent, Duration timeout,
                                  Map<String, String> parameters, String geonamesProperty, DataSize maxInMemorySize) { }
