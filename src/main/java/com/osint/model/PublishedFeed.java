package com.osint.model;

import java.time.Instant;

/** Timeline response metadata; parsing the original publication time belongs to the country service. */
public record PublishedFeed(SourceDefinition observation, Instant publishedAt) { }
