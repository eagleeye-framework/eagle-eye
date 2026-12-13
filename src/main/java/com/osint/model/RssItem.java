package com.osint.model;

/** An RSS item as received, including the original publication timestamp string. */
public record RssItem(String title, String link, String description, String pubDate, String guid) { }
