package com.osint;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import com.osint.wikipedia.WikipediaProperties;
import com.osint.wikidata.WikidataProperties;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@EnableConfigurationProperties({WikipediaProperties.class, WikidataProperties.class})
@SpringBootApplication
public class EagleEyeApplication {

    public static void main(String[] args) {
        SpringApplication.run(EagleEyeApplication.class, args);
    }
}
