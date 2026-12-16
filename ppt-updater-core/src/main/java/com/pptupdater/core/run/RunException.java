package com.pptupdater.core.run;

import java.util.List;

/**
 * The run could not start or the output could not be written (invalid
 * configuration or parameters, template not readable, output not writable). Errors of individual
 * bindings, on the other hand, do not stop the run.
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

    /** The run was cancelled (recognizable independently of the language of the message). */
    public static RunException cancelled(String message) {
        return new RunException(List.of(message), true);
    }

    public RunException(String problem, Throwable cause) {
        super(problem, cause);
        this.problems = List.of(problem);
        this.cancelled = false;
    }

    /** {@code true} if the run was cancelled. */
    public boolean isCancelled() {
        return cancelled;
    }

    public List<String> problems() {
        return problems;
    }
}
