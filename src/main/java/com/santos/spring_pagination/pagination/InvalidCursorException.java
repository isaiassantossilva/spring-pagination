package com.santos.spring_pagination.pagination;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class InvalidCursorException extends ResponseStatusException {

    public InvalidCursorException(String cursor, Throwable cause) {
        super(HttpStatus.BAD_REQUEST, "Invalid cursor: " + cursor, cause);
    }
}
