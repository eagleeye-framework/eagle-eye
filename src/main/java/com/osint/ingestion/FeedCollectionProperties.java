package com.osint.ingestion;

import java.time.Duration;
import java.time.ZoneId;
import java.util.List;

import com.osint.model.FeedSearchRequest;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.scheduling.support.CronExpression;

/** Explicit collection targets; disabled configuration never initiates acquisition. */
@ConfigurationProperties("eagle-eye.collection")
public record FeedCollectionProperties(
        boolean enabled,
        @DefaultValue("0 0 * * * *") String cron,
        @DefaultValue("UTC") String zone,
        @DefaultValue("PT5M") Duration timeout,
        @DefaultValue List<FeedSearchRequest> targets
) {
    public FeedCollectionProperties {
        targets = targets == null ? List.of() : List.copyOf(targets);
        ZoneId.of(zone);
        if (!"-".equals(cron)) CronExpression.parse(cron);
        if (timeout.isNegative() || timeout.isZero()) throw new IllegalArgumentException("Collection timeout must be positive");
        if (enabled && targets.isEmpty()) throw new IllegalArgumentException("Enabled collection requires targets");
        for (var target : targets) {
            if (blank(target.query()) || target.requestedArea() == null || target.requestedArea().scope() == null) {
                throw new IllegalArgumentException("Collection targets require a query and a requested area with scope");
            }
            var area = target.requestedArea();
            switch (area.scope()) {
                case CITY -> {
                    if (blank(area.nationId()) || blank(area.regionId()) || blank(area.cityId()))
                        throw new IllegalArgumentException("City targets require nation, region and city IDs");
                }
                case REGION -> {
                    if (blank(area.nationId()) || blank(area.regionId()))
                        throw new IllegalArgumentException("Region targets require nation and region IDs");
                }
                case NATION -> {
                    if (blank(area.nationId())) throw new IllegalArgumentException("Nation targets require a nation ID");
                }
                case GLOBAL -> { }
            }
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
