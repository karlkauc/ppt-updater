package com.pptupdater.core.run;

import java.util.List;

/**
 * Der Lauf konnte nicht starten oder die Ausgabe nicht geschrieben werden (ungültige
 * Konfiguration oder Parameter, Vorlage nicht lesbar, Ausgabe nicht schreibbar). Fehler einzelner
 * Bindings brechen den Lauf dagegen nicht ab.
 */
public class RunException extends Exception {

    private static final long serialVersionUID = 1L;

    private final List<String> problems;
    private final boolean cancelled;

    public RunException(List<String> problems) {
        this(problems, false);
    }

    private RunException(List<String> problems, boolean cancelled) {
        super(String.join("; ", problems));
        this.problems = List.copyOf(problems);
        this.cancelled = cancelled;
    }

    /** Lauf wurde abgebrochen (unabhängig von der Sprache der Meldung erkennbar). */
    public static RunException cancelled(String message) {
        return new RunException(List.of(message), true);
    }

    public RunException(String problem, Throwable cause) {
        super(problem, cause);
        this.problems = List.of(problem);
        this.cancelled = false;
    }

    /** {@code true}, wenn der Lauf abgebrochen wurde. */
    public boolean isCancelled() {
        return cancelled;
    }

    public List<String> problems() {
        return problems;
    }
}
