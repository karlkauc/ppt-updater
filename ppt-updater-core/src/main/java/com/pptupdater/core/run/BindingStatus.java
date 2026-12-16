package com.pptupdater.core.run;

import static com.pptupdater.core.i18n.I18n.tr;

/** Result of a binding in the report. */
public enum BindingStatus {
    /** Filled without anything noticeable. */
    OK,
    /** Filled, but with hints that should be checked. */
    WARNING,
    /** Not filled; the shape is as in the template. */
    ERROR,
    /** Maintained manually, deliberately not filled. */
    SKIPPED;

    public String label() {
        return switch (this) {
            case OK -> tr("OK");
            case WARNING -> tr("Warnung");
            case ERROR -> tr("Fehler");
            case SKIPPED -> tr("Übersprungen");
        };
    }
}
