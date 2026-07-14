package dev.attilatorok.radar.api.news;

/**
 * Describes how a {@link RssFeedSource} should be fetched and parsed.
 */
public enum FetchType {

    /** Standard RSS / Atom feed – parsed with the Rome library. */
    RSS,

    /** Custom HTML page – parsed with Jsoup (e.g. allampapirkalkulator.hu/hirek). */
    HTML
}

