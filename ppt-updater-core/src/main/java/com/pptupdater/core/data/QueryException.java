package com.pptupdater.core.data;

/** A query could not be run. The message is meant for the report. */
public class QueryException extends Exception {

    private static final long serialVersionUID = 1L;

    public QueryException(String message) {
        super(message);
    }

    public QueryException(String message, Throwable cause) {
        super(message, cause);
    }
}
