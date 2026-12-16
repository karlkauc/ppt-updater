package com.pptupdater.core.pdf;

/** The PDF could not be created; the message is meant for users. */
public final class PdfException extends Exception {

    public PdfException(String message) {
        super(message);
    }

    public PdfException(String message, Throwable cause) {
        super(message, cause);
    }
}
