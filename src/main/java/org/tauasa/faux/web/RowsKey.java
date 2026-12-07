package org.tauasa.faux.web;

import java.util.Objects;

import org.tauasa.faux.model.Region;

/**
 * What decides which rows are generated, and so the rows cache's key. A
 * parameter that doesn't apply to the kind is cleared, so it can't split the
 * cache: companies with any region are the same companies.
 *
 * @param kind   what to generate
 * @param count  how many rows
 * @param seed   the seed, given or chosen
 * @param region one region, or {@code null} for mixed
 * @param real     real employer names and domains
 * @param employer the one company every person works for, or {@code null} for each their own
 */
public record RowsKey(Kind kind, int count, long seed, Region region, boolean real, Employer employer) {

    public RowsKey {
        Objects.requireNonNull(kind, "kind");
        if (!kind.usesRegion()) {
            region = null;
        }
        if (!kind.usesReal()) {
            real = false;
        }
        if (!kind.usesEmployer()) {
            employer = null;
        }
        if (!kind.usesCount()) {
            count = 0;
        }
    }

    /** Rows whose people each have their own employer. */
    public RowsKey(Kind kind, int count, long seed, Region region, boolean real) {
        this(kind, count, seed, region, real, null);
    }

    /**
     * The rows key in the order a {@code sort} and {@code dir} give, or as generated when
     * {@code sort} is {@code null}.
     *
     * @param name only rows whose name starts with this, any case, or {@code null} for every row
     */
    public record Sorted(RowsKey rows, String sort, boolean descending, String name) {

        public Sorted {
            if (!rows.kind().filtersByName() || (name != null && name.isEmpty())) {
                name = null;
            }
        }

        /** Every row, in that order. */
        public Sorted(RowsKey rows, String sort, boolean descending) {
            this(rows, sort, descending, null);
        }
    }

    /**
     * A finished body: sorted rows in one export format.
     *
     * @param zip the file inside a zip archive rather than the file itself
     */
    public record Body(Sorted sorted, Format format, boolean zip) {

        /** The file's name, {@code people-42.csv}: the one inside the archive when there is one. */
        public String fileName() {
            return sorted.rows().kind().path() + "-" + sorted.rows().seed() + "."
                    + (zip ? format.zippedExtension() : format.extension());
        }

        /** The name to save the body under: {@link #fileName}, with {@code .zip} after it for an archive. */
        public String downloadName() {
            return zip ? fileName() + ".zip" : fileName();
        }
    }
}
