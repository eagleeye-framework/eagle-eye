package com.osint.allnewsapi;

import java.net.URI;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Connection settings; an empty key permits startup without enabling requests. */
@ConfigurationProperties("eagle-eye.allnewsapi")
public record AllNewsApiProperties(URI baseUrl, String apiKey) {
    @Override
    public String toString() {
        return "AllNewsApiProperties[baseUrl=" + baseUrl + ", apiKey=<redacted>]";
    }
}
