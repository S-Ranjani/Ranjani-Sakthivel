package com.company.invoiceagent.api;

import jakarta.persistence.EntityNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.Instant;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Central exception-to-HTTP-response mapping for all controllers. Translates known
 * exception types into a status code and a small JSON error body instead of a raw
 * 500 stack trace.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** Maps lookup-by-id failures to 404 Not Found. */
    @ExceptionHandler({NoSuchElementException.class, EntityNotFoundException.class})
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, Object> handleNotFound(Exception exception) {
        return errorBody("NOT_FOUND", exception);
    }

    /** Maps invalid client input (bad field, missing header, oversized upload) to 400 Bad Request. */
    @ExceptionHandler({
            IllegalArgumentException.class,
            MethodArgumentNotValidException.class,
            MissingRequestHeaderException.class,
            MaxUploadSizeExceededException.class
    })
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, Object> handleBadRequest(Exception exception) {
        return errorBody("BAD_REQUEST", exception);
    }

    /** Maps state conflicts (e.g. an idempotency key reused with different data) to 409 Conflict. */
    @ExceptionHandler(IllegalStateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Map<String, Object> handleConflict(Exception exception) {
        return errorBody("CONFLICT", exception);
    }

    private Map<String, Object> errorBody(String code, Exception exception) {
        String message = exception.getMessage() == null ? code : exception.getMessage();
        return Map.of(
                "timestamp", Instant.now(),
                "code", code,
                "message", message);
    }
}
