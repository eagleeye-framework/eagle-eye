package com.osint.ingestion;

import com.osint.mapper.FeedMapper;
import com.osint.model.RawReport;
import com.osint.service.FeedService;
import java.time.Duration;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Handles a record on the binder thread so completion follows the database write. */
@Slf4j
@Component
public class FeedListener {
    private final FeedService feedService;
    private final JsonMapper jsonMapper;
    private final FeedMapper feedMapper;

    public FeedListener(FeedService feedService, JsonMapper jsonMapper, FeedMapper feedMapper) {
        this.feedService = feedService;
        this.jsonMapper = jsonMapper;
        this.feedMapper = feedMapper;
    }

    @Bean
    public Consumer<Message<String>> rawReports() {
        return message -> {
            RawReport report = extractRawReport(message);
            if (report == null) throw new IllegalArgumentException("Raw report must not be null");
            if (report.messageId() == null) throw new IllegalArgumentException("MessageId is null");
            feedService.storeHistoryFeed(feedMapper.toHistory(report)).block(Duration.ofSeconds(30));
            log.info("Stored report: messageId={}, sourceId={}, nationId={}",
                    report.messageId(), report.sourceId(), report.nationId());
        };
    }

    private RawReport extractRawReport(Message<String> message){
        try{
            return jsonMapper.readValue(message.getPayload(), RawReport.class);
        } catch (JacksonException e) {
            throw new RuntimeException(e);
        }
    }
}
