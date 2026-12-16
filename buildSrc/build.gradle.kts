plugins {
    `kotlin-dsl`
}

repositories {
    gradlePluginPortal()
}

dependencies {
    // statische Analyse (SpotBugs) für alle Module
    implementation("com.github.spotbugs.snom:spotbugs-gradle-plugin:6.5.13")
}
