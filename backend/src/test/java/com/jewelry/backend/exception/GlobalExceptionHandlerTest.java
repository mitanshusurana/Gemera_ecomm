package com.jewelry.backend.exception;

import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.jpa.JpaSystemException;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A database error must never reach the client as SQL. On 15 December 2026 a
 * product description over 255 characters came back as
 * "could not execute statement [ERROR: value too long for type character
 * varying(255)] [update products set acquisition_cost=?,...".
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private static final String LEAK = "could not execute statement [ERROR: value too long for type character "
            + "varying(255)] [update products set acquisition_cost=?,artist_name=?,asana=? where id=?]";

    private static void assertNoSql(ProblemDetail problem) {
        String body = problem.getDetail() + " " + problem.getProperties();
        assertThat(body).doesNotContainIgnoringCase("update products")
                .doesNotContain("varying").doesNotContain("acquisition_cost").doesNotContain("ERROR:");
    }

    @Test
    void aValueThatIsTooLongIsA400WithAFixedSentence() {
        var ex = new DataIntegrityViolationException(LEAK,
                new SQLException("ERROR: value too long for type character varying(255)", "22001"));
        ProblemDetail problem = handler.handleDatabaseException(ex);
        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(problem.getDetail()).contains("too long");
        assertThat(problem.getProperties()).containsEntry("message", problem.getDetail());
        assertNoSql(problem);
    }

    @Test
    void aDuplicateIsA400ThatSaysSo() {
        var ex = new DataIntegrityViolationException("could not execute statement [insert into users (email) values (?)]",
                new SQLException("ERROR: duplicate key value violates unique constraint \"uk_email\"", "23505"));
        ProblemDetail problem = handler.handleDatabaseException(ex);
        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(problem.getDetail()).contains("already in use");
        assertThat(problem.getDetail()).doesNotContain("uk_email").doesNotContain("insert into");
    }

    @Test
    void anUnclassifiedDatabaseFailureIsA500WithoutDetails() {
        var ex = new JpaSystemException(new RuntimeException("JDBC connection reset: select * from products"));
        ProblemDetail problem = handler.handleDatabaseException(ex);
        assertThat(problem.getStatus()).isEqualTo(500);
        assertThat(problem.getDetail()).doesNotContain("select").doesNotContain("JDBC");
    }

    @Test
    void theSqlStateIsFoundAnywhereInTheCauseChain() {
        var deep = new RuntimeException("outer", new IllegalStateException("middle", new SQLException("x", "22001")));
        assertThat(GlobalExceptionHandler.sqlStateOf(deep)).isEqualTo("22001");
        assertThat(GlobalExceptionHandler.sqlStateOf(new RuntimeException("no sql here"))).isNull();
    }

    @Test
    void aMissingEntityKeepsItsOwn404Message() {
        // EntityNotFoundException is a PersistenceException too; its dedicated handler must stay the one used.
        ProblemDetail problem = handler.handleEntityNotFoundException(new EntityNotFoundException("Product not found"));
        assertThat(problem.getStatus()).isEqualTo(404);
        assertThat(problem.getDetail()).isEqualTo("Product not found");
    }
}
