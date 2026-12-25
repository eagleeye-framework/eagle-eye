package com.osint.wikidata;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Instance-bound settings for the future Wikidata API client. */
@ConfigurationProperties("eagle-eye.wikidata")
public record WikidataProperties(URI endpoint, String userAgent, Duration timeout,
                                  Map<String, String> parameters, String geonamesProperty) { }
