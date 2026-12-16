package com.pptupdater.core.data;

/** Eine Abfrage konnte nicht ausgeführt werden. Die Meldung ist für das Protokoll gedacht. */
public class QueryException extends Exception {

    private static final long serialVersionUID = 1L;

    public QueryException(String message) {
        super(message);
    }

    public QueryException(String message, Throwable cause) {
        super(message, cause);
    }
}
