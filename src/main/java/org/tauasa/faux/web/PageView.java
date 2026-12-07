package org.tauasa.faux.web;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.tauasa.faux.model.Region;

/**
 * Everything the page template shows, worked out here so the template only
 * lays it out. Every string is escaped by Thymeleaf when it's written.
 *
 * @param kind      the kind on screen
 * @param tabs      one per kind
 * @param form      the controls' values
 * @param table     the rows on this page, or {@code null} when there's an error instead
 * @param downloads the same rows in each export format, in a zip archive
 * @param curl      the cURL command for the same rows as CSV, or {@code null}
 * @param error     what was wrong with the request, or {@code null}
 */
public record PageView(Kind kind, List<Tab> tabs, Form form, Table table, List<Download> downloads, String curl,
        String error) {

    public record Tab(String title, String href, boolean active) {
    }

    public record Option(String value, String label, boolean selected) {
    }

    /**
     * @param seed      the seed behind the rows on screen, or empty
     * @param workplace the one company everyone on the page works for, or {@code null}
     * @param usesName  the page offers the name filter
     * @param name      the name filter, or empty
     * @param usesCount the page asks how many rows, and generates them; without it (Companies) the
     *                  page lists every row and its button filters
     * @param counts    the Count select's choices on People, the count asked for selected, or
     *                  {@code null} where Count is a number box (Names)
     */
    public record Form(String action, int count, int maxCount, String seed, boolean usesRegion,
            List<Option> regions, boolean usesReal, boolean real, List<Option> formats, String sort, String dir,
            int size, Workplace workplace, boolean usesName, String name, boolean usesCount, List<Option> counts) {
    }

    /**
     * The company every person on a People page works for, kept by the form so
     * Generate makes more people for it.
     *
     * @param seed     the {@code employerSeed} parameter for a person's employer, or {@code null} for a company
     * @param position the {@code employer} parameter
     * @param from     the {@code employerFrom} parameter for a person's employer, or {@code null} for a company
     * @param region   the {@code employerRegion} parameter for a person's employer, or {@code null}
     * @param name     the company's name, as its rows show it
     * @param clearHref the same people, each with their own employer
     */
    public record Workplace(String seed, String position, String from, String region, String name,
            String clearHref) {
    }

    /**
     * @param arrow     "▲", "▼" or empty: the sorted column's direction
     * @param ownScript the column's cells hold names in their own script, so each
     *                  cell takes its direction from its text: Hebrew, Arabic and
     *                  Persian run right to left
     * @param centered  the column's header and cells are centered, as Age's are
     */
    public record Header(String title, String href, String arrow, String ariaSort, boolean ownScript,
            boolean centered) {
    }

    public record PageLink(String label, String href) {
    }

    /**
     * @param pageLinks First, Previous, Next, Last: those that lead somewhere
     * @param sizeLinks one per page size: its link as {@code value}, the size as {@code label}
     * @param hiring    on the Companies and People pages, what a company dialog needs to make
     *                  people who work for the company; {@code null} on Names
     */
    public record Table(List<Header> headers, List<Row> rows, int from, int to, int total, int page,
            int pages, List<PageLink> pageLinks, List<Option> sizeLinks, Hiring hiring) {
    }

    /**
     * @param cells    the row's values, one per header
     * @param employer a company's position among its seed's companies, or {@code null}
     * @param person   a person's position among their seed's people, so the company dialog
     *                 can name their employer; {@code null} when everyone shares one
     */
    public record Row(List<String> cells, String employer, String person) {
    }

    /**
     * What a company dialog needs to make people who work for the company: on
     * Companies, a row's company; on People, a person's employer.
     *
     * @param employerSeed the seed of the people on the page, or {@code null} on Companies, whose rows need none
     * @param real         whether they're real companies
     * @param counts       the dialog's choices of how many people, the first selected
     * @param from         the {@code employerFrom} parameter: {@code companies} or {@code people}
     * @param region       the {@code employerRegion} parameter for a person's employer, or {@code null}
     * @param position     the {@code employer} parameter when every row shares one company, or
     *                     {@code null} when the row clicked gives it
     */
    public record Hiring(String employerSeed, String real, List<Option> counts, String from, String region,
            String position) {
    }

    /** How many people the dialog offers: those up to the most one request may ask for. */
    public static final List<Integer> HIRING_COUNTS = List.of(10, 25, 50, 100, 250, 500, 1000, 2500, 5000);

    /** {@link #HIRING_COUNTS} up to {@code maxCount}, or just {@code maxCount} when it's under all of them. */
    public static List<Option> hiringCounts(int maxCount) {
        List<Integer> counts = HIRING_COUNTS.stream().filter(c -> c <= maxCount).toList();
        if (counts.isEmpty()) {
            counts = List.of(maxCount);
        }
        int first = counts.get(0);
        return counts.stream().map(c -> new Option(String.valueOf(c), String.format("%,d", c), c == first)).toList();
    }

    /**
     * The People page's Count choices: the company dialog's ({@link #HIRING_COUNTS} up to
     * {@code maxCount}), with {@code current} selected. A count the list doesn't have, from a
     * link, is added in order, so the page still shows what it was asked for.
     */
    public static List<Option> countOptions(int maxCount, int current) {
        java.util.TreeSet<Integer> counts = new java.util.TreeSet<>();
        hiringCounts(maxCount).forEach(o -> counts.add(Integer.parseInt(o.value())));
        counts.add(current);
        return counts.stream().map(c -> new Option(String.valueOf(c), String.format("%,d", c), c == current)).toList();
    }

    /** The Count choices for a kind: People's, or {@code null} where Count is a number box. */
    static List<Option> countOptions(Kind kind, int maxCount, int current) {
        return kind == Kind.PEOPLE ? countOptions(maxCount, current) : null;
    }

    public record Download(String label, String href) {
    }

    /** The tabs, with {@code active} on. */
    public static List<Tab> tabs(Kind active) {
        return Arrays.stream(Kind.values()).map(k -> new Tab(k.title(), k.path(), k == active)).toList();
    }

    /**
     * Mixed, then every faux-person region in alphabetical order of its
     * description. Only the list is sorted: faux-person's own order, which
     * decides who a seed generates, doesn't change. Each shows
     * its description, such as "South Korea", and sends its code, such as
     * {@code ROK}, so links and the cURL command keep the codes.
     */
    public static List<Option> regions(Region selected) {
        List<Option> options = new ArrayList<>();
        options.add(new Option(RowsRequest.MIXED, "Mixed", selected == null));
        java.text.Collator alphabetical = java.text.Collator.getInstance(java.util.Locale.ENGLISH);
        Arrays.stream(Region.values())
                .sorted(java.util.Comparator.comparing(Region::description, alphabetical))
                .forEach(region -> options.add(new Option(region.name(), region.description(), region == selected)));
        return options;
    }

    public static List<Option> formats(Format selected) {
        return Arrays.stream(Format.values()).map(f -> new Option(f.param(), f.label(), f == selected)).toList();
    }

    /** The page for a request that couldn't be used: the controls at their defaults, and the error. */
    public static PageView error(Kind kind, FauxWebProperties properties, String message) {
        Form form = new Form(kind.path(), properties.defaultCount(), properties.maxCount(), "", kind.usesRegion(),
                regions(null), kind.usesReal(), false, formats(Format.HTML),
                kind.defaultSort() == null ? "" : kind.defaultSort().key(), "asc",
                properties.defaultSize(), null, kind.filtersByName(), "", kind.usesCount(),
                countOptions(kind, properties.maxCount(), properties.defaultCount()));
        return new PageView(kind, tabs(kind), form, null, List.of(), null, message);
    }
}
