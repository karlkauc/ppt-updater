package com.pptupdater.core.run;

import static com.pptupdater.core.i18n.I18n.tr;

/** Ergebnis eines Bindings im Protokoll. */
public enum BindingStatus {
    /** Ohne Auffälligkeiten befüllt. */
    OK,
    /** Befüllt, aber mit Hinweisen, die geprüft werden sollten. */
    WARNING,
    /** Nicht befüllt; das Shape ist wie in der Vorlage. */
    ERROR,
    /** Manuell gepflegt, absichtlich nicht befüllt. */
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
