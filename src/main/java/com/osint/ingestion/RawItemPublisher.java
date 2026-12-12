package com.osint.ingestion;

/** Handoff boundary for raw items; deliberately has no implementation or Spring wiring. */
public interface RawItemPublisher {

    void publish(RawSourceItem item);
}
