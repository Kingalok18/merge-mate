package com.mergemate.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Throw this anywhere to return a clean JSON error with the given HTTP status. */
@Getter
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }
}
