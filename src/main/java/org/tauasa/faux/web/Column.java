package org.tauasa.faux.web;

import java.util.Comparator;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;

/**
 * One column: its title, its key, and the value it has for a row. The page's
 * table can show a column differently from the downloads: under its own
 * header, with its own text for a cell, or not in the downloads at all. A
 * column sorts by its sort value, which is {@link Comparable}, so a date sorts
 * as a date.
 *
 * @param title      the header in the downloads, as faux-person-fx shows it
 * @param key        the {@code sort} parameter's value and the JSON key: the title in camelCase unless set
 * @param value      the value a download has for a row, never {@code null}
 * @param tableTitle the header in the page's table
 * @param shown      the value the page's table shows for a row
 * @param sortValue  what the column sorts by, on the page and in the downloads
 * @param exported   whether the downloads have the column
 */
public record Column(String title, String key, Function<Object, ? extends Comparable<?>> value, String tableTitle,
        Function<Object, ?> shown, Function<Object, ? extends Comparable<?>> sortValue, boolean exported) {

    /**
     * The order every column sorts in, as in faux-person-fx: text ignoring
     * case, then by its exact characters, so equal-looking values keep a fixed
     * order. Anything else by its natural order.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final Comparator<Object> VALUE_ORDER = (a, b) -> {
        if (a instanceof String s && b instanceof String t) {
            int c = String.CASE_INSENSITIVE_ORDER.compare(s, t);
            return c != 0 ? c : s.compareTo(t);
        }
        return ((Comparable) a).compareTo(b);
    };

    public Column {
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(tableTitle, "tableTitle");
        Objects.requireNonNull(shown, "shown");
        Objects.requireNonNull(sortValue, "sortValue");
    }

    /**
     * A column of {@code type} rows, keyed by its title in camelCase, that the
     * table and the downloads show the same way and that sorts by its value.
     */
    public static <T> Column of(Class<T> type, String title, Function<T, ? extends Comparable<?>> value) {
        Function<Object, ? extends Comparable<?>> v = row -> value.apply(type.cast(row));
        return new Column(title, keyOf(title), v, title, v, v, true);
    }

    /** This column under another header in the page's table; the downloads keep its title and key. */
    public Column tableTitle(String header) {
        return new Column(title, key, value, header, shown, sortValue, exported);
    }

    /** This column showing other text in the page's table; the downloads keep its value. */
    public <T> Column shown(Class<T> type, Function<T, ?> text) {
        return new Column(title, key, value, tableTitle, row -> text.apply(type.cast(row)), sortValue, exported);
    }

    /** This column sorting by something other than its value. */
    public <T> Column sortedBy(Class<T> type, Function<T, ? extends Comparable<?>> order) {
        return new Column(title, key, value, tableTitle, shown, row -> order.apply(type.cast(row)), exported);
    }

    /** This column on the page only: the downloads leave it out. */
    public Column tableOnly() {
        return new Column(title, key, value, tableTitle, shown, sortValue, false);
    }

    /** This column's value for a row, as the downloads have it. */
    public Object valueOf(Object row) {
        return value.apply(row);
    }

    /** What the page's table shows for a row. */
    public Object shownOf(Object row) {
        return shown.apply(row);
    }

    /** Rows in this column's ascending order. */
    public Comparator<Object> comparator() {
        return (a, b) -> VALUE_ORDER.compare(sortValue.apply(a), sortValue.apply(b));
    }

    /** "Date of birth" becomes "dateOfBirth". */
    public static String keyOf(String title) {
        StringBuilder key = new StringBuilder();
        for (String word : title.trim().split("[^\\p{Alnum}]+")) {
            if (word.isEmpty()) {
                continue;
            }
            String lower = word.toLowerCase(Locale.ROOT);
            key.append(key.length() == 0 ? lower : Character.toUpperCase(lower.charAt(0)) + lower.substring(1));
        }
        return key.toString();
    }
}
