package com.pptupdater.core.config;

/**
 * Password protection of the output (encryption like "Encrypt with Password" in PowerPoint).
 *
 * @param passwordEnv environment variable with the password; the password is never in the configuration
 */
public record ProtectionConfig(String passwordEnv) {
}
