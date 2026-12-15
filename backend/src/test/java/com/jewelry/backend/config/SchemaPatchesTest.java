package com.jewelry.backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SchemaPatchesTest {

    @Test
    void onlyPlainVarcharColumnsAreWidened() {
        assertThat(SchemaPatches.needsWidening("character varying", 255)).isTrue();
        assertThat(SchemaPatches.needsWidening("CHARACTER VARYING", 255L)).isTrue();
        assertThat(SchemaPatches.needsWidening("text", null)).isFalse();
        assertThat(SchemaPatches.needsWidening("CHARACTER LARGE OBJECT", 1_000_000_000L)).isFalse();
        // varchar with no limit (PostgreSQL) or a huge one (how H2's PostgreSQL mode stores TEXT) is already wide
        assertThat(SchemaPatches.needsWidening("character varying", null)).isFalse();
        assertThat(SchemaPatches.needsWidening("CHARACTER VARYING", 1_000_000_000L)).isFalse();
        assertThat(SchemaPatches.needsWidening(null, 255)).isFalse();
    }

    @Test
    void everyTargetIsAFixedLowercaseIdentifier() {
        // The names are concatenated into DDL, so they must stay literals of this shape.
        assertThat(SchemaPatches.LONG_TEXT).allSatisfy(target -> {
            assertThat(target).hasSize(2);
            assertThat(target[0]).matches("[a-z_]+");
            assertThat(target[1]).matches("[a-z_]+");
        });
    }

    @Test
    void widensAnExistingVarcharColumnKeepsItsDataAndIsSafeToRunAgain() {
        // An old database: description was created as varchar(255) before the entity said TEXT.
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
                "jdbc:h2:mem:schemapatches;MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", ""));
        jdbc.execute("CREATE TABLE products (id INT PRIMARY KEY, description VARCHAR(255), seo_description TEXT)");
        jdbc.update("INSERT INTO products (id, description) VALUES (1, 'short')");
        String longText = "x".repeat(1000);
        assertThatThrownBy(() -> jdbc.update("UPDATE products SET description = ? WHERE id = 1", longText))
                .isInstanceOf(DataAccessException.class);

        SchemaPatches patches = new SchemaPatches(jdbc);
        patches.run(null);

        assertThat(jdbc.queryForObject("SELECT description FROM products WHERE id = 1", String.class)).isEqualTo("short");
        jdbc.update("UPDATE products SET description = ? WHERE id = 1", longText);
        assertThat(jdbc.queryForObject("SELECT description FROM products WHERE id = 1", String.class)).hasSize(1000);
        java.util.Map<String, Object> column = jdbc.queryForMap(
                "SELECT data_type AS data_type, character_maximum_length AS max_length FROM information_schema.columns "
                        + "WHERE lower(table_name) = 'products' AND lower(column_name) = 'description'");
        assertThat(SchemaPatches.needsWidening(String.valueOf(column.get("data_type")), (Number) column.get("max_length")))
                .as("after widening the column is %s(%s)", column.get("data_type"), column.get("max_length"))
                .isFalse();

        // Columns the table does not have (the other targets) and a second run are both no-ops.
        patches.run(null);
        assertThat(jdbc.queryForObject("SELECT description FROM products WHERE id = 1", String.class)).hasSize(1000);
    }
}
