package com.osint.wikipedia;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Connection settings for the future Wikipedia API client. */
@ConfigurationProperties("eagle-eye.wikipedia")
public record WikipediaProperties(Map<String, URI> endpoints, String defaultLanguage,
                                  String userAgent, Duration timeout,
                                  Map<String, String> commonParameters,
                                  Map<String, String> searchParameters,
                                  Map<String, String> introductionParameters) { }
