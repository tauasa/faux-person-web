package org.tauasa.faux.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.tauasa.faux.PersonGenerator;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.tauasa.faux.model.Company;
import org.tauasa.faux.model.Person;
import org.tauasa.faux.model.Region;

/** What idempotency rests on: a key always gives the same rows. */
class GenerationTest {

    @ParameterizedTest
    @EnumSource(Kind.class)
    void theSameKeyGivesEqualRowsFromSeparateGenerators(Kind kind) {
        RowsKey key = new RowsKey(kind, 200, 42L, Region.JPN, true);
        List<?> first = kind.generate(key);
        List<?> second = kind.generate(key);
        int every = kind == Kind.VENUES ? Kind.allVenues(true).size() : Kind.allCompanies(true).size();
        assertEquals(kind.usesCount() ? 200 : every, first.size());
        assertEquals(first, second);
        // And byte for byte once written out.
        assertEquals(new String(Exporter.bytes(kind.columns(), first, Format.JSON)),
                new String(Exporter.bytes(kind.columns(), second, Format.JSON)));
    }

    @ParameterizedTest
    @EnumSource(Kind.class)
    void anotherSeedGivesOtherRows(Kind kind) {
        assertNotEquals(kind.generate(new RowsKey(kind, 50, 1L, null, false)),
                kind.generate(new RowsKey(kind, 50, 2L, null, false)));
    }

    @Test
    void aParameterThatDoesNotApplyIsClearedSoItCannotSplitTheCache() {
        RowsKey companies = new RowsKey(Kind.COMPANIES, 10, 1L, Region.JPN, false);
        assertNull(companies.region());
        assertEquals(new RowsKey(Kind.COMPANIES, 10, 1L, null, false), companies);

        RowsKey names = new RowsKey(Kind.NAMES, 10, 1L, null, true);
        assertFalse(names.real());
        assertEquals(new RowsKey(Kind.NAMES, 10, 1L, null, false), names);
    }

    @Test
    void peopleDoNotDependOnTodaysDate() {
        // faux-person picks birth dates relative to its clock's today. The app
        // pins that clock, so its people are those of the reference date...
        RowsKey key = new RowsKey(Kind.PEOPLE, 300, 42L, null, false);
        List<?> app = Kind.PEOPLE.generate(key);
        assertEquals(PersonGenerator.builder().seed(42L).clock(fixedOn(Kind.REFERENCE_DATE)).build().next(300), app);
        // ...and not of whatever day it is. A year on, the same seed would otherwise differ.
        assertNotEquals(PersonGenerator.builder().seed(42L).clock(fixedOn(Kind.REFERENCE_DATE.plusYears(1)))
                .build().next(300), app);
    }

    private static Clock fixedOn(LocalDate date) {
        return Clock.fixed(date.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC);
    }

    @Test
    void everyoneWorksForTheCompanyAtThatPositionAmongEveryCompany() {
        for (boolean real : new boolean[] {false, true}) {
            Company chosen = Kind.allCompanies(real).get(16);
            RowsKey key = new RowsKey(Kind.PEOPLE, 60, 3L, null, real, new Employer(17));
            List<?> people = Kind.PEOPLE.generate(key);
            List<?> own = Kind.PEOPLE.generate(new RowsKey(Kind.PEOPLE, 60, 3L, null, real));
            assertEquals(60, people.size());
            for (int i = 0; i < people.size(); i++) {
                Person hired = (Person) people.get(i);
                Person before = (Person) own.get(i);
                assertEquals(chosen, hired.employer(), "real=" + real);
                assertTrue(hired.email().endsWith("@" + chosen.domain()), hired.email());
                // Everything else is the person the seed gives anyway.
                assertEquals(before.name(), hired.name());
                assertEquals(before.dateOfBirth(), hired.dateOfBirth());
                assertEquals(before.address(), hired.address());
                assertEquals(before.jobTitle(), hired.jobTitle());
                assertEquals(before.email().substring(0, before.email().indexOf('@')),
                        hired.email().substring(0, hired.email().indexOf('@')));
            }
            assertEquals(people, Kind.PEOPLE.generate(key), "the same key gives the same people");
        }
    }

    @Test
    void anEmployerSplitsThePeopleCacheButNotTheOtherKinds() {
        Employer employer = new Employer(3);
        assertNotEquals(new RowsKey(Kind.PEOPLE, 10, 1L, null, false),
                new RowsKey(Kind.PEOPLE, 10, 1L, null, false, employer));
        assertNotEquals(new RowsKey(Kind.PEOPLE, 10, 1L, null, false, new Employer(4)),
                new RowsKey(Kind.PEOPLE, 10, 1L, null, false, employer));
        assertNull(new RowsKey(Kind.COMPANIES, 10, 1L, null, false, employer).employer());
        assertNull(new RowsKey(Kind.NAMES, 10, 1L, null, false, employer).employer());
    }

    @Test
    void agesAreOnThePageButNotInTheDownloadsBecauseTheyChangeWithTheDate() {
        assertEquals(List.of("firstName", "lastName", "nativeName", "gender", "region", "dateOfBirth", "age", "email",
                "phone", "street", "city", "state", "postalCode", "country", "jobTitle", "employer", "employerCity",
                "employerState", "employerCountry", "employerDomain"),
                Kind.PEOPLE.columns().stream().map(Column::key).toList());
        assertEquals(List.of("firstName", "lastName", "nativeName", "gender", "region", "dateOfBirth", "email",
                "phone", "street", "city", "state", "postalCode", "country", "jobTitle", "employer", "employerCity",
                "employerState", "employerCountry", "employerDomain"),
                Kind.PEOPLE.exportedColumns().stream().map(Column::key).toList());
    }

    @Test
    void anAgeIsWholeYearsCountingABirthdayOnTheDay() {
        java.time.LocalDate born = java.time.LocalDate.of(1990, 6, 15);
        assertEquals(35, Kind.ageOn(born, java.time.LocalDate.of(2026, 6, 14)));
        assertEquals(36, Kind.ageOn(born, java.time.LocalDate.of(2026, 6, 15)));
        java.time.LocalDate leapling = java.time.LocalDate.of(2000, 2, 29);
        assertEquals(25, Kind.ageOn(leapling, java.time.LocalDate.of(2026, 2, 28)));
        assertEquals(26, Kind.ageOn(leapling, java.time.LocalDate.of(2026, 3, 1)));
    }

    /** Youngest first: by date of birth, latest first, so the order is the same on any day. */
    @Test
    void sortingByAgeIsSortingByDateOfBirthTheOtherWay() {
        RowsKey rows = new RowsKey(Kind.PEOPLE, 200, 7L, null, false);
        List<?> people = Kind.PEOPLE.generate(rows);
        Column age = Kind.PEOPLE.column("age").orElseThrow();
        Column dob = Kind.PEOPLE.column("dateOfBirth").orElseThrow();
        List<Object> byAge = new java.util.ArrayList<>(people);
        byAge.sort(age.comparator());
        for (int i = 1; i < byAge.size(); i++) {
            assertTrue(dob.comparator().compare(byAge.get(i - 1), byAge.get(i)) >= 0, "latest birth first");
        }
    }

    /** The page shows the region's description and sorts by it; the downloads keep the code. */
    @Test
    void theRegionShowsItsDescriptionButExportsItsCode() {
        Column region = Kind.PEOPLE.column("region").orElseThrow();
        Object person = Kind.PEOPLE.generate(new RowsKey(Kind.PEOPLE, 1, 3L, org.tauasa.faux.model.Region.ROK, false))
                .get(0);
        assertEquals("ROK", region.valueOf(person));
        assertEquals("South Korea", region.shownOf(person));
        assertEquals("Region", region.tableTitle());
        Column dob = Kind.PEOPLE.column("dateOfBirth").orElseThrow();
        assertEquals("DOB", dob.tableTitle());
        assertEquals("Date of birth", dob.title(), "the downloads' header stays the same");
    }

    @Test
    void companiesAreEveryCompanyOnceShuffledByTheSeed() {
        for (boolean real : new boolean[] {false, true}) {
            List<?> shuffled = Kind.COMPANIES.generate(new RowsKey(Kind.COMPANIES, 0, 8L, null, real));
            List<Company> all = Kind.allCompanies(real);
            assertEquals(all.size(), shuffled.size(), "every company");
            assertEquals(java.util.Set.copyOf(all), java.util.Set.copyOf(shuffled), "each once");
            assertNotEquals(all, shuffled, "not in the data's order");
            assertEquals(shuffled, Kind.COMPANIES.generate(new RowsKey(Kind.COMPANIES, 0, 8L, null, real)),
                    "the same seed gives the same order");
            assertNotEquals(shuffled, Kind.COMPANIES.generate(new RowsKey(Kind.COMPANIES, 0, 9L, null, real)));
        }
        assertTrue(Kind.allCompanies(false).size() > 15_000, "faux-person 1.0.0's 20,000");
    }

    @Test
    void companiesHaveNoCountSoItCannotSplitTheirCache() {
        assertEquals(new RowsKey(Kind.COMPANIES, 0, 1L, null, false),
                new RowsKey(Kind.COMPANIES, 500, 1L, null, false));
    }

    @Test
    void venuesAreEveryVenueOnceShuffledByTheSeed() {
        for (boolean real : new boolean[] {false, true}) {
            List<?> shuffled = Kind.VENUES.generate(new RowsKey(Kind.VENUES, 0, 8L, null, real));
            List<org.tauasa.faux.model.Venue> all = Kind.allVenues(real);
            assertEquals(all.size(), shuffled.size(), "every venue");
            assertEquals(java.util.Set.copyOf(all), java.util.Set.copyOf(shuffled), "each once");
            assertNotEquals(all, shuffled, "not in the data's order");
            assertEquals(shuffled, Kind.VENUES.generate(new RowsKey(Kind.VENUES, 0, 8L, null, real)));
            assertNotEquals(shuffled, Kind.VENUES.generate(new RowsKey(Kind.VENUES, 0, 9L, null, real)));
        }
        assertTrue(Kind.allVenues(false).size() >= 10_000, "faux-person 0.10.0's venues");
        assertTrue(Kind.allVenues(false).stream().allMatch(v -> v.name().endsWith(" [faux]")), "marked unless real");
        assertTrue(Kind.allVenues(true).stream().noneMatch(v -> v.name().endsWith(" [faux]")));
        // No region and no count, so neither can split the cache.
        assertEquals(new RowsKey(Kind.VENUES, 0, 1L, null, false),
                new RowsKey(Kind.VENUES, 500, 1L, org.tauasa.faux.model.Region.JPN, false));
    }

    @Test
    void aVenuesCapacityShowsWithThousandsAndEmptyWhenUnknown() {
        Column capacity = Kind.VENUES.column("capacity").orElseThrow();
        org.tauasa.faux.model.Address a = new org.tauasa.faux.model.Address("", "Paris", "", "", "FR");
        var big = new org.tauasa.faux.model.Venue("Hall", "arena", "", a, 48.8, 2.3, "", 19500);
        var unknown = new org.tauasa.faux.model.Venue("Salle", "theatre", "", a, 48.8, 2.3, "", 0);
        assertEquals("19,500", capacity.shownOf(big));
        assertEquals(19500, capacity.valueOf(big), "the downloads keep the number");
        assertEquals("", capacity.shownOf(unknown));
    }
}
