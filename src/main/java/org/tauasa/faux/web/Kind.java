package org.tauasa.faux.web;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;

import org.tauasa.faux.CompanyGenerator;
import org.tauasa.faux.NameGenerator;
import org.tauasa.faux.PersonGenerator;
import org.tauasa.faux.VenueGenerator;
import org.tauasa.faux.model.Company;
import org.tauasa.faux.model.Name;
import org.tauasa.faux.model.NativeName;
import org.tauasa.faux.model.Person;
import org.tauasa.faux.model.Venue;

/**
 * What a page generates: its path, its columns, which parameters apply to it,
 * and how faux-person makes its rows.
 */
public enum Kind {
    // faux-person-fx's people columns. Age is on the page only: an age changes
    // with the date, and a seed's downloads must be the same on any day.
    PEOPLE("people", "People", true, true, "lastName", List.of(
            Column.of(Person.class, "First name", Person::firstName),
            Column.of(Person.class, "Last name", Person::lastName),
            Column.of(Person.class, "Native name", p -> nativeName(p.name())),
            // Enums show and sort by name, A to Z, not in declaration order.
            Column.of(Person.class, "Gender", p -> p.gender().name()),
            // The page shows a region's description and sorts by it; the downloads keep its code.
            Column.of(Person.class, "Region", p -> p.region().name())
                    .shown(Person.class, p -> p.region().description())
                    .sortedBy(Person.class, p -> p.region().description()),
            // DOB in the table; the downloads keep "Date of birth", and the key stays dateOfBirth.
            Column.of(Person.class, "Date of birth", Person::dateOfBirth).tableTitle("DOB"),
            // Whole years today. It sorts by date of birth, latest first, so the youngest come
            // first and the order is the same on any day, as a seed's must be.
            Column.of(Person.class, "Age", p -> -p.dateOfBirth().toEpochDay())
                    .shown(Person.class, p -> ageOn(p.dateOfBirth(), today()))
                    .tableOnly(),
            Column.of(Person.class, "Email", Person::email),
            Column.of(Person.class, "Phone", Person::phone),
            Column.of(Person.class, "Street", p -> p.address().street()),
            Column.of(Person.class, "City", p -> p.address().city()),
            Column.of(Person.class, "State", p -> p.address().state()),
            Column.of(Person.class, "Postal code", p -> p.address().postalCode()),
            Column.of(Person.class, "Country", p -> p.address().country()),
            Column.of(Person.class, "Job title", Person::jobTitle),
            Column.of(Person.class, "Employer", p -> p.employer().name()),
            Column.of(Person.class, "Employer city", p -> p.employer().address().city()),
            Column.of(Person.class, "Employer state", p -> p.employer().address().state()),
            Column.of(Person.class, "Employer country", p -> p.employer().address().country()),
            Column.of(Person.class, "Employer domain", p -> p.employer().domain()))) {
        @Override
        List<?> generate(RowsKey key) {
            PersonGenerator.Builder builder = PersonGenerator.builder()
                    .region(key.region()).realCompanies(key.real()).seed(key.seed()).clock(REFERENCE_CLOCK);
            List<Person> people = builder.build().next(key.count());
            return key.employer() == null ? people : key.employer().hire(people, key.real());
        }

        @Override
        public boolean usesEmployer() {
            return true;
        }
    },

    // Every company once, shuffled by the seed: a list to browse and filter, not a draw. It opens
    // in that shuffled order, with no column sorted.
    COMPANIES("companies", "Companies", false, true, null, List.of(
            Column.of(Company.class, "Name", Company::name),
            Column.of(Company.class, "City", c -> c.address().city()),
            Column.of(Company.class, "State", c -> c.address().state()),
            Column.of(Company.class, "Country", c -> c.address().country()),
            Column.of(Company.class, "Domain", Company::domain))) {
        @Override
        List<?> generate(RowsKey key) {
            List<Company> shuffled = new ArrayList<>(allCompanies(key.real()));
            // java.util.Random's sequence is fixed by its specification, so a seed gives the same
            // order on any JVM.
            Collections.shuffle(shuffled, new Random(key.seed()));
            return shuffled;
        }

        @Override
        public boolean filtersByName() {
            return true;
        }

        @Override
        public boolean usesCount() {
            return false;
        }
    },

    // Every venue once, shuffled by the seed, as Companies is: a list to browse and filter. The real
    // switch gives real venue names and websites; off, each is marked as a company is.
    VENUES("venues", "Venues", false, true, null, List.of(
            Column.of(Venue.class, "Name", Venue::name),
            Column.of(Venue.class, "Kind", Venue::kind),
            Column.of(Venue.class, "Street", v -> v.address().street()),
            Column.of(Venue.class, "City", v -> v.address().city()),
            Column.of(Venue.class, "State", v -> v.address().state()),
            Column.of(Venue.class, "Postal code", v -> v.address().postalCode()),
            Column.of(Venue.class, "Country", v -> v.address().country()),
            Column.of(Venue.class, "Latitude", Venue::latitude),
            Column.of(Venue.class, "Longitude", Venue::longitude),
            Column.of(Venue.class, "Website", Venue::website),
            // 0 means the data doesn't say: the table shows it empty, and it sorts first.
            Column.of(Venue.class, "Capacity", Venue::capacity)
                    .shown(Venue.class, v -> v.capacity() == 0 ? "" : String.format("%,d", v.capacity())),
            Column.of(Venue.class, "Description", Venue::description))) {
        @Override
        List<?> generate(RowsKey key) {
            List<Venue> shuffled = new ArrayList<>(allVenues(key.real()));
            Collections.shuffle(shuffled, new Random(key.seed()));
            return shuffled;
        }

        @Override
        public boolean filtersByName() {
            return true;
        }

        @Override
        public boolean usesCount() {
            return false;
        }
    },

    NAMES("names", "Names", true, false, "lastName", List.of(
            Column.of(Name.class, "First name", Name::firstName),
            Column.of(Name.class, "Last name", Name::lastName),
            Column.of(Name.class, "Native name", Kind::nativeName))) {
        @Override
        List<?> generate(RowsKey key) {
            NameGenerator.Builder builder = NameGenerator.builder().region(key.region()).seed(key.seed());
            return builder.build().next(key.count());
        }
    };

    /**
     * The "today" faux-person works out birth dates from. Fixed, because
     * faux-person's default is the system clock: with it, the same seed would
     * give people born a day later for each day that passes.
     */
    /**
     * The whole name in its own script, as faux-person 0.3.0 gives it: Hangul
     * for a South Korean (전영민), and "" for every other region.
     */
    static String nativeName(Name n) {
        return n.nativeName().map(NativeName::fullName).orElse("");
    }

    /**
     * Where today's date comes from, for ages: the system clock in UTC. Tests set
     * a fixed one, and set it back after.
     */
    private static volatile Clock todayClock = Clock.systemUTC();

    /** Today's date in UTC: the date the page's ages are counted to. */
    public static LocalDate today() {
        return LocalDate.now(todayClock);
    }

    static void todayClock(Clock clock) {
        todayClock = clock;
    }

    /** Whole years from a date of birth to a date: a birthday on that date counts. */
    static int ageOn(LocalDate dateOfBirth, LocalDate on) {
        return java.time.Period.between(dateOfBirth, on).getYears();
    }

    public static final LocalDate REFERENCE_DATE = LocalDate.of(2026, 1, 1);
    static final Clock REFERENCE_CLOCK = Clock.fixed(REFERENCE_DATE.atStartOfDay(ZoneOffset.UTC).toInstant(),
            ZoneOffset.UTC);

    private final String path;
    private final String title;
    private final boolean usesRegion;
    private final boolean usesReal;
    private final String defaultSort;
    private final List<Column> columns;

    Kind(String path, String title, boolean usesRegion, boolean usesReal, String defaultSort, List<Column> columns) {
        this.path = path;
        this.title = title;
        this.usesRegion = usesRegion;
        this.usesReal = usesReal;
        this.defaultSort = defaultSort;
        this.columns = columns;
    }

    /** Makes the rows a key names. Deterministic: the same key gives equal rows. */
    abstract List<?> generate(RowsKey key);

    /** "people": the path under the context path, and the file name's start. */
    public String path() {
        return path;
    }

    /** "People": the tab's title. */
    public String title() {
        return title;
    }

    /** Whether the region parameter applies. */
    public boolean usesRegion() {
        return usesRegion;
    }

    /** Whether the real parameter applies: real company names on People and Companies, real venues on Venues. */
    public boolean usesReal() {
        return usesReal;
    }

    /** Whether the employer parameters apply: one company for everyone. */
    public boolean usesEmployer() {
        return false;
    }

    /** Whether the {@code count} parameter applies. Companies and Venues show every one, so they have no count. */
    public boolean usesCount() {
        return true;
    }

    /**
     * Every company faux-person has, once each, in its data's order: what the Companies page
     * shuffles, and what an {@code employer} position counts in. Marked unless {@code real}.
     */
    public static List<Company> allCompanies(boolean real) {
        return real ? AllCompanies.REAL : AllCompanies.MARKED;
    }

    /** Made on first use, once. */
    private static final class AllCompanies {
        static final List<Company> REAL = CompanyGenerator.builder().realCompanies(true).build().all();
        static final List<Company> MARKED = CompanyGenerator.builder().realCompanies(false).build().all();
    }

    /** Every venue faux-person has, once each, in its data's order, marked unless {@code real}. */
    public static List<Venue> allVenues(boolean real) {
        return real ? AllVenues.REAL : AllVenues.MARKED;
    }

    /** Made on first use, once. */
    private static final class AllVenues {
        static final List<Venue> REAL = VenueGenerator.builder().realVenues(true).build().all();
        static final List<Venue> MARKED = VenueGenerator.builder().realVenues(false).build().all();
    }

    /** Whether the {@code name} filter applies: only rows whose name starts with it. */
    public boolean filtersByName() {
        return false;
    }

    /** The columns, in the order shown. */
    public List<Column> columns() {
        return columns;
    }

    /**
     * The columns the downloads have: every column but those on the page only,
     * such as Age. A file's layout doesn't depend on the seed or the day.
     */
    public List<Column> exportedColumns() {
        return columns.stream().filter(Column::exported).toList();
    }

    /**
     * The columns the page's table shows for these rows: all of them, less
     * Native name when none of the rows has one. Downloads keep every exported
     * column, so a file's layout doesn't depend on the seed.
     */
    public List<Column> shownColumns(List<?> rows) {
        return columns.stream()
                .filter(c -> !c.key().equals(NATIVE_NAME) || rows.stream().anyMatch(r -> !"".equals(c.valueOf(r))))
                .toList();
    }

    /** Whether a column holds names in their own script, which may run right to left. */
    public static boolean ownScript(Column column) {
        return column.key().equals(NATIVE_NAME);
    }

    private static final String NATIVE_NAME = "nativeName";

    /** Whether a column's header and cells are centered in the table: Age, a short number. */
    public static boolean centered(Column column) {
        return column.key().equals("age");
    }

    /** The column the table opens sorted by, or {@code null} for the order generated (Companies, Venues). */
    public Column defaultSort() {
        return defaultSort == null ? null : column(defaultSort).orElseThrow();
    }

    /** The column with this key. */
    public Optional<Column> column(String key) {
        return columns.stream().filter(c -> c.key().equals(key)).findFirst();
    }

    /** The kind at this path. */
    public static Optional<Kind> forPath(String path) {
        for (Kind kind : values()) {
            if (kind.path.equals(path)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }
}
