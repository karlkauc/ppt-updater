// Root project: the module configuration is in buildSrc (pptupdater.java-conventions)
plugins {
    alias(libs.plugins.shadow) apply false
    alias(libs.plugins.versions)
    alias(libs.plugins.dependency.check) apply false
}

// suggest stable versions only (no alpha/beta/rc/ea/preview)
tasks.named<com.github.benmanes.gradle.versions.updates.DependencyUpdatesTask>("dependencyUpdates") {
    rejectVersionIf {
        Regex("(?i).*[.-](alpha|beta|rc|cr|m|ea|preview|snapshot)[.\\d-]*").matches(candidate.version)
    }
    notCompatibleWithConfigurationCache("Plugin unterstützt den Konfigurationscache nicht")
}

// ./gradlew securityCheck: vulnerability scan, configured in ppt-updater-ui (contains everything shipped)
tasks.register("securityCheck") {
    group = "verification"
    description = "Vulnerability scan of the shipped libraries (OWASP Dependency-Check); fails from CVSS 7"
    dependsOn(":ppt-updater-ui:dependencyCheckAnalyze")
}
