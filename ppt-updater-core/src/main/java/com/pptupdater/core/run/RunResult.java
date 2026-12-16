package com.pptupdater.core.run;

import java.nio.file.Path;

/**
 * Ergebnis eines Laufs.
 *
 * @param output     erzeugte Präsentation
 * @param reportFile Protokoll als JSON neben der Ausgabe; {@code null} beim Probelauf
 * @param report     Protokoll
 * @param passwordEnv Umgebungsvariable mit dem Kennwort, wenn die Ausgabe verschlüsselt ist, sonst {@code null}
 *                    (z. B. für die PDF-Erzeugung)
 */
public record RunResult(Path output, Path reportFile, RunReport report, String passwordEnv) {

    /** Unverschlüsselte Ausgabe. */
    public RunResult(Path output, Path reportFile, RunReport report) {
        this(output, reportFile, report, null);
    }

    /** Kennwort der Ausgabe aus der Umgebung; {@code null}, wenn sie nicht verschlüsselt ist. */
    public String password(java.util.function.Function<String, String> env) {
        return passwordEnv == null ? null : env.apply(passwordEnv);
    }
}
