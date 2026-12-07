package org.tauasa.faux.web;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.util.UriComponentsBuilder;

/**
 * The query strings a page writes. Each keeps the rows the page shows (count,
 * seed, region, real companies, the name filter) and changes only what the link is for.
 * Links are relative to the kind's path, so they work under any context path
 * and behind nginx.
 */
public final class Links {

    private final RowsRequest request;
    private final long seed;

    public Links(RowsRequest request, long seed) {
        this.request = request;
        this.seed = seed;
    }

    /** The parameters that pick the rows, in a fixed order. */
    private Map<String, String> rowParams() {
        Map<String, String> params = new LinkedHashMap<>();
        if (request.kind().usesCount()) {
            params.put("count", String.valueOf(request.count()));
        }
        params.put("seed", String.valueOf(seed));
        if (request.kind().usesRegion()) {
            params.put("region", request.region() == null ? RowsRequest.MIXED : request.region().name());
        }
        if (request.kind().usesReal()) {
            params.put("real", String.valueOf(request.real()));
        }
        if (request.name() != null) {
            params.put("name", request.name());
        }
        Employer employer = request.employer();
        if (employer != null) {
            if (employer.fromPeople()) {
                params.put("employerSeed", String.valueOf(employer.seed()));
            }
            params.put("employer", String.valueOf(employer.position()));
            if (employer.fromPeople()) {
                params.put("employerFrom", employer.from());
                params.put("employerRegion", employer.region() == null ? RowsRequest.MIXED : employer.region().name());
            }
        }
        return params;
    }

    /** The same people, each with their own employer: this page's link without the employer. */
    public String anyEmployer() {
        Map<String, String> params = rowParams();
        params.remove("employerSeed");
        params.remove("employer");
        params.remove("employerFrom");
        params.remove("employerRegion");
        putSort(params, request.sort() == null ? null : request.sort().key(), request.descending());
        params.put("page", "1");
        params.put("size", String.valueOf(request.size()));
        return build(request.kind().path(), params);
    }

    /** This page's rows, sorted and paged as given. */
    public String page(String sort, boolean descending, int page, int size) {
        Map<String, String> params = rowParams();
        putSort(params, sort, descending);
        params.put("page", String.valueOf(page));
        params.put("size", String.valueOf(size));
        return build(request.kind().path(), params);
    }

    /** Every row in another format, sorted as now. */
    public String format(Format format) {
        return build(request.kind().path(), formatParams(format));
    }

    /** The same as {@link #format}, in a zip archive. */
    public String zip(Format format) {
        Map<String, String> params = formatParams(format);
        params.put("zip", "true");
        return build(request.kind().path(), params);
    }

    private Map<String, String> formatParams(Format format) {
        Map<String, String> params = rowParams();
        putSort(params, request.sort() == null ? null : request.sort().key(), request.descending());
        params.put("format", format.param());
        return params;
    }

    /** The same as {@link #format}, as an absolute URL under {@code base}. */
    public String absolute(String base, Format format) {
        return base + "/" + format(format);
    }

    /** The sort and its direction, or neither for the order generated. */
    private static void putSort(Map<String, String> params, String sort, boolean descending) {
        if (sort != null) {
            params.put("sort", sort);
            params.put("dir", descending ? "desc" : "asc");
        }
    }

    private static String build(String path, Map<String, String> params) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath(path);
        params.forEach(builder::queryParam);
        return builder.encode().build().toUriString();
    }
}
