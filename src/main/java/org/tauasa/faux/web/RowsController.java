package org.tauasa.faux.web;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import org.tauasa.faux.model.Person;

import jakarta.servlet.http.HttpServletResponse;

/**
 * The app's routes. Every one is public: the app makes synthetic data for
 * anyone and holds nothing real or stored (SPEC.md, Routes).
 */
@Controller
public class RowsController {

    /** The header that names the seed behind a response's rows. */
    public static final String SEED_HEADER = "X-Faux-Seed";
    private static final String ZIP_TYPE = "application/zip";
    /**
     * On every file, zipped or not: where the data credit is. A zip also holds
     * it as {@link Exporter#NOTICE_NAME}; a bare CSV or JSON has no room for it.
     */
    public static final String NOTICE_LINK = "<https://github.com/tauasa/faux-person-web/blob/main/NOTICE>; rel=\"license\"";

    private static final CacheControl FOREVER = CacheControl.maxAge(java.time.Duration.ofDays(1))
            .cachePublic().immutable();

    private final RowStore store;
    private final FauxWebProperties properties;

    public RowsController(RowStore store, FauxWebProperties properties) {
        this.store = store;
        this.properties = properties;
    }

    /** Public: it only redirects to the People page. */
    @GetMapping("/")
    public String root() {
        return "redirect:/people";
    }

    /** Public: nginx and the deploy smoke test check it, and it reveals nothing. */
    @GetMapping(value = "/health", produces = MediaType.TEXT_PLAIN_VALUE)
    @ResponseBody
    public String health() {
        return "ok";
    }

    /** Public: the app's purpose, synthetic rows for anyone. */
    @GetMapping("/{kind:names|companies|venues|people}")
    public Object rows(@PathVariable("kind") String path, @RequestParam Map<String, String> params,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch,
            HttpServletResponse response) {
        Kind kind = Kind.forPath(path).orElseThrow();
        RowsRequest request = RowsRequest.parse(kind, params, properties);
        // The count says how many pages there are, so a page past the last is
        // refused before anything is generated.
        int pages = Math.max(1, (request.count() + request.size() - 1) / request.size());
        if (kind.usesCount() && request.format() == Format.HTML && request.page() > pages) {
            throw new BadParameterException("page", "page must be from 1 to " + pages);
        }
        boolean seeded = request.seed() != null;
        long seed = seeded ? request.seed() : ThreadLocalRandom.current().nextLong();
        RowsKey.Sorted key = request.sortedKey(seed);

        HttpHeaders headers = new HttpHeaders();
        headers.set(SEED_HEADER, String.valueOf(seed));
        if (seeded) {
            String etag = ETags.of(properties.version(), inputs(request, key));
            headers.setETag(etag);
            headers.setCacheControl(showsAges(request) ? untilMidnight() : FOREVER);
            if (ETags.matches(ifNoneMatch, etag)) {
                return ResponseEntity.status(HttpStatus.NOT_MODIFIED).headers(headers).build();
            }
        } else {
            headers.setCacheControl(CacheControl.noStore());
        }

        if (request.format() != Format.HTML) {
            RowsKey.Body file = new RowsKey.Body(key, request.format(), request.zip());
            byte[] body = store.body(file);
            headers.setContentType(MediaType.parseMediaType(
                    request.zip() ? ZIP_TYPE : request.format().contentType()));
            headers.set(HttpHeaders.CONTENT_DISPOSITION, (request.zip() ? "attachment" : "inline")
                    + "; filename=\"" + file.downloadName() + "\"");
            headers.set(HttpHeaders.LINK, NOTICE_LINK);
            return ResponseEntity.ok().headers(headers).body(body);
        }

        List<?> sorted = store.sorted(key);
        // The name filter can leave fewer rows than the count, and Companies has no count, so the
        // last page is checked again.
        int shownPages = Math.max(1, (sorted.size() + request.size() - 1) / request.size());
        if (request.page() > shownPages) {
            throw new BadParameterException("page", "page must be from 1 to " + shownPages);
        }
        // A row's position, for the company dialog's link to people who work there: a company's
        // among every company on Companies, and a person's among their seed's people on People,
        // which names their employer.
        List<?> generated = kind == Kind.COMPANIES ? Kind.allCompanies(request.real())
                : kind == Kind.PEOPLE ? store.rows(key.rows()) : null;
        PageView view = page(request, seed, sorted, generated);
        headers.forEach((name, values) -> values.forEach(v -> response.addHeader(name, v)));
        return new ModelAndView("rows", Map.of("view", view));
    }

    /** Everything that decides a response's bytes, for its ETag. */
    private static String inputs(RowsRequest request, RowsKey.Sorted key) {
        RowsKey rows = key.rows();
        String common = String.join("|", rows.kind().path(), String.valueOf(rows.count()),
                String.valueOf(rows.seed()), String.valueOf(rows.region()), String.valueOf(rows.real()),
                key.sort(), String.valueOf(key.descending()), request.format().param(),
                String.valueOf(rows.employer()), String.valueOf(key.name()));
        if (request.format() == Format.HTML) {
            String page = common + "|" + request.page() + "|" + request.size();
            // The People page counts ages to today, so its bytes change from day to day.
            return showsAges(request) ? page + "|" + Kind.today() : page;
        }
        return request.zip() ? common + "|zip" : common;
    }

    /** The {@code employerRegion} parameter for a person's employer, or {@code null} for a company. */
    private static String regionParam(Employer employer) {
        if (!employer.fromPeople()) {
            return null;
        }
        return employer.region() == null ? RowsRequest.MIXED : employer.region().name();
    }

    /** The People page shows each person's age today; the downloads don't. */
    private static boolean showsAges(RowsRequest request) {
        return request.kind() == Kind.PEOPLE && request.format() == Format.HTML;
    }

    /**
     * Cached until the next midnight in UTC, when the ages it shows may change,
     * and not immutable, since tomorrow's page differs. At least a second, so a
     * page made just before midnight is still cacheable.
     */
    private static CacheControl untilMidnight() {
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC);
        long seconds = java.time.Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay(now.getZone()))
                .getSeconds();
        return CacheControl.maxAge(java.time.Duration.ofSeconds(Math.max(1, seconds))).cachePublic();
    }

    /**
     * @param generated every company in the data's order, or the people in the order generated,
     *                  to give each row its position, or {@code null} on Names
     */
    private PageView page(RowsRequest request, long seed, List<?> sorted, List<?> generated) {
        Kind kind = request.kind();
        Links links = new Links(request, seed);
        int total = sorted.size();
        int size = request.size();
        int pages = Math.max(1, (total + size - 1) / size);
        int page = request.page(); // checked against the count in rows()
        int from = (page - 1) * size;
        int to = Math.min(total, from + size);

        String sortKey = request.sort() == null ? null : request.sort().key();
        // Judged on every row, not just this page's, so a column doesn't come and go between pages.
        List<Column> columns = kind.shownColumns(sorted);
        List<PageView.Header> headers = new ArrayList<>();
        for (Column column : columns) {
            boolean sortedHere = column.key().equals(sortKey);
            // With no sort (Companies' shuffled order), a click sorts A to Z.
            // A click sorts A to Z, and a second click on the sorted column reverses it.
            boolean nextDescending = sortedHere && !request.descending();
            String arrow = sortedHere ? (request.descending() ? "▼" : "▲") : "";
            String ariaSort = sortedHere ? (request.descending() ? "descending" : "ascending") : "none";
            headers.add(new PageView.Header(column.tableTitle(), links.page(column.key(), nextDescending, 1, size),
                    arrow, ariaSort, Kind.ownScript(column), Kind.centered(column)));
        }

        // Equal rows are the same company, or people with the same employer, so the first one's
        // position names both. When everyone shares one employer, the page names it instead.
        Employer shared = request.employer();
        Map<Object, Integer> positions = new HashMap<>();
        if (generated != null && shared == null) {
            for (int i = 0; i < generated.size(); i++) {
                positions.putIfAbsent(generated.get(i), i + 1);
            }
        }
        List<PageView.Row> cells = new ArrayList<>(to - from);
        for (Object row : sorted.subList(from, to)) {
            Integer position = positions.get(row);
            String place = position == null ? null : String.valueOf(position);
            cells.add(new PageView.Row(columns.stream().map(c -> String.valueOf(c.shownOf(row))).toList(),
                    kind == Kind.COMPANIES ? place : null, kind == Kind.PEOPLE ? place : null));
        }

        List<PageView.PageLink> pageLinks = new ArrayList<>();
        if (page > 1) {
            pageLinks.add(new PageView.PageLink("First", links.page(sortKey, request.descending(), 1, size)));
            pageLinks.add(new PageView.PageLink("Previous", links.page(sortKey, request.descending(), page - 1, size)));
        }
        if (page < pages) {
            pageLinks.add(new PageView.PageLink("Next", links.page(sortKey, request.descending(), page + 1, size)));
            pageLinks.add(new PageView.PageLink("Last", links.page(sortKey, request.descending(), pages, size)));
        }
        List<PageView.Option> sizeLinks = RowsRequest.PAGE_SIZES.stream()
                .map(s -> new PageView.Option(links.page(sortKey, request.descending(), 1, s), String.valueOf(s),
                        s == size))
                .toList();

        PageView.Hiring hiring = null;
        List<PageView.Option> counts = PageView.hiringCounts(properties.maxCount());
        String real = String.valueOf(request.real());
        if (kind == Kind.COMPANIES) {
            hiring = new PageView.Hiring(null, real, counts, Employer.FROM_COMPANIES, null, null);
        } else if (kind == Kind.PEOPLE && shared != null) {
            // Everyone works for the same company: the dialog makes more people for it.
            hiring = new PageView.Hiring(shared.fromPeople() ? String.valueOf(shared.seed()) : null, real, counts,
                    shared.from(),
                    regionParam(shared), String.valueOf(shared.position()));
        } else if (kind == Kind.PEOPLE) {
            // The person clicked names their employer by their position among this seed's people.
            hiring = new PageView.Hiring(String.valueOf(seed), real, counts, Employer.FROM_PEOPLE,
                    request.region() == null ? RowsRequest.MIXED : request.region().name(), null);
        }
        PageView.Table table = new PageView.Table(headers, cells, total == 0 ? 0 : from + 1, to, total, page, pages,
                pageLinks, sizeLinks, hiring);

        PageView.Workplace workplace = null;
        if (request.employer() != null && !sorted.isEmpty()) {
            Employer employer = request.employer();
            String name = ((Person) sorted.get(0)).employer().name();
            workplace = new PageView.Workplace(employer.fromPeople() ? String.valueOf(employer.seed()) : null,
                    String.valueOf(employer.position()),
                    employer.fromPeople() ? employer.from() : null, regionParam(employer), name, links.anyEmployer());
        }
        PageView.Form form = new PageView.Form(kind.path(), request.count(), properties.maxCount(),
                String.valueOf(seed), kind.usesRegion(), PageView.regions(request.region()), kind.usesReal(),
                request.real(), PageView.formats(Format.HTML), sortKey == null ? "" : sortKey,
                request.descending() ? "desc" : "asc", size, workplace, kind.filtersByName(),
                request.name() == null ? "" : request.name(), kind.usesCount(),
                PageView.countOptions(kind, properties.maxCount(), request.count()));

        List<PageView.Download> downloads = new ArrayList<>();
        for (Format format : Format.values()) {
            if (format != Format.HTML) {
                downloads.add(new PageView.Download(format.label(), links.zip(format)));
            }
        }
        String base = ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
        String curl = "curl '" + links.absolute(base, Format.CSV) + "'";

        return new PageView(kind, PageView.tabs(kind), form, table, downloads, curl, null);
    }
}
