package com.osint.ingestion;

import com.osint.allnewsapi.AllNewsApiProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "eagle-eye.collection", name = "enabled", havingValue = "true")
@EnableScheduling
@EnableConfigurationProperties(FeedCollectionProperties.class)
public class FeedCollectionConfiguration {
    @Bean
    FeedCollectionJob feedCollectionJob(FeedListener listener, FeedCollectionProperties properties,
                                        AllNewsApiProperties provider) {
        if (provider.apiKey() == null || provider.apiKey().isBlank())
            throw new IllegalStateException("Enabled collection requires ALLNEWS_API_KEY");
        return new FeedCollectionJob(listener, properties);
    }
}
