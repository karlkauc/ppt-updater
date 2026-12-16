plugins {
    `kotlin-dsl`
}

repositories {
    gradlePluginPortal()
}

dependencies {
    // static analysis (SpotBugs) for all modules
    implementation("com.github.spotbugs.snom:spotbugs-gradle-plugin:6.5.13")
}
