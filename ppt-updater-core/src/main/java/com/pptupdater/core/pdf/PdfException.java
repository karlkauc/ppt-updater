package com.pptupdater.core.pdf;

/** PDF konnte nicht erzeugt werden; die Meldung ist für Anwender gedacht. */
public final class PdfException extends Exception {

    public PdfException(String message) {
        super(message);
    }

    public PdfException(String message, Throwable cause) {
        super(message, cause);
    }
}
