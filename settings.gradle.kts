plugins {
    // downloads missing JDKs (toolchain) automatically, e.g. Temurin 25
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "ppt-updater"

include("ppt-updater-core", "ppt-updater-cli", "ppt-updater-ui", "ppt-updater-docs")
