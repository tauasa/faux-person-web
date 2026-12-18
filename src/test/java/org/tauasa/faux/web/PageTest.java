package org.tauasa.faux.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class PageTest extends HttpTest {

    private static final Pattern ROW = Pattern.compile("<tr[^>]*>\\s*((?:<td[^>]*>[^<]*</td>\\s*)+)</tr>");
    private static final Pattern CELL = Pattern.compile("<td[^>]*>([^<]*)</td>");

    /** The table's body rows, each as its cells. */
    private static List<List<String>> rows(String html) {
        List<List<String>> rows = new ArrayList<>();
        Matcher row = ROW.matcher(html);
        while (row.find()) {
            List<String> cells = new ArrayList<>();
            Matcher cell = CELL.matcher(row.group(1));
            while (cell.find()) {
                cells.add(cell.group(1).replace("&#39;", "'").replace("&amp;", "&"));
            }
            rows.add(cells);
        }
        return rows;
    }

    @Test
    void thePageShowsTheSeedItUsedAndEveryLinkKeepsIt() {
        String html = get("/people?count=120").body();
        Matcher seed = Pattern.compile("<code id=\"shown-seed\">(-?\\d+)</code>").matcher(html);
        assertTrue(seed.find(), "the seed is shown");
        String chosen = seed.group(1);
        assertTrue(html.contains("name=\"seed\"") && html.contains("value=\"" + chosen + "\""),
                "the seed box holds it, as faux-person-fx does");
        Matcher links = Pattern.compile("href=\"(people\\?[^\"]+)\"").matcher(html);
        int count = 0;
        while (links.find()) {
            assertTrue(links.group(1).contains("seed=" + chosen), links.group(1));
            count++;
        }
        assertTrue(count > 20, "headers, pages, sizes and exports all link: " + count);
    }

    @Test
    void pagesHoldTheRightSliceOfTheSortedRows() {
        String csv = get("/names?count=120&seed=5&format=csv&sort=firstName&dir=desc").body();
        List<String> all = Arrays.asList(csv.split("\r\n")).subList(1, 121);

        List<List<String>> page2 = rows(get("/names?count=120&seed=5&sort=firstName&dir=desc&page=2&size=50").body());
        assertEquals(50, page2.size());
        for (int i = 0; i < 50; i++) {
            assertEquals(all.get(50 + i), String.join(",", page2.get(i)));
        }
        List<List<String>> last = rows(get("/names?count=120&seed=5&sort=firstName&dir=desc&page=3&size=50").body());
        assertEquals(20, last.size(), "the last page holds what's left");
        assertEquals(all.get(119), String.join(",", last.get(19)));
    }

    /** The shipped settings: 100 rows, 25 to a page, 5,000 at most. */
    @Test
    void aPageOpensOnTwentyFiveOfAHundredRows() {
        String html = get("/people").body();
        assertEquals(25, rows(html).size());
        assertTrue(html.contains("Page 1 of 4"), "100 rows");
        assertTrue(Pattern.compile("class=\"active\"[^>]*>25</a>").matcher(html).find(), "25 is marked");
        assertTrue(html.contains("<option value=\"5000\">5,000</option>"), "the Count select's largest");
        assertEquals(200, get("/people?count=5000&seed=1").statusCode());
        assertEquals(400, get("/people?count=5001&seed=1").statusCode());
    }

    @Test
    void pageLinksAreAboveAndBelowTheTableAndRowsPerPageComesFirstBelow() {
        String html = get("/names?count=120&seed=5&page=2&size=50").body();
        String above = html.substring(html.indexOf("class=\"summary\""), html.indexOf("<table>"));
        String below = html.substring(html.indexOf("</table>"), html.indexOf("class=\"exports\""));
        for (String part : List.of(above, below)) {
            for (String label : List.of("First", "Previous", "Next", "Last")) {
                assertTrue(part.contains(">" + label + "</a>"), label + " in " + part);
            }
        }
        int range = above.indexOf("class=\"range\"");
        assertTrue(above.indexOf("shown-seed") < range && range < above.indexOf(">First</a>"),
                "seed, then rows, then page links");
        int sizes = below.indexOf("Rows per page:");
        assertTrue(sizes >= 0 && sizes < below.indexOf(">First</a>"), "rows per page, then page links");
    }

    @Test
    void thePageNumberAndLinksAreTheSameAboveAndBelowTheTable() {
        for (String query : List.of("count=120&seed=5&page=2&size=50", "count=5&seed=5")) {
            String html = get("/names?" + query).body();
            List<String> pagers = Pattern.compile("<nav class=\"pages\"[^>]*>(.*?)</nav>", Pattern.DOTALL)
                    .matcher(html).results().map(m -> m.group(1).replaceAll("\\s+", " ")).toList();
            assertEquals(2, pagers.size(), query);
            assertEquals(pagers.get(0), pagers.get(1), query);
            assertTrue(pagers.get(0).contains(query.contains("page=2") ? "Page 2 of 3" : "Page 1 of 1"),
                    pagers.get(0));
        }
    }

    @Test
    void thePageAndItsErrorPageHaveTheSiteHeaderAndFooter() {
        assertEquals(200, get("/people?count=5&seed=1").statusCode());
        assertEquals(400, get("/people?count=0").statusCode());
        for (String path : List.of("/people?count=5&seed=1", "/people?count=0")) {
            String html = get(path).body();
            String header = between(html, "<header class=\"site-header\">", "</header>");
            for (String link : List.of("https://tauasa.org/", "https://tauasa.org/#home",
                    "https://tauasa.org/#projects", "https://tauasa.org/#about")) {
                assertTrue(header.contains("href=\"" + link + "\""), link + " on " + path);
            }
            String footer = between(html, "<footer class=\"site-footer\">", "</footer>");
            assertTrue(footer.contains("Tauasa Timoteo"), footer);
            for (String name : List.of("GitHub", "LinkedIn", "YouTube", "Instagram", "Facebook")) {
                assertTrue(footer.contains("aria-label=\"" + name + "\""), name + " on " + path);
            }
            assertFalse(Pattern.compile("<script>|style=\"|onclick=").matcher(html).find(), path);
        }
    }

    @Test
    void thePageAndItsErrorPageCreditTheData() {
        for (String path : List.of("/people?count=5&seed=1", "/people?count=0")) {
            String html = get(path).body();
            String credit = between(html, "<span class=\"credit\" id=\"data-credit\">", "</span>");
            // GeoNames is CC BY 4.0: it asks for the credit, the license and the changes made.
            assertTrue(credit.contains("GeoNames") && credit.contains("https://creativecommons.org/licenses/by/4.0/"),
                    path + ": " + credit);
            assertTrue(credit.contains("sampled per state") && credit.contains("one postal code per street"),
                    path + ": CC BY asks that changes be noted: " + credit);
            assertTrue(credit.contains("Wikidata") && credit.contains("TIGER/Line"), path + ": " + credit);
        }
    }

    @Test
    void thePageAndItsErrorPageShowTheVersionAndWhenItWasBuilt() throws IOException {
        Matcher pom = Pattern.compile("<artifactId>faux-person-web</artifactId>\\s*<version>([^<]+)</version>")
                .matcher(Files.readString(Path.of("pom.xml")));
        assertTrue(pom.find(), "the pom's version");
        for (String path : List.of("/people?count=5&seed=1", "/people?count=0")) {
            String line = between(get(path).body(), "<p class=\"build\">", "</p>").replaceAll("<[^>]*>", "");
            // Only the version and build, with no label in front.
            Matcher shown = Pattern.compile("v([^\\s\\[]+)\\[(\\d{8}-\\d{4})\\]").matcher(line);
            assertTrue(shown.matches(), line);
            assertEquals(pom.group(1), shown.group(1), path);
            // The page's bytes hold the build time, so the version in every ETag must too.
            assertTrue(environment.getProperty("faux.web.version").endsWith("+" + shown.group(2)), path);
        }
    }

    /** As faux-person-fx's Help > About, opened from the version under the panel. */
    @Test
    void thePageAndItsErrorPageHaveAnAboutDialog() throws IOException {
        Matcher pom = Pattern.compile("<artifactId>faux-person-web</artifactId>\\s*<version>([^<]+)</version>")
                .matcher(Files.readString(Path.of("pom.xml")));
        assertTrue(pom.find(), "the pom's version");
        Matcher fauxPerson = Pattern.compile("<faux-person.version>([^<]+)</faux-person.version>")
                .matcher(Files.readString(Path.of("pom.xml")));
        assertTrue(fauxPerson.find(), "the pom's faux-person version");
        for (String path : List.of("/people?count=5&seed=1", "/people?count=0", "/companies?count=5&seed=1")) {
            String html = get(path).body();
            assertTrue(html.contains("<span id=\"build-label\">"), path + ": the script turns it into a button");
            String about = between(html, "<dialog id=\"about-dialog\"", "</dialog>");
            assertTrue(about.contains("aria-labelledby=\"about-dialog-title\""), path);
            assertTrue(about.contains("<h2 id=\"about-dialog-title\">faux-person-web</h2>"), path);
            assertTrue(about.contains("<dd id=\"about-version\">" + pom.group(1) + "</dd>"), path + ": the version");
            assertTrue(Pattern.compile("<dd id=\"about-built\">\\d{8}-\\d{4} UTC</dd>").matcher(about).find(),
                    path + ": when it was built");
            assertTrue(about.contains("<dd id=\"about-commit\">"), path);
            for (String link : List.of("https://github.com/tauasa/faux-person-web", "https://github.com/tauasa/faux-person",
                    "https://tauasa.org")) {
                assertTrue(about.contains("href=\"" + link + "\""), path + ": " + link);
            }
            assertTrue(about.contains("MIT License. Copyright (c) 2026 Tauasa Timoteo."), path);
            String builtWith = between(about, "<p id=\"about-built-with\">", "</p>").replaceAll("<[^>]*>", "")
                    .replaceAll("\\s+", " ");
            assertTrue(builtWith.contains("faux-person " + fauxPerson.group(1) + " (MIT"), builtWith);
            for (String part : List.of("Spring Boot", "Apache Tomcat", "Thymeleaf", "Caffeine", "Apache License 2.0",
                    "Logback (EPL 2.0 or LGPL 2.1)", "SLF4J (MIT License)", "Jakarta Annotations")) {
                assertTrue(builtWith.contains(part), part + " in " + builtWith);
            }
            String data = between(about, "<p id=\"about-data\">", "</p>").replaceAll("\\s+", " ");
            assertTrue(data.contains("GeoNames") && data.contains("creativecommons.org/licenses/by/4.0")
                    && data.contains("one postal code per street") && data.contains("TIGER/Line"), data);
            assertTrue(about.contains("<button type=\"button\" id=\"about-close\">Close</button>"), path);
            assertFalse(about.contains("<form"), path + ": it changes nothing");
        }
    }

    /** Hidden until the script finds it can use the clipboard, so nobody gets a button that does nothing. */
    @Test
    void theCopyIconFollowsTheSeedAndStartsHidden() {
        String html = get("/people?count=5&seed=1").body();
        assertTrue(Pattern.compile("<code id=\"shown-seed\">1</code>\\s*<button type=\"button\" id=\"copy-seed\"[^>]* hidden")
                .matcher(html).find(), "right after the seed, hidden");
        assertTrue(Pattern.compile("id=\"copy-seed\"[^>]* aria-label=\"Copy seed\"").matcher(html).find(), "named");
        assertTrue(html.contains("id=\"seed-copied\" role=\"status\""), "the script needs it, to announce the copy");
        assertFalse(get("/people?count=0").body().contains("copy-seed"), "no seed to copy on the error page");
    }

    @Test
    void thePageOffersEveryFormatOnceInAZip() {
        String html = get("/people?count=5&seed=1").body();
        assertTrue(html.contains("type=\"checkbox\" name=\"zip\" id=\"zip\" value=\"true\" checked"),
                "an option on the form, ticked, so a file comes with its data credit");
        for (String format : List.of("csv", "psv", "tsv", "json")) {
            assertTrue(html.contains("format=" + format + "&amp;zip=true\""), format);
            assertFalse(html.contains("format=" + format + "\""), format + " has no unzipped button");
        }
        assertEquals(4, html.split("class=\"pill\"", -1).length - 1, "one row of buttons");
        assertTrue(html.contains("aria-label=\"CSV, zipped\""), "said to screen readers");
        assertTrue(html.contains("<select name=\"format\" id=\"format\">"), "the script turns Zip off for HTML by it");
    }

    private static String between(String html, String start, String end) {
        int from = html.indexOf(start);
        assertTrue(from >= 0, start);
        return html.substring(from, html.indexOf(end, from));
    }

    @Test
    void aHeaderSortsAToZThenReversesOnASecondClick() {
        String shuffled = get("/companies?seed=2").body();
        assertFalse(shuffled.contains("aria-sort=\"ascending\"") || shuffled.contains("aria-sort=\"descending\""),
                "Companies opens shuffled, with no column sorted");
        assertTrue(shuffled.contains("sort=name&amp;dir=asc"), "a click sorts A to Z");
        String html = get("/companies?seed=2&sort=name").body();
        assertTrue(html.contains("aria-sort=\"ascending\""), "sorted by Name, A to Z");
        assertTrue(html.contains("sort=name&amp;dir=desc"), "Name's link now reverses it");
        assertTrue(html.contains("sort=city&amp;dir=asc"), "another column starts A to Z");

        List<List<String>> rows = rows(get("/companies?seed=2&sort=state&dir=desc&size=50").body());
        for (int i = 1; i < rows.size(); i++) {
            assertTrue(Column.VALUE_ORDER.compare(rows.get(i - 1).get(2), rows.get(i).get(2)) >= 0);
        }
    }

    /**
     * The table says DOB, then Age in whole years today, and Region's description;
     * the downloads keep "Date of birth", no Age, and the Region code.
     */
    @Test
    void peopleShowDobAgeAndRegionDescriptionsWhileDownloadsKeepTheirColumns() {
        java.time.Clock fixed = java.time.Clock.fixed(java.time.Instant.parse("2026-06-15T12:00:00Z"),
                java.time.ZoneOffset.UTC);
        Kind.todayClock(fixed);
        try {
            String html = get("/people?count=20&seed=4&region=ROK").body();
            List<String> heads = Pattern.compile("<th[^>]*>\\s*<a[^>]*><span>([^<]+)</span>").matcher(html)
                    .results().map(m -> m.group(1)).toList();
            int dob = heads.indexOf("DOB");
            assertTrue(dob >= 0 && "Age".equals(heads.get(dob + 1)), "Age right after DOB: " + heads);
            assertFalse(heads.contains("Date of birth"), heads.toString());
            int region = heads.indexOf("Region");
            for (List<String> row : rows(html)) {
                assertEquals("South Korea", row.get(region));
                java.time.LocalDate born = java.time.LocalDate.parse(row.get(dob));
                assertEquals(String.valueOf(java.time.Period.between(born, java.time.LocalDate.of(2026, 6, 15)).getYears()),
                        row.get(dob + 1), "age on the fixed today");
            }
            String csv = get("/people?count=20&seed=4&region=ROK&format=csv").body();
            String header = csv.substring(0, csv.indexOf("\r\n"));
            assertTrue(header.contains(",Region,Date of birth,Email,"), header);
            assertFalse(header.contains("Age") || header.contains("DOB"), header);
            assertTrue(csv.contains(",ROK,"), "the download keeps the code");
            String json = get("/people?count=1&seed=4&format=json").body();
            assertTrue(json.contains("\"dateOfBirth\"") && !json.contains("\"age\""), json);
        } finally {
            Kind.todayClock(java.time.Clock.systemUTC());
        }
    }

    /** Age's header and every Age cell are centered; no other column is. */
    @Test
    void onlyTheAgeColumnIsCentered() {
        String html = get("/people?count=20&seed=4").body();
        List<String> centeredHeaders = Pattern.compile("<th[^>]*class=\"center\"[^>]*>\\s*<a[^>]*><span>([^<]+)</span>")
                .matcher(html).results().map(m -> m.group(1)).toList();
        assertEquals(List.of("Age"), centeredHeaders);
        String body = between(html, "<tbody>", "</tbody>");
        long centeredCells = Pattern.compile("<td[^>]*class=\"center\"").matcher(body).results().count();
        assertEquals(rows(html).size(), centeredCells, "one centered cell a row: its age");
        for (String other : List.of("/companies?count=5&seed=1", "/names?count=5&seed=1")) {
            assertFalse(get(other).body().contains("class=\"center\""), other);
        }
    }

    /** A page's ages are counted to today, so its ETag changes with the date and it's cached until midnight. */
    @Test
    void thePeoplePageChangesItsETagEachDayAndCachesOnlyUntilMidnight() {
        try {
            Kind.todayClock(java.time.Clock.fixed(java.time.Instant.parse("2026-06-15T12:00:00Z"), java.time.ZoneOffset.UTC));
            var first = get("/people?count=5&seed=8");
            Kind.todayClock(java.time.Clock.fixed(java.time.Instant.parse("2026-06-16T12:00:00Z"), java.time.ZoneOffset.UTC));
            var next = get("/people?count=5&seed=8");
            assertNotEquals(first.headers().firstValue("ETag").orElseThrow(), next.headers().firstValue("ETag").orElseThrow());
            String cache = next.headers().firstValue("Cache-Control").orElseThrow();
            assertFalse(cache.contains("immutable"), cache);
            long maxAge = Long.parseLong(cache.replaceAll(".*max-age=(\\d+).*", "$1"));
            assertTrue(maxAge >= 1 && maxAge <= 86_400, cache);

            var csvFirst = get("/people?count=5&seed=8&format=csv");
            Kind.todayClock(java.time.Clock.fixed(java.time.Instant.parse("2026-06-17T12:00:00Z"), java.time.ZoneOffset.UTC));
            var csvNext = get("/people?count=5&seed=8&format=csv");
            assertEquals(csvFirst.headers().firstValue("ETag").orElseThrow(), csvNext.headers().firstValue("ETag").orElseThrow(),
                    "a download has no ages, so it's the same file on any day");
            assertTrue(csvNext.headers().firstValue("Cache-Control").orElseThrow().contains("immutable"));
        } finally {
            Kind.todayClock(java.time.Clock.systemUTC());
        }
    }

    @Test
    void nativeNameIsLeftOffThePageWhenNoRowHasOne() {
        String html = get("/people?count=30&seed=3&region=WESTERN").body();
        assertFalse(html.contains(">Native name<"), "Western names have no native script");
        assertEquals(19, rows(html).get(0).size(), "every column but Native name, Age included");
        String csv = get("/people?count=30&seed=3&region=WESTERN&format=csv").body();
        assertTrue(csv.startsWith("First name,Last name,Native name,"), "downloads keep every column");
    }

    @Test
    void nativeNamesTakeTheirDirectionFromTheirText() {
        String html = get("/names?count=30&seed=3&region=HEB").body();
        assertTrue(html.contains(">Native name<"), "Hebrew names have one");
        Matcher cell = Pattern.compile("<td dir=\"auto\">([^<]*)</td>").matcher(html);
        assertTrue(cell.find(), "the native-name cells carry dir=auto");
        assertTrue(cell.group(1).isEmpty() || cell.group(1).matches(".*[\\u0590-\\u05FF].*"), cell.group(1));
        assertEquals(rows(html).size(), html.split("<td dir=\"auto\">").length - 1,
                "one per row, and only in that column");
    }

    /** People read the names; links and the cURL command keep the codes. */
    @Test
    void regionOptionsShowDescriptionsAndSendCodes() {
        String html = get("/people?count=5&seed=1&region=ROK").body();
        String select = between(html, "<select name=\"region\">", "</select>");
        List<String> options = Pattern.compile("<option value=\"([A-Z]+)\"[^>]*>([^<]+)</option>").matcher(select)
                .results().map(m -> m.group(1) + "=" + m.group(2)).toList();
        assertEquals(List.of("MIXED=Mixed", "ASIA=Asia", "BRA=Brazil", "CAF=Central Africa", "FIN=Finland",
                "FRA=France", "GRC=Greece", "IRN=Iran", "HEB=Israel", "JPN=Japan", "MEX=Mexico", "NAF=North Africa",
                "NOR=Norway", "PSE=Palestine", "PHL=Philippines", "PRT=Portugal", "RUS=Russia/CCCP",
                "SAF=Southern Africa", "ROK=South Korea", "ESP=Spain", "SWE=Sweden", "THA=Thailand",
                "GBR=United Kingdom", "VNM=Vietnam", "WESTERN=Western"), options,
                "Mixed first, then every region in alphabetical order of its description");
        assertEquals(org.tauasa.faux.model.Region.values().length + 1, options.size(), "every region, once");
        assertTrue(select.contains("<option value=\"ROK\" selected=\"selected\">South Korea</option>"), select);
        assertTrue(select.contains("<option value=\"HEB\">Israel</option>"), select);
        assertTrue(html.contains("region=ROK"), "links keep the code");
    }

    @Test
    void regionAndRealCompaniesShowOnlyWhereTheyApply() {
        String names = get("/names?count=5&seed=1").body();
        String companies = get("/companies?count=5&seed=1").body();
        String people = get("/people?count=5&seed=1").body();
        assertTrue(names.contains("name=\"region\""));
        assertFalse(names.contains("name=\"real\""));
        assertFalse(companies.contains("name=\"region\""));
        assertTrue(companies.contains("name=\"real\""));
        assertTrue(people.contains("name=\"region\""));
        assertTrue(people.contains("name=\"real\""));
    }

    /** The dialog's Generate makes people from these: the page's real setting, and the row clicked. */
    @Test
    void eachCompanyRowCarriesWhatMakesPeopleWhoWorkThere() {
        String html = get("/companies?seed=2&real=true&sort=city&dir=desc&page=2&size=25").body();
        String dialog = between(html, "<dialog id=\"company-dialog\"", "</dialog>");
        assertTrue(dialog.contains("<form method=\"get\" action=\"people\">"), "a plain GET to the People page");
        assertFalse(dialog.contains("employerSeed"), "a company needs no seed");
        assertTrue(dialog.contains("<input type=\"hidden\" name=\"employer\" id=\"company-employer\" value=\"\">")
                && dialog.contains("<input type=\"hidden\" name=\"real\" value=\"true\">"), dialog);
        assertTrue(Pattern.compile("<label>Generate\\s*<select name=\"count\">.*</select>\\s*People</label>",
                Pattern.DOTALL).matcher(dialog).find(), "reads Generate <select> People");
        List<String> counts = Pattern.compile("<option value=\"(\\d+)\"").matcher(dialog).results()
                .map(m -> m.group(1)).toList();
        assertEquals(List.of("10", "25", "50", "100", "250", "500", "1000", "2500", "5000"), counts,
                "up to the most one request may ask for");
        assertTrue(dialog.contains("<option value=\"10\" selected=\"selected\">10</option>"), "10 to start");
        assertTrue(dialog.indexOf(">Generate</button>") < dialog.indexOf(">Close</button>"),
                "Generate, then Close");
        assertTrue(dialog.contains("<button type=\"button\" id=\"company-close\">"), "Close submits nothing");
        List<String> positions = Pattern.compile("<tr data-employer=\"(\\d+)\">").matcher(html).results()
                .map(m -> m.group(1)).toList();
        List<List<String>> rows = rows(html);
        assertEquals(rows.size(), positions.size(), "one per row");
        // Each position names the company in that row, among every company in the data's order.
        List<?> all = Kind.allCompanies(true);
        for (int i = 0; i < rows.size(); i++) {
            Object company = all.get(Integer.parseInt(positions.get(i)) - 1);
            assertEquals(String.valueOf(Kind.COMPANIES.columns().get(0).valueOf(company)), rows.get(i).get(0));
        }
        for (String path : List.of("/people?count=5&seed=1", "/names?count=5&seed=1")) {
            String other = get(path).body();
            assertFalse(other.contains("data-employer") || other.contains("company-dialog"),
                    path + " has no companies to work for");
        }
    }

    @Test
    void peopleWithAnEmployerAllWorkThereAndThePageKeepsIt() {
        String html = get("/people?count=40&seed=6&real=false&employer=7&size=50").body();
        Object company = Kind.allCompanies(false).get(6);
        String name = String.valueOf(Kind.COMPANIES.columns().get(0).valueOf(company));
        int employer = Kind.PEOPLE.columns().stream().map(Column::key).toList().indexOf("employer");
        List<List<String>> rows = rows(html);
        assertEquals(40, rows.size());
        // Western-only seeds drop Native name, which comes before Employer.
        int shift = html.contains(">Native name<") ? 0 : 1;
        rows.forEach(r -> assertEquals(name, r.get(employer - shift)));

        assertTrue(html.contains("Everyone works for <strong>" + name + "</strong>."), "said above the table");
        assertTrue(!html.contains("name=\"employerSeed\"")
                && html.contains("<input type=\"hidden\" name=\"employer\" value=\"7\">"), "Generate keeps it");
        Matcher links = Pattern.compile("href=\"(people\\?[^\"]+)\"").matcher(html);
        int count = 0;
        while (links.find()) {
            String link = links.group(1);
            boolean clear = !link.contains("employer");
            if (clear) {
                assertTrue(link.contains("seed=6"), "the same people, with their own employers: " + link);
            } else {
                assertTrue(link.contains("&amp;employer=7") && !link.contains("employerSeed"), link);
                count++;
            }
        }
        assertTrue(count > 20, "headers, pages, sizes and exports all keep it: " + count);
        assertEquals(1, html.split("Give each their own employer").length - 1);

        String plain = get("/people?count=5&seed=1").body();
        String plainForm = plain.substring(0, plain.indexOf("<section"));
        assertFalse(plainForm.contains("Everyone works for") || plainForm.contains("name=\"employer\""),
                "the page's own form keeps no employer");
    }

    /** The script fills it with the row clicked and opens it; the page writes it, on People alone. */
    @Test
    void thePeoplePageHasAPersonDialogWithCopyThenClose() {
        String html = get("/people?count=5&seed=1").body();
        String dialog = between(html, "<dialog id=\"person-dialog\"", "</dialog>");
        assertTrue(dialog.contains("aria-labelledby=\"person-dialog-title\""), "named by its title");
        assertTrue(dialog.contains("<dl id=\"person-fields\"></dl>"), "the script fills in the fields");
        int copy = dialog.indexOf("<button type=\"button\" id=\"person-copy\" class=\"primary\" hidden>Copy</button>");
        int close = dialog.indexOf("<button type=\"button\" id=\"person-close\">Close</button>");
        assertTrue(copy >= 0 && copy < close, "Copy, hidden until the script finds the clipboard, then Close");
        assertTrue(dialog.contains("id=\"person-copied\" role=\"status\""), "the script announces the copy");
        assertFalse(dialog.contains("<form"), "it changes nothing, so it submits nothing");
        for (String path : List.of("/companies?count=5&seed=1", "/names?count=5&seed=1", "/people?count=0")) {
            assertFalse(get(path).body().contains("person-dialog"), path);
        }
    }

    /**
     * A person's Employer opens this one; the script fills it from that person's employer columns
     * and their place among the page's people, which Generate sends to name the employer.
     */
    @Test
    void thePeoplePageHasAnEmployerDialogThatGeneratesPeopleForThePersonsEmployer() {
        String html = get("/people?count=5&seed=1&region=ROK&real=true").body();
        String dialog = between(html, "<dialog id=\"employer-dialog\"", "</dialog>");
        assertTrue(dialog.contains("aria-labelledby=\"employer-dialog-title\""), "named by its title");
        assertTrue(dialog.contains("<dl id=\"employer-fields\"></dl>"), "the script fills in the fields");
        assertTrue(dialog.contains("<form method=\"get\" action=\"people\">"), dialog);
        for (String input : List.of("name=\"employerSeed\" value=\"1\"", "name=\"employer\" id=\"employer-position\"",
                "name=\"employerFrom\" value=\"people\"", "name=\"employerRegion\" value=\"ROK\"",
                "name=\"real\" value=\"true\"")) {
            assertTrue(dialog.contains(input), input + " in " + dialog);
        }
        assertTrue(dialog.contains("<select name=\"count\">"), "how many people");
        int generate = dialog.indexOf("<button type=\"submit\" class=\"primary\">Generate</button>");
        int close = dialog.indexOf("<button type=\"button\" id=\"employer-close\">Close</button>");
        assertTrue(generate >= 0 && generate < close, "Generate, then Close");
        List<String> places = Pattern.compile("<tr data-person=\"(\\d+)\"").matcher(html).results()
                .map(m -> m.group(1)).sorted().toList();
        assertEquals(List.of("1", "2", "3", "4", "5"), places, "each person's place among the people generated");
        for (String column : List.of("Employer", "Employer city", "Employer state", "Employer country",
                "Employer domain")) {
            assertTrue(html.contains(">" + column + "<"), "the script reads the " + column + " column");
        }
        for (String path : List.of("/companies?count=5&seed=1", "/names?count=5&seed=1", "/people?count=0")) {
            assertFalse(get(path).body().contains("employer-dialog"), path);
        }
        assertFalse(html.contains("company-dialog"), "the Companies page's dialog stays on Companies");
    }

    /** Generate from a person's company dialog: new people, all working for that person's employer. */
    @Test
    void generatingFromAPersonsEmployerGivesEveryoneThatEmployer() {
        // The fourth person generated for seed 9 in Mexico, and so the employer the dialog names.
        org.tauasa.faux.model.Person fourth = (org.tauasa.faux.model.Person) Kind.PEOPLE
                .generate(new RowsKey(Kind.PEOPLE, 12, 9L, org.tauasa.faux.model.Region.MEX, false)).get(3);
        String employer = fourth.employer().name();
        String domain = fourth.employer().domain();
        String html = get("/people?count=25&seed=3&employerSeed=9&employer=4&employerFrom=people&employerRegion=MEX")
                .body();
        assertTrue(html.contains("Everyone works for <strong>" + employer + "</strong>."), employer);
        List<List<String>> rows = rows(html);
        assertEquals(25, rows.size());
        for (List<String> row : rows) {
            assertTrue(row.contains(employer), row.toString());
            assertTrue(row.stream().anyMatch(c -> c.endsWith("@" + domain)), "their email moves to " + domain);
        }
        // The page keeps the employer, its source and region, and the dialog makes more of the same.
        assertTrue(html.contains("employerFrom=people&amp;employerRegion=MEX"), "links keep it");
        String form = html.substring(0, html.indexOf("<section"));
        assertTrue(form.contains("name=\"employerFrom\" value=\"people\"") && form.contains("name=\"employerRegion\" value=\"MEX\""));
        String dialog = between(html, "<dialog id=\"employer-dialog\"", "</dialog>");
        assertTrue(dialog.contains("name=\"employer\" id=\"employer-position\" value=\"4\""), dialog);
        assertFalse(html.contains("data-person="), "everyone shares the page's employer, so rows carry no place");
        String clear = get("/people?count=25&seed=3&employerSeed=9&employer=4&employerFrom=people&employerRegion=MEX")
                .body();
        Matcher anyEmployer = Pattern.compile("href=\"([^\"]+)\">Give each their own employer").matcher(clear);
        assertTrue(anyEmployer.find());
        assertFalse(anyEmployer.group(1).contains("employer"), anyEmployer.group(1));
    }

    @Test
    void theDialogOffersOnlyCountsARequestMayAskFor() {
        assertEquals(List.of("10", "25", "50", "100", "250"),
                PageView.hiringCounts(400).stream().map(PageView.Option::value).toList());
        assertEquals(List.of("7"), PageView.hiringCounts(7).stream().map(PageView.Option::value).toList(),
                "under every choice, the limit itself");
        assertEquals(List.of(true, false), PageView.hiringCounts(25).stream().map(PageView.Option::selected).toList(),
                "the first is selected");
        assertEquals("2,500", PageView.hiringCounts(5000).get(7).label());
    }

    @Test
    void theActiveTabIsMarked() {
        String html = get("/companies?count=5&seed=1").body();
        Matcher tab = Pattern.compile("<a href=\"companies\"([^>]*)>Companies</a>").matcher(html);
        assertTrue(tab.find(), html);
        assertTrue(tab.group(1).contains("class=\"active\""), tab.group(1));
        assertTrue(tab.group(1).contains("aria-current=\"page\""), tab.group(1));
        Matcher other = Pattern.compile("<a href=\"people\"([^>]*)>People</a>").matcher(html);
        assertTrue(other.find());
        assertFalse(other.group(1).contains("active"), "only one tab is active");
    }

    @Test
    void theTabsRunPeopleCompaniesVenuesNames() {
        String html = get("/names?count=5&seed=1").body();
        int people = html.indexOf(">People</a>");
        int companies = html.indexOf(">Companies</a>");
        int venues = html.indexOf(">Venues</a>");
        int names = html.indexOf(">Names</a>");
        assertTrue(people >= 0 && people < companies && companies < venues && venues < names,
                "People, Companies, Venues, Names");
    }

    @Test
    void venuesListEveryVenueWithARealVenuesSwitchAFilterAndNoDialog() {
        String html = get("/venues?seed=5").body();
        String form = between(html, "<form class=\"controls\"", "</form>");
        assertFalse(form.contains("name=\"count\"") || form.contains("name=\"region\""), form);
        assertTrue(form.contains(">Filter</button>") && form.contains("Real venues") && !form.contains("Real companies"),
                form);
        assertTrue(html.contains("of <span>" + String.format("%,d", Kind.allVenues(false).size()) + "</span>"),
                "every venue, paged");
        assertFalse(html.contains("data-employer") || html.contains("company-dialog"), "no one works at a venue");
        assertTrue(html.contains(" [faux]"), "marked by default");
        String real = get("/venues?seed=5&real=true").body();
        assertFalse(real.contains(" [faux]"), "real venues are as they are");
        List<List<String>> some = rows(get("/venues?seed=5&name=Madison&real=true").body());
        assertTrue(some.stream().anyMatch(r -> r.get(0).equals("Madison Square Garden")), some.toString());
        assertTrue(some.stream().allMatch(r -> r.get(0).startsWith("Madison")), "the filter applies");
        assertEquals(200, get("/venues?seed=5&format=csv").statusCode());
    }

    @Test
    void thePageLoadsOnlyItsOwnScriptAndStyles() {
        String html = get("/people?count=5&seed=1").body();
        assertTrue(Pattern.compile("<script src=\"/faux-person-web/app\\.js\\?v=[0-9a-f]{16}\" defer></script>")
                .matcher(html).find());
        assertFalse(Pattern.compile("<script>|style=\"|onclick=").matcher(html).find(),
                "no inline script or style, so the CSP can forbid them");
        assertEquals(200, get("/app.js").statusCode());
        assertEquals(200, get("/app.css").statusCode());
    }

    /** A browser holding an older release's file asks again only if its address changes. */
    @Test
    void eachFilesAddressCarriesAHashOfItsContentOnEveryPage() throws Exception {
        for (String path : List.of("/people?count=5&seed=1", "/people?count=0")) {
            String html = get(path, "Accept", "text/html").body();
            for (String file : List.of("app.css", "app.js")) {
                Matcher link = Pattern.compile("\"/faux-person-web(/" + Pattern.quote(file) + "\\?v=([^\"]*))\"")
                        .matcher(html);
                assertTrue(link.find(), file + " is versioned on " + path);
                HttpResponse<String> served = get(link.group(1));
                assertEquals(200, served.statusCode());
                byte[] hash = MessageDigest.getInstance("SHA-256")
                        .digest(served.body().getBytes(StandardCharsets.UTF_8));
                assertEquals(HexFormat.of().formatHex(hash, 0, 8), link.group(2), file);
            }
        }
    }

    /** Browsers may keep a seeded page for a day, so its older addresses must still load. */
    @Test
    void anOlderPagesFileAddressStillLoads() {
        assertEquals(200, get("/app.css?v=0000000000000000").statusCode());
        assertEquals(200, get("/app.js?v=0000000000000000").statusCode());
    }

    @Test
    void companiesListEveryCompanyWithAFilterButtonAndNoCount() {
        String html = get("/companies?seed=5").body();
        String form = between(html, "<form class=\"controls\"", "</form>");
        assertFalse(form.contains("name=\"count\""), "no count: every company is listed");
        assertTrue(form.contains(">Filter</button>") && !form.contains(">Generate</button>"), form);
        assertTrue(html.contains("of <span>" + String.format("%,d", Kind.allCompanies(false).size()) + "</span>"),
                "every company, paged");
        Matcher links = Pattern.compile("href=\"(companies\\?[^\"]+)\"").matcher(html);
        while (links.find()) {
            assertFalse(links.group(1).contains("count="), links.group(1));
        }
        String people = get("/people?count=5&seed=5").body();
        String peopleForm = between(people, "<form class=\"controls\"", "</form>");
        assertTrue(peopleForm.contains("name=\"count\"") && peopleForm.contains(">Generate</button>"), "People generates");
    }

    @Test
    void aFilterThatMatchesNothingSaysNoMatchesAndShowsNoTableOrDownloads() {
        HttpResponse<String> r = get("/companies?seed=5&name=zzzzzz");
        assertEquals(200, r.statusCode());
        String html = r.body();
        assertTrue(html.contains("<p class=\"no-matches\" role=\"status\">No Matches</p>"), html);
        for (String gone : List.of("<table", "class=\"exports\"", "id=\"curl\"", "class=\"pager\"",
                "id=\"shown-seed\"", "company-dialog")) {
            assertFalse(html.contains(gone), "hidden: " + gone);
        }
        assertTrue(html.contains("value=\"zzzzzz\"") && html.contains(">Filter</button>"),
                "the controls stay, with the filter, to try again");
        String some = get("/companies?seed=5&name=a").body();
        assertFalse(some.contains("No Matches"), "only when nothing matches");
        assertTrue(some.contains("<table") && some.contains("id=\"curl\""));
    }

    @Test
    void countIsASelectOfTheDialogsCountsWithTheCountSelected() {
        for (String kind : List.of("people", "names")) {
            String form = between(get("/" + kind + "?count=250&seed=5").body(), "<form class=\"controls\"", "</form>");
            assertFalse(form.contains("type=\"number\""), "no number box on " + kind);
            assertTrue(form.contains("<option value=\"250\" selected=\"selected\">250</option>"), kind);
        }
        String form = between(get("/people?count=250&seed=5").body(), "<form class=\"controls\"", "</form>");
        String select = between(form, "<select name=\"count\">", "</select>");
        List<String> counts = Pattern.compile("<option value=\"(\\d+)\"").matcher(select).results()
                .map(m -> m.group(1)).toList();
        assertEquals(List.of("10", "25", "50", "100", "250", "500", "1000", "2500", "5000"), counts,
                "the company dialog's choices");
        assertTrue(select.contains("<option value=\"250\" selected=\"selected\">250</option>"), select);
        assertTrue(select.contains("<option value=\"5000\">5,000</option>"), "labelled with commas");

        String defaults = between(get("/people").body(), "<form class=\"controls\"", "</form>");
        assertTrue(defaults.contains("<option value=\"100\" selected=\"selected\">100</option>"), "100 to start");

        String odd = between(get("/people?count=7&seed=5").body(), "<select name=\"count\">", "</select>");
        assertTrue(odd.contains("<option value=\"7\" selected=\"selected\">7</option>")
                && odd.indexOf("value=\"7\"") < odd.indexOf("value=\"10\""), "a linked count is kept, in order");

        String names = between(get("/names?count=7&seed=5").body(), "<select name=\"count\">", "</select>");
        assertTrue(names.contains("<option value=\"7\" selected=\"selected\">7</option>"), "on Names too");
    }
}
