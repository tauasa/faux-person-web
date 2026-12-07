package org.tauasa.faux.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** A browser gets the site's own page for every 4xx and 5xx; anything else keeps a short answer. */
@Import(ErrorPageTest.Failing.class)
class ErrorPageTest extends HttpTest {

    private static final String SECRET = "a detail no visitor should see";

    /** A route that fails, so the 500 page can be seen. Only this test's app has it. */
    @TestConfiguration
    @RestController
    static class Failing {
        @GetMapping("/test-failure")
        String fail() {
            throw new IllegalStateException(SECRET);
        }
    }

    private HttpResponse<String> browser(String path) {
        return get(path, "Accept", "text/html,application/xhtml+xml,*/*;q=0.8");
    }

    /** What every error page has: the site around it, the stylesheet, and the way back. */
    private static void assertSitePage(HttpResponse<String> r, int status, String heading) {
        assertEquals(status, r.statusCode());
        assertTrue(header(r, "Content-Type").startsWith("text/html"), header(r, "Content-Type"));
        String html = r.body();
        assertTrue(html.contains("<title>" + status + " · Faux Person Generator</title>"), html);
        assertTrue(html.contains("<p class=\"error-code\">" + status + "</p>"), html);
        assertTrue(html.contains("<h2>" + heading + "</h2>"), heading + " in " + html);
        assertTrue(html.contains("<header class=\"site-header\">") && html.contains("<footer class=\"site-footer\">"),
                "the site's header and footer");
        assertTrue(html.contains("/faux-person-web/app.css?v="), "the stylesheet, under the context path");
        for (String page : new String[] {"people", "companies", "names"}) {
            assertTrue(html.contains("href=\"/faux-person-web/" + page + "\""), page);
        }
        assertFalse(html.contains("Whitelabel") || html.contains("<script"), "Spring's page, or a script");
        assertEquals(SecurityHeadersFilter.CSP, header(r, "Content-Security-Policy"));
    }

    @Test
    void anUnknownAddressIsTheNotFoundPage() {
        HttpResponse<String> r = browser("/animals/%3Cb%3Ecats");
        assertSitePage(r, 404, "Page not found");
        assertFalse(r.body().contains("animals") || r.body().contains("cats"), "the path isn't repeated");
    }

    @Test
    void anotherMethodIsTheMethodNotAllowedPage() {
        HttpResponse<String> r = send(HttpRequest.newBuilder(URI.create(base() + "/people"))
                .POST(HttpRequest.BodyPublishers.noBody()), "Accept", "text/html");
        assertSitePage(r, 405, "Method not allowed");
    }

    @Test
    void aFailureIsTheSomethingWentWrongPageAndKeepsItsDetailsToItself() {
        HttpResponse<String> r = browser("/test-failure");
        assertSitePage(r, 500, "Something went wrong");
        assertFalse(r.body().contains(SECRET) || r.body().contains("IllegalStateException"), r.body());
    }

    @Test
    void aBusyPageIsTheBusyPageWithRetryAfter() throws Exception {
        int permits = store.work().availablePermits();
        store.work().acquire(permits);
        try {
            HttpResponse<String> r = browser("/people?count=5&seed=8675310");
            assertSitePage(r, 503, "Busy");
            assertEquals("2", header(r, "Retry-After"));
            HttpResponse<String> file = get("/people?count=5&seed=8675310&format=csv");
            assertEquals(503, file.statusCode());
            assertEquals("503 Service Unavailable: busy, try again shortly\n", file.body(), "a file stays plain text");
        } finally {
            store.work().release(permits);
        }
    }

    @Test
    void cUrlStillGetsAShortAnswerNotThePage() {
        HttpResponse<String> r = get("/animals");
        assertEquals(404, r.statusCode());
        assertTrue(header(r, "Content-Type").startsWith("application/json"), header(r, "Content-Type"));
        assertTrue(r.body().contains("\"status\":404") && !r.body().contains("<html"), r.body());
        HttpResponse<String> failed = get("/test-failure");
        assertEquals(500, failed.statusCode());
        assertFalse(failed.body().contains(SECRET) || failed.body().contains("trace"), failed.body());
    }

    @Test
    void aBadParameterStillShowsTheRowsPageWithItsMessage() {
        HttpResponse<String> r = browser("/people?count=0");
        assertEquals(400, r.statusCode());
        assertTrue(r.body().contains("count must be") && r.body().contains("<form"), "the controls, to try again");
        assertFalse(r.body().contains("error-code"));
    }
}
