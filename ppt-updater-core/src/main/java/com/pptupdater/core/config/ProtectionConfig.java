package com.pptupdater.core.config;

/**
 * Kennwortschutz der Ausgabe (Verschlüsselung wie „Mit Kennwort verschlüsseln“ in PowerPoint).
 *
 * @param passwordEnv Umgebungsvariable mit dem Kennwort; das Kennwort steht nie in der Konfiguration
 */
public record ProtectionConfig(String passwordEnv) {
}
