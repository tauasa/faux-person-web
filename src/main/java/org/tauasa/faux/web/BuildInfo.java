package org.tauasa.faux.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The version and build the page shows, under the table and in the About
 * dialog, which Maven writes into application.properties.
 */
@Component("buildInfo")
public class BuildInfo {

    public static final String NAME = "faux-person-web";
    public static final String PROJECT_URL = "https://github.com/tauasa/faux-person-web";
    public static final String FAUX_PERSON_URL = "https://github.com/tauasa/faux-person";
    public static final String WEBSITE_URL = "https://tauasa.org";
    public static final String COPYRIGHT = "Copyright (c) 2026 Tauasa Timoteo";
    /** What deploy.yml doesn't override: a build on someone's own machine. */
    static final String LOCAL_BUILD = "local";

    private final String label;
    private final String version;
    private final String buildTime;
    private final String commit;
    private final String fauxPersonVersion;

    public BuildInfo(@Value("${faux.web.build-label:dev}") String label,
            @Value("${faux.web.app-version:dev}") String version,
            @Value("${faux.web.build-time:unknown}") String buildTime,
            @Value("${faux.web.build-id:" + LOCAL_BUILD + "}") String commit,
            @Value("${faux.web.faux-person-version:unknown}") String fauxPersonVersion) {
        this.label = label;
        this.version = built(version, "dev");
        this.buildTime = built(buildTime, "unknown");
        this.commit = built(commit, LOCAL_BUILD);
        this.fauxPersonVersion = built(fauxPersonVersion, "unknown");
    }

    /** A run that skipped Maven's filtering, such as from an IDE, still holds {@code @...@}. */
    private static String built(String value, String fallback) {
        return value == null || value.isBlank() || value.startsWith("@") ? fallback : value;
    }

    /** Such as {@code v1.2.3[20260131-1745]}, the time in UTC. */
    public String label() {
        return label;
    }

    /** This app's version, such as {@code 0.12.0}. */
    public String version() {
        return version;
    }

    /** When Maven built the jar, {@code yyyyMMdd-HHmm} in UTC. */
    public String buildTime() {
        return buildTime;
    }

    /** The commit deploy.yml built, or {@code local}. */
    public String commit() {
        return commit;
    }

    /** The first 7 characters of the commit, or {@code local}. */
    public String shortCommit() {
        return isLocal() ? commit : commit.substring(0, Math.min(7, commit.length()));
    }

    /** The commit's page on GitHub, or {@code null} for a local build. */
    public String commitUrl() {
        return isLocal() || !commit.matches("[0-9a-f]{7,40}") ? null : PROJECT_URL + "/commit/" + commit;
    }

    private boolean isLocal() {
        return LOCAL_BUILD.equals(commit);
    }

    // The constants, for the template.

    public String name() {
        return NAME;
    }

    public String projectUrl() {
        return PROJECT_URL;
    }

    public String fauxPersonUrl() {
        return FAUX_PERSON_URL;
    }

    public String websiteUrl() {
        return WEBSITE_URL;
    }

    public String copyright() {
        return COPYRIGHT;
    }

    /** The faux-person version the jar carries. */
    public String fauxPersonVersion() {
        return fauxPersonVersion;
    }
}
