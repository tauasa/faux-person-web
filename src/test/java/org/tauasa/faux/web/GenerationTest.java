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
        assertEquals(200, first.size());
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
    void everyoneWorksForTheCompanyTheCompaniesPageShowsAtThatPosition() {
        for (boolean real : new boolean[] {false, true}) {
            List<?> companies = Kind.COMPANIES.generate(new RowsKey(Kind.COMPANIES, 40, 8L, null, real));
            Company chosen = (Company) companies.get(16);
            RowsKey key = new RowsKey(Kind.PEOPLE, 60, 3L, null, real, new Employer(8L, 17));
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
                assertEquals(before.email().substring(0, before.email().indexOf('@')),
                        hired.email().substring(0, hired.email().indexOf('@')));
            }
            assertEquals(people, Kind.PEOPLE.generate(key), "the same key gives the same people");
        }
    }

    @Test
    void anEmployerSplitsThePeopleCacheButNotTheOtherKinds() {
        Employer employer = new Employer(8L, 3);
        assertNotEquals(new RowsKey(Kind.PEOPLE, 10, 1L, null, false),
                new RowsKey(Kind.PEOPLE, 10, 1L, null, false, employer));
        assertNotEquals(new RowsKey(Kind.PEOPLE, 10, 1L, null, false, new Employer(8L, 4)),
                new RowsKey(Kind.PEOPLE, 10, 1L, null, false, employer));
        assertNull(new RowsKey(Kind.COMPANIES, 10, 1L, null, false, employer).employer());
        assertNull(new RowsKey(Kind.NAMES, 10, 1L, null, false, employer).employer());
    }

    @Test
    void peopleHaveNoAgeColumnBecauseItWouldChangeWithTheDate() {
        assertEquals(List.of("firstName", "lastName", "nativeName", "gender", "region", "dateOfBirth", "email", "phone",
                "street", "city", "state", "postalCode", "country", "employer", "employerCity", "employerState",
                "employerCountry", "employerDomain"), Kind.PEOPLE.columns().stream().map(Column::key).toList());
    }
}
