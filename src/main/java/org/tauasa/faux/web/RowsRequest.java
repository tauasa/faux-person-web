package org.tauasa.faux.web;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.tauasa.faux.model.Region;

/**
 * One request's parameters, checked. Parameters that don't apply to the kind
 * are ignored without being checked, as faux-person-fx ignores controls that
 * don't apply to a tab.
 *
 * @param kind       what to generate
 * @param count      how many rows, or 0 on Companies, which shows every company
 * @param seed       the seed given, or {@code null} to choose one
 * @param region     one region, or {@code null} for mixed
 * @param real       real employer names and domains
 * @param format     the output format
 * @param zip        the file inside a zip archive. Every format but HTML
 * @param sort       the column to sort by, or {@code null} for the order generated
 * @param descending sort Z to A
 * @param page       the page to show, from 1. HTML only
 * @param size       rows per page. HTML only
 * @param employer   the one company every person works for, or {@code null}. People only
 * @param name       only rows whose name starts with this, any case, or {@code null} for every row.
 *                   Companies only
 */
public record RowsRequest(Kind kind, int count, Long seed, Region region, boolean real, Format format,
        boolean zip, Column sort, boolean descending, int page, int size, Employer employer, String name) {

    /** The page sizes the page offers, in order. */
    public static final List<Integer> PAGE_SIZES = List.of(25, 50, 100, 250);
    public static final String MIXED = "MIXED";
    /** The longest {@code name} filter taken: longer than any company's name. */
    public static final int MAX_NAME = 100;

    /**
     * Reads a request's query parameters.
     *
     * @throws BadParameterException naming the first parameter that can't be used
     */
    public static RowsRequest parse(Kind kind, Map<String, String> params, FauxWebProperties properties) {
        int count = kind.usesCount() ? count(params.get("count"), properties) : 0;
        Long seed = seed(params.get("seed"));
        Region region = kind.usesRegion() ? region(params.get("region")) : null;
        boolean real = kind.usesReal() && bool("real", params.get("real"));
        Format format = format(params.get("format"));
        boolean zip = format != Format.HTML && bool("zip", params.get("zip"));
        Column sort = sort(kind, params.get("sort"));
        boolean descending = descending(params.get("dir"));
        int page = 1;
        int size = properties.defaultSize();
        if (format == Format.HTML) {
            page = page(params.get("page"));
            size = size(params.get("size"), properties);
        }
        Employer employer = kind.usesEmployer()
                ? employer(params.get("employerSeed"), params.get("employer"), params.get("employerFrom"),
                        params.get("employerRegion"), properties)
                : null;
        String name = kind.filtersByName() ? name(params.get("name")) : null;
        return new RowsRequest(kind, count, seed, region, real, format, zip, sort, descending, page, size, employer,
                name);
    }

    /** The rows key, with the seed given or chosen. */
    public RowsKey.Sorted sortedKey(long chosenSeed) {
        return new RowsKey.Sorted(new RowsKey(kind, count, chosenSeed, region, real, employer),
                sort == null ? null : sort.key(), descending, name);
    }

    /** The name filter, stripped, or {@code null} when blank. */
    private static String name(String value) {
        if (blank(value)) {
            return null;
        }
        String name = value.strip();
        if (name.length() > MAX_NAME) {
            throw new BadParameterException("name", "name must be at most " + MAX_NAME + " characters");
        }
        return name;
    }

    /**
     * A company is {@code employer}, its position among every company, or with
     * {@code employerFrom=people}, the employer of the person at that position
     * among the people of {@code employerSeed} and {@code employerRegion}, which
     * needs both. A position past the last company, or past the most rows one
     * request can show, can't be on a page, so it's refused before anything is
     * generated. {@code employerSeed} and {@code employerRegion} go only with
     * people, and {@code employerFrom} means nothing without {@code employer}.
     */
    private static Employer employer(String seedValue, String positionValue, String fromValue, String regionValue,
            FauxWebProperties properties) {
        boolean fromPeople = employerFrom(fromValue);
        if (!blank(regionValue) && !fromPeople) {
            throw new BadParameterException("employerRegion", "employerRegion must be given only with employerFrom="
                    + Employer.FROM_PEOPLE);
        }
        Region region;
        try {
            region = region(regionValue);
        } catch (BadParameterException e) {
            throw new BadParameterException("employerRegion", e.getMessage().replaceFirst("^region", "employerRegion"));
        }
        if (!fromPeople) {
            if (!blank(seedValue)) {
                // Before 1.4.0 it named a seed's generated companies: refused, so an old link doesn't
                // quietly name another company.
                throw new BadParameterException("employerSeed", "employerSeed must be given only with employerFrom="
                        + Employer.FROM_PEOPLE);
            }
            if (blank(positionValue)) {
                if (!blank(fromValue)) {
                    throw new BadParameterException("employerFrom", "employerFrom must be given with employer");
                }
                return null;
            }
            return new Employer(position(positionValue, Kind.allCompanies(false).size()));
        }
        if (blank(seedValue) && blank(positionValue)) {
            throw new BadParameterException("employerFrom", "employerFrom must be given with employerSeed and employer");
        }
        Employer person = employer(seedValue, positionValue, properties);
        return new Employer(person.seed(), person.position(), true, region);
    }

    private static int position(String value, int last) {
        String message = "employer must be a whole number from 1 to " + last;
        if (blank(value)) {
            throw new BadParameterException("employer", message);
        }
        try {
            int position = Integer.parseInt(value.strip());
            if (position < 1 || position > last) {
                throw new BadParameterException("employer", message);
            }
            return position;
        } catch (NumberFormatException e) {
            throw new BadParameterException("employer", message);
        }
    }

    private static boolean employerFrom(String value) {
        if (blank(value) || value.strip().equalsIgnoreCase(Employer.FROM_COMPANIES)) {
            return false;
        }
        if (value.strip().equalsIgnoreCase(Employer.FROM_PEOPLE)) {
            return true;
        }
        throw new BadParameterException("employerFrom",
                "employerFrom must be " + Employer.FROM_COMPANIES + " or " + Employer.FROM_PEOPLE);
    }

    private static Employer employer(String seedValue, String positionValue, FauxWebProperties properties) {
        if (blank(seedValue)) {
            throw new BadParameterException("employerSeed", "employerSeed must be given with employer");
        }
        long employerSeed;
        try {
            employerSeed = Long.parseLong(seedValue.strip());
        } catch (NumberFormatException e) {
            throw new BadParameterException("employerSeed",
                    "employerSeed must be a whole number from " + Long.MIN_VALUE + " to " + Long.MAX_VALUE);
        }
        return new Employer(employerSeed, position(positionValue, properties.maxCount()), true, null);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static int count(String value, FauxWebProperties properties) {
        if (blank(value)) {
            return properties.defaultCount();
        }
        String message = "count must be a whole number from 1 to " + properties.maxCount();
        try {
            int count = Integer.parseInt(value.strip());
            if (count < 1 || count > properties.maxCount()) {
                throw new BadParameterException("count", message);
            }
            return count;
        } catch (NumberFormatException e) {
            throw new BadParameterException("count", message);
        }
    }

    private static Long seed(String value) {
        if (blank(value)) {
            return null;
        }
        try {
            return Long.parseLong(value.strip());
        } catch (NumberFormatException e) {
            throw new BadParameterException("seed",
                    "seed must be a whole number from " + Long.MIN_VALUE + " to " + Long.MAX_VALUE);
        }
    }

    private static Region region(String value) {
        if (blank(value) || value.strip().equalsIgnoreCase(MIXED)) {
            return null;
        }
        try {
            return Region.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadParameterException("region", "region must be " + MIXED + " or one of: "
                    + Arrays.stream(Region.values()).map(Enum::name).collect(Collectors.joining(", ")));
        }
    }

    private static boolean bool(String name, String value) {
        if (blank(value) || value.strip().equalsIgnoreCase("false")) {
            return false;
        }
        if (value.strip().equalsIgnoreCase("true")) {
            return true;
        }
        throw new BadParameterException(name, name + " must be true or false");
    }

    private static Format format(String value) {
        if (blank(value)) {
            return Format.HTML;
        }
        return Format.forParam(value).orElseThrow(() -> new BadParameterException("format",
                "format must be one of: " + Arrays.stream(Format.values()).map(Format::param)
                        .collect(Collectors.joining(", "))));
    }

    private static Column sort(Kind kind, String value) {
        if (blank(value)) {
            return kind.defaultSort();
        }
        return kind.column(value.strip()).orElseThrow(() -> new BadParameterException("sort",
                "sort must be one of: " + kind.columns().stream().map(Column::key)
                        .collect(Collectors.joining(", "))));
    }

    private static boolean descending(String value) {
        if (blank(value) || value.strip().equalsIgnoreCase("asc")) {
            return false;
        }
        if (value.strip().equalsIgnoreCase("desc")) {
            return true;
        }
        throw new BadParameterException("dir", "dir must be asc or desc");
    }

    private static int page(String value) {
        if (blank(value)) {
            return 1;
        }
        try {
            int page = Integer.parseInt(value.strip());
            if (page >= 1) {
                return page;
            }
        } catch (NumberFormatException e) {
            // falls through to the message
        }
        throw new BadParameterException("page", "page must be a whole number, 1 or more");
    }

    private static int size(String value, FauxWebProperties properties) {
        if (blank(value)) {
            return properties.defaultSize();
        }
        try {
            int size = Integer.parseInt(value.strip());
            if (PAGE_SIZES.contains(size)) {
                return size;
            }
        } catch (NumberFormatException e) {
            // falls through to the message
        }
        throw new BadParameterException("size", "size must be one of: "
                + PAGE_SIZES.stream().map(String::valueOf).collect(Collectors.joining(", ")));
    }
}
