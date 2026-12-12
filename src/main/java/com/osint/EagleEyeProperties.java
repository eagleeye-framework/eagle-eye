package com.osint;

import java.util.List;

import com.osint.source.SourceDefinition;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Configuration for the planned raw-item topic and source registry. */
@ConfigurationProperties("eagle-eye")
public record EagleEyeProperties(
        String rawItemTopic,
        @DefaultValue List<SourceDefinition> sources
) {
}
