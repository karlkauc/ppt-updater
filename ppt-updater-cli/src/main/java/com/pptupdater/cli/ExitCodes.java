package com.pptupdater.cli;

/** Exit codes for batch runs (F19). */
public final class ExitCodes {

    /** All bindings OK. */
    public static final int OK = 0;
    /** Output created, but with warnings. */
    public static final int WARNINGS = 1;
    /** Output created, but at least one binding failed. */
    public static final int BINDING_ERRORS = 2;
    /** No run possible: invocation, configuration, parameters or files are invalid. */
    public static final int NOT_RUN = 3;
    /** Unexpected internal error. */
    public static final int INTERNAL = 4;

    private ExitCodes() {
    }
}
