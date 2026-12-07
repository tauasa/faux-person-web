package org.tauasa.faux.web;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TimeZone;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RowsControllerTest extends HttpTest {

    @ParameterizedTest
    @CsvSource({
            "csv,  text/csv;charset=UTF-8,                        people-42.csv",
            "psv,  text/plain;charset=UTF-8,                      people-42.psv",
            "tsv,  text/tab-separated-values;charset=UTF-8,       people-42.tsv",
            "json, application/json,                              people-42.json"})
    void eachExportFormatHasItsTypeAndFileName(String format, String type, String file) {
        HttpResponse<String> r = get("/people?count=7&seed=42&format=" + format);
        assertEquals(200, r.statusCode());
        assertEquals(type, header(r, "Content-Type"));
        assertEquals("inline; filename=\"" + file + "\"", header(r, "Content-Disposition"));
        assertEquals("42", header(r, RowsController.SEED_HEADER));
    }

    @ParameterizedTest
    @CsvSource({"csv, csv", "psv, txt", "tsv, txt", "json, json"})
    void aZipHoldsTheSameFileAndTheDataCreditAndNothingElse(String format, String extension) throws IOException {
        String path = "/people?count=60&seed=42&format=" + format;
        HttpResponse<byte[]> zipped = getBytes(path + "&zip=true");
        assertEquals(200, zipped.statusCode());
        assertEquals("application/zip", header(zipped, "Content-Type"));
        assertEquals("attachment; filename=\"people-42." + extension + ".zip\"", header(zipped, "Content-Disposition"));
        assertEquals("42", header(zipped, RowsController.SEED_HEADER));
        assertEquals(RowsController.NOTICE_LINK, header(zipped, "Link"));
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipped.body()))) {
            ZipEntry entry = zip.getNextEntry();
            assertEquals("people-42." + extension, entry.getName());
            assertArrayEquals(getBytes(path).body(), zip.readAllBytes());
            ZipEntry notice = zip.getNextEntry();
            assertEquals("NOTICE.txt", notice.getName());
            assertArrayEquals(Files.readAllBytes(Path.of("NOTICE")), zip.readAllBytes(), "the repo's NOTICE");
            assertNull(zip.getNextEntry(), "the file and the credit");
        }
    }

    @ParameterizedTest
    @CsvSource({"csv", "psv", "tsv", "json"})
    void aFileThatIsNotZippedLinksToTheDataCredit(String format) {
        HttpResponse<byte[]> plain = getBytes("/people?count=5&seed=42&format=" + format);
        assertEquals(200, plain.statusCode());
        assertEquals(RowsController.NOTICE_LINK, header(plain, "Link"));
    }

    @Test
    void theDataCreditNamesGeoNamesItsLicenseAndTheChanges() {
        String notice = new String(Exporter.NOTICE, StandardCharsets.UTF_8);
        assertTrue(notice.contains("GeoNames") && notice.contains("https://creativecommons.org/licenses/by/4.0/"), notice);
        assertTrue(notice.contains("sampled per state") && notice.contains("one postal code per street"),
                "CC BY asks that changes be noted: " + notice);
    }

    @Test
    void aZipHasItsOwnETagAndCanBeNotModified() {
        String path = "/names?count=10&seed=4&format=csv";
        HttpResponse<byte[]> zip = getBytes(path + "&zip=true");
        String etag = header(zip, "ETag");
        assertNotEquals(header(get(path), "ETag"), etag);
        assertEquals(header(get(path), "ETag"), header(get(path + "&zip=false"), "ETag"));
        assertEquals(304, getBytes(path + "&zip=true", "If-None-Match", etag).statusCode());
        assertEquals("no-store", header(getBytes("/names?count=5&format=csv&zip=true"), "Cache-Control"));
        assertEquals(400, get(path + "&zip=maybe").statusCode());
    }

    /** The bytes behind a strong ETag can't depend on when or where the archive was made. */
    @Test
    void theSameFileGivesTheSameZipInAnyTimeZone() {
        byte[] file = "a,b\r\n".repeat(50).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        TimeZone before = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Apia"));
            byte[] apia = Exporter.zip("x.csv", file);
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
            assertArrayEquals(apia, Exporter.zip("x.csv", file));
        } finally {
            TimeZone.setDefault(before);
        }
    }

    @Test
    void csvHoldsEveryRowSortedAsAsked() {
        String body = get("/names?count=300&seed=1&format=csv&sort=firstName&dir=desc").body();
        String[] lines = body.split("\r\n");
        assertEquals("First name,Last name,Native name", lines[0]);
        assertEquals(301, lines.length, "a header and every row, no paging");
        for (int i = 2; i < lines.length; i++) {
            String previous = lines[i - 1].split(",")[0];
            String current = lines[i].split(",")[0];
            assertTrue(Column.VALUE_ORDER.compare(previous, current) >= 0, previous + " before " + current);
        }
    }

    /** A South Korean's name comes with its Hangul in every export, and other regions' with none. */
    @Test
    void southKoreanNamesCarryTheirHangul() {
        String csv = get("/names?count=20&seed=3&region=rok&format=csv").body();
        csv.lines().skip(1).forEach(l -> assertTrue(l.matches("[^,]+,[^,]+,[\\uAC00-\\uD7A3]{2,6}"), l));
        String json = get("/people?count=5&seed=3&region=rok&format=json").body();
        assertEquals(5, json.split("\"nativeName\":\\s*\"[\\uAC00-\\uD7A3]{2,6}\"").length - 1, json);
        // British names have no native form, so the column is empty.
        String gbr = get("/names?count=5&seed=3&region=gbr&format=csv").body();
        gbr.lines().skip(1).forEach(l -> assertTrue(l.endsWith(","), l));
    }

    @Test
    void theDefaultCountIs100() {
        String body = get("/names?seed=3&format=tsv").body();
        assertEquals(101, body.split("\n").length);
    }

    @Test
    void companiesListEveryCompanyOnceWhateverTheCount() {
        String[] lines = get("/companies?seed=3&count=5&format=tsv").body().split("\n");
        assertEquals(Kind.allCompanies(false).size() + 1, lines.length);
        assertEquals(lines.length, java.util.Set.of(lines).size(), "no company twice");
    }

    @Test
    void theSameSeedGivesTheSameBytesAndTheSameETag() {
        HttpResponse<String> a = get("/people?count=500&seed=99&format=json&region=JPN&real=true");
        HttpResponse<String> b = get("/people?count=500&seed=99&format=json&region=jpn&real=TRUE");
        assertEquals(a.body(), b.body());
        assertEquals(header(a, "ETag"), header(b, "ETag"));
        assertNotNull(header(a, "ETag"));
        assertEquals("max-age=86400, public, immutable", header(a, "Cache-Control"));
    }

    @Test
    void aSecondRequestGeneratesNothing() {
        get("/people?count=250&seed=123456&format=csv");
        long generations = store.generations();
        long renders = store.renders();
        get("/people?count=250&seed=123456&format=csv");
        get("/people?count=250&seed=123456");
        assertEquals(generations, store.generations());
        assertEquals(renders, store.renders());
    }

    @Test
    void withoutASeedOneIsChosenNamedAndNotCached() {
        HttpResponse<String> r = get("/names?count=5&format=csv");
        String seed = header(r, RowsController.SEED_HEADER);
        assertNotNull(seed);
        assertEquals("no-store", header(r, "Cache-Control"));
        assertNull(header(r, "ETag"));
        // The seed it named replays the same rows.
        assertEquals(r.body(), get("/names?count=5&format=csv&seed=" + seed).body());
    }

    @Test
    void aMatchingIfNoneMatchIsNotModifiedWithNoBody() {
        HttpResponse<String> first = get("/companies?count=20&seed=8&format=json");
        String etag = header(first, "ETag");
        HttpResponse<String> again = get("/companies?count=20&seed=8&format=json", "If-None-Match", etag);
        assertEquals(304, again.statusCode());
        assertEquals("", again.body());
        assertEquals(etag, header(again, "ETag"));
        HttpResponse<String> other = get("/companies?count=20&seed=9&format=json", "If-None-Match", etag);
        assertEquals(200, other.statusCode());
    }

    @Test
    void theETagDependsOnFormatSortAndPage() {
        String csv = header(get("/names?count=10&seed=4&format=csv"), "ETag");
        String json = header(get("/names?count=10&seed=4&format=json"), "ETag");
        String desc = header(get("/names?count=10&seed=4&format=csv&dir=desc"), "ETag");
        String page1 = header(get("/names?count=100&seed=4&page=1&size=25"), "ETag");
        String page2 = header(get("/names?count=100&seed=4&page=2&size=25"), "ETag");
        assertNotEquals(csv, json);
        assertNotEquals(csv, desc);
        assertNotEquals(page1, page2);
    }

    @Test
    void theETagDependsOnTheEmployer() {
        String own = header(get("/people?count=10&seed=4&format=csv"), "ETag");
        String hired = header(get("/people?count=10&seed=4&format=csv&employer=3"), "ETag");
        String other = header(get("/people?count=10&seed=4&format=csv&employer=4"), "ETag");
        assertNotEquals(own, hired);
        assertNotEquals(hired, other);
        assertEquals(400, get("/people?count=10&seed=4&employerSeed=2&employer=3").statusCode(),
                "a company has no seed: an old link is refused, not given another company");
    }

    @Test
    void aBadParameterIsA400NamingItAsPlainTextForExports() {
        HttpResponse<String> r = get("/people?count=5001&format=csv");
        assertEquals(400, r.statusCode());
        assertTrue(header(r, "Content-Type").startsWith("text/plain"));
        assertEquals("400 Bad Request: count must be a whole number from 1 to 5000\n", r.body());

        HttpResponse<String> format = get("/people?format=xml");
        assertEquals(400, format.statusCode());
        assertTrue(format.body().contains("format must be one of: html, csv, psv, tsv, json"));
    }

    @Test
    void aBadParameterIsA400NamingItOnThePageForHtml() {
        HttpResponse<String> r = get("/people?seed=abc");
        assertEquals(400, r.statusCode());
        assertTrue(header(r, "Content-Type").startsWith("text/html"));
        assertTrue(r.body().contains("seed must be a whole number"), r.body());
        assertTrue(r.body().contains("<form"), "the controls are there to try again");
    }

    @Test
    void theNameFilterKeepsOnlyCompaniesWhoseNameStartsWithItInAnyCase() {
        String[] all = get("/companies?count=500&seed=42&format=csv").body().split("\r\n");
        String first = all[1].replace("\"", "");
        String prefix = first.substring(0, 2);
        String[] filtered = get("/companies?count=500&seed=42&format=csv&name="
                + prefix.toLowerCase(java.util.Locale.ROOT)).body().split("\r\n");
        java.util.List<String> expected = java.util.Arrays.stream(all).skip(1)
                .filter(line -> line.replace("\"", "").regionMatches(true, 0, prefix, 0, prefix.length())).toList();
        assertEquals(all[0], filtered[0], "the same header");
        assertEquals(expected, java.util.List.of(filtered).subList(1, filtered.length));
        assertTrue(expected.size() < all.length - 1, "some companies are left out");
    }

    @Test
    void theCompaniesPageOffersTheNameFilterAndItsLinksKeepIt() {
        String body = get("/companies?count=500&seed=42&name=A").body();
        assertTrue(body.contains("Name starts with"), body);
        assertTrue(body.contains("name=\"name\"") && body.contains("value=\"A\""), "the field keeps the filter");
        assertTrue(body.contains("&amp;name=A&amp;sort=name"), "the sort and page links keep the filter");
        assertTrue(!get("/people?count=5&seed=42").body().contains("Name starts with"), "only on Companies");
    }

    @Test
    void theNameFilterIsIgnoredWhereItDoesNotApply() {
        assertEquals(get("/names?count=50&seed=3&format=csv").body(),
                get("/names?count=50&seed=3&format=csv&name=Zz").body());
    }

    @Test
    void theETagDependsOnTheNameFilter() {
        assertNotEquals(header(get("/companies?count=50&seed=3&format=csv"), "ETag"),
                header(get("/companies?count=50&seed=3&format=csv&name=B"), "ETag"));
    }

    @Test
    void aPagePastTheLastFilteredPageIsA400() {
        HttpResponse<String> r = get("/companies?count=500&seed=42&name=zzzzzz&page=2");
        assertEquals(400, r.statusCode());
        assertTrue(r.body().contains("page must be from 1 to 1"), r.body());
    }

    @Test
    void aPagePastTheLastIsA400() {
        HttpResponse<String> r = get("/names?count=60&seed=1&page=3&size=50");
        assertEquals(400, r.statusCode());
        assertTrue(r.body().contains("page must be from 1 to 2"));
    }

    @Test
    void whenBusyAMissIs503WithRetryAfter() throws Exception {
        int permits = store.work().availablePermits();
        store.work().acquire(permits);
        try {
            HttpResponse<String> r = get("/people?count=5&seed=8675309&format=csv");
            assertEquals(503, r.statusCode());
            assertEquals("2", header(r, "Retry-After"));
            assertEquals("503 Service Unavailable: busy, try again shortly\n", r.body());
        } finally {
            store.work().release(permits);
        }
        assertEquals(200, get("/people?count=5&seed=8675309&format=csv").statusCode());
    }

    @Test
    void rootRedirectsToPeopleAndHealthSaysOk() {
        HttpResponse<String> root = get("/");
        assertEquals(302, root.statusCode());
        assertTrue(header(root, "Location").endsWith("/faux-person-web/people"), header(root, "Location"));
        HttpResponse<String> health = get("/health");
        assertEquals(200, health.statusCode());
        assertEquals("ok", health.body());
    }

    @Test
    void unknownPathsAre404AndOtherMethods405() {
        assertEquals(404, get("/animals").statusCode());
        HttpResponse<String> post = send(HttpRequest.newBuilder(URI.create(base() + "/people"))
                .POST(HttpRequest.BodyPublishers.noBody()));
        assertEquals(405, post.statusCode());
    }

    @Test
    void theCurlCommandUsesTheAddressNginxForwards() {
        String body = get("/people?count=5&seed=11", "X-Forwarded-Proto", "https", "X-Forwarded-Host",
                "apps.tauasa.org", "X-Forwarded-Port", "443").body();
        assertTrue(body.contains(
                "curl &#39;https://apps.tauasa.org/faux-person-web/people?count=5&amp;seed=11&amp;region=MIXED"
                        + "&amp;real=false&amp;sort=lastName&amp;dir=asc&amp;format=csv&#39;"), body);
    }
}
