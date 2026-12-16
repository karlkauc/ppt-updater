package com.pptupdater.cli;

/** Exit-Codes für Batch-Läufe (F19). */
public final class ExitCodes {

    /** Alle Bindings OK. */
    public static final int OK = 0;
    /** Ausgabe erzeugt, aber mit Warnungen. */
    public static final int WARNINGS = 1;
    /** Ausgabe erzeugt, aber mindestens ein Binding ist fehlgeschlagen. */
    public static final int BINDING_ERRORS = 2;
    /** Kein Lauf möglich: Aufruf, Konfiguration, Parameter oder Dateien fehlerhaft. */
    public static final int NOT_RUN = 3;
    /** Unerwarteter interner Fehler. */
    public static final int INTERNAL = 4;

    private ExitCodes() {
    }
}
