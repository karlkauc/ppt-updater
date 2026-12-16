// Root-Projekt: Modulkonfiguration liegt in buildSrc (pptupdater.java-conventions)
plugins {
    alias(libs.plugins.shadow) apply false
    alias(libs.plugins.versions)
    alias(libs.plugins.dependency.check) apply false
}

// Nur stabile Versionen vorschlagen (keine alpha/beta/rc/ea/preview)
tasks.named<com.github.benmanes.gradle.versions.updates.DependencyUpdatesTask>("dependencyUpdates") {
    rejectVersionIf {
        Regex("(?i).*[.-](alpha|beta|rc|cr|m|ea|preview|snapshot)[.\\d-]*").matches(candidate.version)
    }
    notCompatibleWithConfigurationCache("Plugin unterstützt den Konfigurationscache nicht")
}

// ./gradlew securityCheck: Schwachstellen-Scan, Konfiguration in ppt-updater-ui (enthält alles Ausgelieferte)
tasks.register("securityCheck") {
    group = "verification"
    description = "Schwachstellen-Scan der ausgelieferten Bibliotheken (OWASP Dependency-Check); bricht ab CVSS 7 ab"
    dependsOn(":ppt-updater-ui:dependencyCheckAnalyze")
}
