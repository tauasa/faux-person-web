package org.tauasa.faux.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.tauasa.faux.model.Region;

class RowsRequestTest {

    private static final FauxWebProperties PROPS =
            new FauxWebProperties(100, 5_000, 25, new FauxWebProperties.Cache(1000, 1000), "test", 4, 2000);

    @Test
    void anEmptyRequestTakesTheDefaults() {
        RowsRequest r = RowsRequest.parse(Kind.PEOPLE, Map.of(), PROPS);
        assertEquals(100, r.count());
        assertNull(r.seed());
        assertNull(r.region());
        assertFalse(r.real());
        assertEquals(Format.HTML, r.format());
        assertEquals("lastName", r.sort().key());
        assertFalse(r.descending());
        assertEquals(1, r.page());
        assertEquals(25, r.size());
    }

    @Test
    void readsEveryParameter() {
        RowsRequest r = RowsRequest.parse(Kind.PEOPLE, Map.of("count", "5000", "seed", "-5", "region", "jpn",
                "real", "TRUE", "format", "html", "sort", "dateOfBirth", "dir", "desc", "page", "3", "size", "250"),
                PROPS);
        assertEquals(5_000, r.count());
        assertEquals(-5L, r.seed());
        assertEquals(Region.JPN, r.region());
        assertTrue(r.real());
        assertEquals("dateOfBirth", r.sort().key());
        assertTrue(r.descending());
        assertEquals(3, r.page());
        assertEquals(250, r.size());
    }

    @ParameterizedTest
    @CsvSource({
            "count, 0", "count, 5001", "count, ten", "count, 1.5",
            "seed, 12x", "seed, 99999999999999999999",
            "region, MARS",
            "real, yes",
            "format, xml",
            "sort, dob", "sort, Age", "sort, DOB",
            "dir, up",
            "page, 0", "page, one",
            "size, 30"})
    void aBadValueIsRefusedNamingTheParameter(String parameter, String value) {
        BadParameterException e = assertThrows(BadParameterException.class,
                () -> RowsRequest.parse(Kind.PEOPLE, Map.of(parameter, value), PROPS));
        assertEquals(parameter, e.parameter());
        assertTrue(e.getMessage().startsWith(parameter + " must be"), e.getMessage());
    }

    @Test
    void anEmployerIsItsPositionAmongEveryCompany() {
        int last = Kind.allCompanies(false).size();
        assertNull(RowsRequest.parse(Kind.PEOPLE, Map.of(), PROPS).employer());
        assertEquals(new Employer(last),
                RowsRequest.parse(Kind.PEOPLE, Map.of("employer", last + " "), PROPS).employer());
        assertEquals(new Employer(1), RowsRequest.parse(Kind.PEOPLE,
                Map.of("employer", "1"), PROPS).sortedKey(1L).rows().employer(), "it reaches the rows key");
    }

    @Test
    void anEmployerPastTheLastCompanyIsRefused() {
        int last = Kind.allCompanies(false).size();
        BadParameterException e = assertThrows(BadParameterException.class,
                () -> RowsRequest.parse(Kind.PEOPLE, Map.of("employer", String.valueOf(last + 1)), PROPS));
        assertEquals("employer must be a whole number from 1 to " + last, e.getMessage());
    }

    /** Before 1.4.0 a company was its seed and position; that link now names another company, so it's refused. */
    @Test
    void anEmployerSeedWithoutPeopleIsRefused() {
        BadParameterException e = assertThrows(BadParameterException.class,
                () -> RowsRequest.parse(Kind.PEOPLE, Map.of("employerSeed", "2", "employer", "3"), PROPS));
        assertEquals("employerSeed", e.parameter());
        assertEquals("employerSeed must be given only with employerFrom=people", e.getMessage());
    }

    @ParameterizedTest
    @CsvSource({
            "employer, 0, employer",
            "employer, two, employer",
            "employer, '', employerFrom",
            "employerSeed, x, employerSeed"})
    void aBadCompanyEmployerIsRefusedNamingTheParameter(String k, String v, String named) {
        Map<String, String> params = new java.util.HashMap<>(Map.of(k, v));
        if (v.isEmpty()) {
            params.put("employerFrom", "companies");
        }
        BadParameterException e = assertThrows(BadParameterException.class,
                () -> RowsRequest.parse(Kind.PEOPLE, params, PROPS));
        assertEquals(named, e.parameter());
        assertTrue(e.getMessage().startsWith(named + " must be"), e.getMessage());
    }

    @ParameterizedTest
    @CsvSource({
            "employerSeed, x, employer, 3, employerSeed",
            "employerSeed, '', employer, 3, employerSeed",
            "employerSeed, 4, employer, '', employer",
            "employerSeed, 4, employer, 0, employer",
            "employerSeed, 4, employer, 5001, employer",
            "employerSeed, 4, employer, two, employer"})
    void aBadPersonsEmployerIsRefusedNamingTheParameter(String k1, String v1, String k2, String v2, String named) {
        BadParameterException e = assertThrows(BadParameterException.class,
                () -> RowsRequest.parse(Kind.PEOPLE, Map.of(k1, v1, k2, v2, "employerFrom", "people"), PROPS));
        assertEquals(named, e.parameter());
        assertTrue(e.getMessage().startsWith(named + " must be"), e.getMessage());
    }

    @Test
    void anEmployerCanBeAPersonsByTheirPeoplesSeedRegionAndPosition() {
        assertEquals(new Employer(9L, 4, true, org.tauasa.faux.model.Region.MEX), RowsRequest.parse(Kind.PEOPLE,
                Map.of("employerSeed", "9", "employer", "4", "employerFrom", "People", "employerRegion", "mex"),
                PROPS).employer());
        assertEquals(new Employer(9L, 4, true, null), RowsRequest.parse(Kind.PEOPLE,
                Map.of("employerSeed", "9", "employer", "4", "employerFrom", "people", "employerRegion", "MIXED"),
                PROPS).employer(), "mixed people");
        assertEquals(new Employer(9L, 4, true, null), RowsRequest.parse(Kind.PEOPLE,
                Map.of("employerSeed", "9", "employer", "4", "employerFrom", "people"), PROPS).employer(),
                "no region is mixed");
        assertEquals(new Employer(4), RowsRequest.parse(Kind.PEOPLE,
                Map.of("employer", "4", "employerFrom", "companies"), PROPS).employer(),
                "companies is the default");
        assertNotEquals(new Employer(4), new Employer(9L, 4, true, null), "a person's employer isn't company 4");
    }

    @ParameterizedTest
    @CsvSource({
            "employerFrom, places, employerSeed, 4, employer, 3, employerFrom",
            "employerFrom, people, employerRegion, MARS, employer, 3, employerRegion",
            "employerFrom, companies, employerRegion, ROK, employer, 3, employerRegion",
            "employerFrom, companies, employerSeed, 4, employer, 3, employerSeed",
            "employerFrom, people, employerRegion, ROK, count, 3, employerFrom"})
    void aBadEmployerSourceIsRefusedNamingTheParameter(String k1, String v1, String k2, String v2, String k3,
            String v3, String named) {
        Map<String, String> params = new java.util.HashMap<>(Map.of(k1, v1, k2, v2, k3, v3));
        params.putIfAbsent("employerSeed", "4");
        if (!"count".equals(k3)) {
            params.putIfAbsent("employer", "3");
        } else {
            params.remove("employerSeed");
        }
        BadParameterException e = assertThrows(BadParameterException.class,
                () -> RowsRequest.parse(Kind.PEOPLE, params, PROPS));
        assertEquals(named, e.parameter());
        assertTrue(e.getMessage().startsWith(named + " must be"), e.getMessage());
    }

    @Test
    void theEmployerIsIgnoredWhereItDoesNotApply() {
        for (Kind kind : new Kind[] {Kind.NAMES, Kind.COMPANIES}) {
            assertNull(RowsRequest.parse(kind, Map.of("employerSeed", "x", "employer", "0"), PROPS).employer());
        }
    }

    @Test
    void zipIsTrueOrFalseForAnExport() {
        assertTrue(RowsRequest.parse(Kind.NAMES, Map.of("format", "csv", "zip", "TRUE"), PROPS).zip());
        assertFalse(RowsRequest.parse(Kind.NAMES, Map.of("format", "csv", "zip", "false"), PROPS).zip());
        assertFalse(RowsRequest.parse(Kind.NAMES, Map.of("format", "csv"), PROPS).zip());
        BadParameterException e = assertThrows(BadParameterException.class,
                () -> RowsRequest.parse(Kind.NAMES, Map.of("format", "csv", "zip", "maybe"), PROPS));
        assertEquals("zip must be true or false", e.getMessage());
    }

    @Test
    void theCountLimitComesFromTheSettings() {
        FauxWebProperties small = new FauxWebProperties(5, 20, 25, new FauxWebProperties.Cache(1000, 1000), "test", 4, 2000);
        assertEquals(5, RowsRequest.parse(Kind.NAMES, Map.of(), small).count());
        BadParameterException e = assertThrows(BadParameterException.class,
                () -> RowsRequest.parse(Kind.NAMES, Map.of("count", "21"), small));
        assertEquals("count must be a whole number from 1 to 20", e.getMessage());
    }

    @Test
    void theDefaultRowsPerPageComesFromTheSettings() {
        FauxWebProperties large = new FauxWebProperties(5, 20, 100, new FauxWebProperties.Cache(1000, 1000), "test", 4, 2000);
        assertEquals(100, RowsRequest.parse(Kind.NAMES, Map.of(), large).size());
        assertEquals(100, RowsRequest.parse(Kind.NAMES, Map.of("size", " "), large).size());
        assertEquals(50, RowsRequest.parse(Kind.NAMES, Map.of("size", "50"), large).size());
    }

    @Test
    void parametersThatDoNotApplyAreIgnoredEvenWhenBad() {
        RowsRequest companies = RowsRequest.parse(Kind.COMPANIES, Map.of("region", "MARS"), PROPS);
        assertNull(companies.region());
        RowsRequest names = RowsRequest.parse(Kind.NAMES, Map.of("real", "maybe"), PROPS);
        assertFalse(names.real());
        RowsRequest page = RowsRequest.parse(Kind.NAMES, Map.of("zip", "maybe"), PROPS);
        assertFalse(page.zip(), "the page is never zipped");
        RowsRequest csv = RowsRequest.parse(Kind.NAMES, Map.of("format", "csv", "page", "zero", "size", "7"), PROPS);
        assertEquals(1, csv.page());
    }

    @Test
    void mixedAndABlankSeedMeanNone() {
        RowsRequest r = RowsRequest.parse(Kind.PEOPLE, Map.of("region", "Mixed", "seed", "  "), PROPS);
        assertNull(r.region());
        assertNull(r.seed());
    }

    @Test
    void theAppRefusesSettingsThatMakeNoSense() {
        FauxWebProperties.Cache cache = new FauxWebProperties.Cache(1, 1);
        assertThrows(IllegalArgumentException.class, () -> new FauxWebProperties(0, 10, 25, cache, "v", 4, 2000));
        assertThrows(IllegalArgumentException.class, () -> new FauxWebProperties(11, 10, 25, cache, "v", 4, 2000));
        assertThrows(IllegalArgumentException.class, () -> new FauxWebProperties(1, 0, 25, cache, "v", 4, 2000));
        for (int size : new int[] {0, 30, 251}) {
            assertThrows(IllegalArgumentException.class, () -> new FauxWebProperties(1, 10, size, cache, "v", 4, 2000));
        }
        assertThrows(IllegalArgumentException.class, () -> new FauxWebProperties.Cache(0, 1));
        assertThrows(IllegalArgumentException.class, () -> new FauxWebProperties.Cache(1, 0));
    }

    @Test
    void theNameFilterIsStrippedAndBlankMeansEveryRow() {
        assertEquals("Ora", RowsRequest.parse(Kind.COMPANIES, Map.of("name", "  Ora "), PROPS).name());
        assertNull(RowsRequest.parse(Kind.COMPANIES, Map.of("name", "   "), PROPS).name());
        assertNull(RowsRequest.parse(Kind.COMPANIES, Map.of(), PROPS).name());
    }

    @Test
    void theNameFilterAppliesOnlyToCompanies() {
        assertNull(RowsRequest.parse(Kind.PEOPLE, Map.of("name", "Ora"), PROPS).name());
        assertNull(RowsRequest.parse(Kind.NAMES, Map.of("name", "x".repeat(500)), PROPS).name());
    }

    @Test
    void aNameFilterLongerThanAnyNameIsRefused() {
        RowsRequest.parse(Kind.COMPANIES, Map.of("name", "x".repeat(RowsRequest.MAX_NAME)), PROPS);
        BadParameterException e = assertThrows(BadParameterException.class,
                () -> RowsRequest.parse(Kind.COMPANIES, Map.of("name", "x".repeat(RowsRequest.MAX_NAME + 1)), PROPS));
        assertTrue(e.getMessage().contains("name must be at most 100 characters"), e.getMessage());
    }
}
