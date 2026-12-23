package com.jewelry.backend.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Column changes that {@code ddl-auto=update} does not make.
 *
 * Hibernate's update mode adds tables and columns but never changes the type
 * of a column that already exists, and this project has no migration tool for
 * the store database. So a field that started life as a plain String (stored
 * as varchar(255)) and now carries {@code columnDefinition = "TEXT"} stays 255
 * characters wide on every database that was created before the change. This
 * runner widens those columns once at start-up. It only ever widens, checks
 * the current type first so later starts do nothing, and logs instead of
 * failing: a product description that is still short must not stop the shop.
 *
 * To add a column: give the entity field {@code columnDefinition = "TEXT"}
 * and list it in {@link #LONG_TEXT}.
 */
@Component
public class SchemaPatches implements ApplicationRunner {

    private static final Logger LOG = Logger.getLogger(SchemaPatches.class.getName());

    /** table, column: free text that outgrew varchar(255). Identifiers are fixed here, never taken from input. */
    static final List<String[]> LONG_TEXT = List.of(
            new String[] {"products", "description"},
            new String[] {"products", "seo_description"},
            new String[] {"products", "quality_description"},
            new String[] {"products", "historical_context"},
            new String[] {"products", "wastage_log"},
            new String[] {"products", "vendor_information"},
            new String[] {"custom_inquiries", "concept"},
            new String[] {"global_settings", "setting_value"});

    private final JdbcTemplate jdbc;

    public SchemaPatches(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        for (String[] target : LONG_TEXT) {
            widen(target[0], target[1]);
        }
    }

    /** Longest varchar this runner still treats as "short"; Hibernate's default for a String is 255. */
    static final long SHORT_VARCHAR = 4000;

    /**
     * True for the column Hibernate gives a plain String: a varchar with a
     * small length limit. A text or clob column is already wide, and so is a
     * varchar with no limit or a huge one (how H2's PostgreSQL mode reports
     * TEXT), which is what keeps a second run from doing anything.
     */
    static boolean needsWidening(String dataType, Number maxLength) {
        return dataType != null && dataType.trim().equalsIgnoreCase("character varying")
                && maxLength != null && maxLength.longValue() <= SHORT_VARCHAR;
    }

    private void widen(String table, String column) {
        try {
            List<java.util.Map<String, Object>> found = jdbc.queryForList(
                    "SELECT data_type AS data_type, character_maximum_length AS max_length "
                            + "FROM information_schema.columns "
                            + "WHERE lower(table_name) = ? AND lower(column_name) = ?",
                    table, column);
            if (found.isEmpty()) {
                return;
            }
            // Spring's column map is case-insensitive, so the keys read the same on PostgreSQL and H2.
            Object dataType = found.get(0).get("data_type");
            Object maxLength = found.get(0).get("max_length");
            if (!needsWidening(dataType == null ? null : dataType.toString(),
                    maxLength instanceof Number number ? number : null)) {
                return;
            }
            // SET DATA TYPE is the standard spelling; PostgreSQL and the H2 used by the tests both take it.
            // varchar to text keeps every value and does not rewrite the table in PostgreSQL.
            jdbc.execute("ALTER TABLE " + table + " ALTER COLUMN " + column + " SET DATA TYPE TEXT");
            LOG.info("Widened " + table + "." + column + " from varchar to text");
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not widen " + table + "." + column + "; it keeps its old length", e);
        }
    }
}
