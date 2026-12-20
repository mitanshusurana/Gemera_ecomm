package com.jewelry.backend.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

import java.net.URI;
import java.util.stream.Collectors;

import org.springframework.security.access.AccessDeniedException;
import jakarta.persistence.EntityNotFoundException;

@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDeniedException(AccessDeniedException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Access Denied");
        problemDetail.setTitle("Access Denied");
        problemDetail.setType(URI.create("https://www.caratloop.com/errors/access-denied"));
        return problemDetail;
    }

    /** Deactivated staff account: a clear 401 instead of the generic 400 below. */
    @ExceptionHandler(org.springframework.security.authentication.DisabledException.class)
    public ProblemDetail handleDisabledException(org.springframework.security.authentication.DisabledException ex) {
        String message = "This account has been deactivated.";
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, message);
        problemDetail.setTitle("Account deactivated");
        problemDetail.setType(URI.create("https://www.caratloop.com/errors/account-deactivated"));
        problemDetail.setProperty("message", message);
        return problemDetail;
    }

    /**
     * Bad input. More specific than the RuntimeException handler below, so it
     * wins for IllegalArgumentException. The body stays a ProblemDetail (the
     * existing shape, with "detail") and additionally carries "message", which
     * is what the storefront and admin read from error responses.
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleIllegalArgumentException(IllegalArgumentException ex) {
        String message = ex.getMessage() != null ? ex.getMessage() : "Bad request";
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, message);
        problemDetail.setTitle("Bad Request");
        problemDetail.setType(URI.create("https://www.caratloop.com/errors/bad-request"));
        problemDetail.setProperty("message", message);
        return problemDetail;
    }

    /**
     * A dependency we cannot reach right now (e.g. the payment gateway is not
     * configured). 503 tells the client to retry later rather than fix input.
     */
    @ExceptionHandler(IllegalStateException.class)
    public ProblemDetail handleIllegalStateException(IllegalStateException ex) {
        String message = ex.getMessage() != null ? ex.getMessage() : "Service unavailable";
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, message);
        problemDetail.setTitle("Service Unavailable");
        problemDetail.setType(URI.create("https://www.caratloop.com/errors/service-unavailable"));
        problemDetail.setProperty("message", message);
        return problemDetail;
    }

    @ExceptionHandler(EntityNotFoundException.class)
    public ProblemDetail handleEntityNotFoundException(EntityNotFoundException ex) {
        String message = ex.getMessage() != null ? ex.getMessage() : "Not found";
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, message);
        problemDetail.setTitle("Not Found");
        problemDetail.setType(URI.create("https://www.caratloop.com/errors/not-found"));
        problemDetail.setProperty("message", message);
        return problemDetail;
    }

    /**
     * Anything the database refused. The exception text carries the SQL
     * statement and column types, which is not a client's business, so the
     * response is one of a few fixed sentences chosen from the SQLSTATE and
     * the real cause goes to the log. These types are all RuntimeExceptions;
     * without this handler the one below would send their message verbatim.
     */
    @ExceptionHandler({
            org.springframework.dao.DataAccessException.class,
            jakarta.persistence.PersistenceException.class,
            org.springframework.transaction.TransactionSystemException.class})
    public ProblemDetail handleDatabaseException(RuntimeException ex) {
        String sqlState = sqlStateOf(ex);
        HttpStatus status = HttpStatus.BAD_REQUEST;
        String message;
        if ("22001".equals(sqlState)) {
            message = "One of the values is too long for its field. Shorten it and save again.";
        } else if ("23505".equals(sqlState)) {
            message = "That value is already in use; it has to be unique.";
        } else if (sqlState != null && sqlState.startsWith("23")) {
            message = "This change conflicts with existing data, so it was not saved.";
        } else if (sqlState != null && sqlState.startsWith("22")) {
            message = "One of the values is not valid for its field, so nothing was saved.";
        } else if (ex instanceof org.springframework.dao.InvalidDataAccessApiUsageException) {
            // a bad argument that only the repository layer noticed (a null id, an unknown sort field)
            message = "That request is not valid, so nothing was changed.";
        } else if (hasCause(ex, "OptimisticLock")) {
            status = HttpStatus.CONFLICT;
            message = "Someone else changed this at the same time. Reload and try again.";
        } else {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
            message = "The change could not be saved. Try again in a moment.";
        }
        java.util.logging.Logger.getLogger(GlobalExceptionHandler.class.getName()).log(
                status.is5xxServerError() ? java.util.logging.Level.SEVERE : java.util.logging.Level.WARNING,
                "Database refused a statement (SQLSTATE " + sqlState + ")", ex);
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, message);
        problemDetail.setTitle(status.is5xxServerError() ? "Server Error" : "Not saved");
        problemDetail.setType(URI.create("https://www.caratloop.com/errors/not-saved"));
        problemDetail.setProperty("message", message);
        return problemDetail;
    }

    /** SQLSTATE of the first SQLException in the cause chain, or null. */
    static String sqlStateOf(Throwable ex) {
        java.util.Set<Throwable> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Throwable t = ex; t != null && seen.add(t); t = t.getCause()) {
            if (t instanceof java.sql.SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
        }
        return null;
    }

    private static boolean hasCause(Throwable ex, String classNamePart) {
        java.util.Set<Throwable> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Throwable t = ex; t != null && seen.add(t); t = t.getCause()) {
            if (t.getClass().getSimpleName().contains(classNamePart)) {
                return true;
            }
        }
        return false;
    }

    /** A status chosen by the code itself (404, 409, ...); without this the RuntimeException handler would turn it into 400. */
    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ProblemDetail handleResponseStatus(org.springframework.web.server.ResponseStatusException ex) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) status = HttpStatus.BAD_REQUEST;
        String message = ex.getReason() != null ? ex.getReason() : status.getReasonPhrase();
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, message);
        problemDetail.setTitle(status.getReasonPhrase());
        problemDetail.setProperty("message", message);
        return problemDetail;
    }

    /**
     * Programming errors (a null where none was expected, a bad cast, an index out of range).
     * Their message is an implementation detail, so the client gets a plain 500 and the log
     * gets the stack trace. Services that reject input throw IllegalArgumentException or a
     * plain RuntimeException with a sentence, which the handler below still answers with 400.
     */
    @ExceptionHandler({NullPointerException.class, ClassCastException.class, IndexOutOfBoundsException.class,
            ArithmeticException.class, UnsupportedOperationException.class,
            java.util.ConcurrentModificationException.class, java.util.NoSuchElementException.class})
    public ProblemDetail handleProgrammingError(RuntimeException ex) {
        return handleException(ex);
    }

    @ExceptionHandler(RuntimeException.class)
    public ProblemDetail handleRuntimeException(RuntimeException ex) {
        HttpStatus status = HttpStatus.BAD_REQUEST;
        
        if (ex.getMessage() != null && (ex.getMessage().contains("not found") || ex.getMessage().contains("User not found"))) {
            status = HttpStatus.NOT_FOUND;
        }
        
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(status, ex.getMessage());
        problemDetail.setTitle("Runtime Exception");
        problemDetail.setType(URI.create("https://www.caratloop.com/errors/runtime-exception"));
        return problemDetail;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidationExceptions(MethodArgumentNotValidException ex) {
        String errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .collect(Collectors.joining(", "));
                
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Validation failed: " + errors);
        problemDetail.setTitle("Validation Error");
        problemDetail.setType(URI.create("https://www.caratloop.com/errors/validation-error"));
        return problemDetail;
    }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ProblemDetail handleMethodNotSupported(org.springframework.web.HttpRequestMethodNotSupportedException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.METHOD_NOT_ALLOWED, ex.getMessage());
        problemDetail.setTitle("Method Not Allowed");
        problemDetail.setType(URI.create("https://www.caratloop.com/errors/method-not-allowed"));
        return problemDetail;
    }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ProblemDetail handleNoResource(org.springframework.web.servlet.resource.NoResourceFoundException ex) {
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "No such endpoint");
        problemDetail.setTitle("Not Found");
        problemDetail.setType(URI.create("https://www.caratloop.com/errors/not-found"));
        return problemDetail;
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleException(Exception ex) {
        // The only place an unexpected failure is seen; without this line the
        // end-to-end run had to guess at a 500 from the outside.
        java.util.logging.Logger.getLogger(GlobalExceptionHandler.class.getName())
                .log(java.util.logging.Level.SEVERE, "Unhandled exception", ex);
        ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error");
        problemDetail.setTitle("Server Error");
        problemDetail.setType(URI.create("https://www.caratloop.com/errors/internal-server-error"));
        return problemDetail;
    }
}
