package com.osint.wikipedia;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/** Instance-bound connection and request settings for the Wikipedia API client. */
@ConfigurationProperties("eagle-eye.wikipedia")
public record WikipediaProperties(URI endpoint, String defaultLanguage,
                                  String userAgent, Duration timeout,
                                  Map<String, String> commonParameters,
                                  Map<String, String> searchParameters,
                                  Map<String, String> introductionParameters, DataSize maxInMemorySize,
                                  URI imageInfoEndpoint, Map<String, String> imageInfoParameters) { }
