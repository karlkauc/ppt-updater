package com.pptupdater.core.run;

import java.nio.file.Path;

/**
 * Result of a run.
 *
 * @param output     generated presentation
 * @param reportFile report as JSON next to the output; {@code null} for a dry run
 * @param report     report
 * @param passwordEnv environment variable with the password if the output is encrypted, otherwise {@code null}
 *                    (e.g. for creating the PDF)
 */
public record RunResult(Path output, Path reportFile, RunReport report, String passwordEnv) {

    /** Unencrypted output. */
    public RunResult(Path output, Path reportFile, RunReport report) {
        this(output, reportFile, report, null);
    }

    /** Password of the output from the environment; {@code null} if it is not encrypted. */
    public String password(java.util.function.Function<String, String> env) {
        return passwordEnv == null ? null : env.apply(passwordEnv);
    }
}
