// Shared settings for all Java modules
plugins {
    java
    jacoco
    id("com.github.spotbugs")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
fun lib(alias: String) = libs.findLibrary(alias).get()

group = "com.pptupdater"

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
        // Temurin as in the workflows; JDKs with built-in JavaFX (e.g. Liberica full) would hide the
        // JavaFX libraries of the user interface
        vendor = JvmVendorSpec.ADOPTIUM
    }
}

dependencies {
    testImplementation(platform(lib("junit-bom")))
    testImplementation(lib("junit-jupiter"))
    testImplementation(lib("assertj"))
    testRuntimeOnly(lib("junit-platform-launcher"))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-serial", "-Xlint:-processing"))
}

// Static analysis: finds typical bugs (null, resources, equality, concurrency)
spotbugs {
    ignoreFailures = false
    effort = com.github.spotbugs.snom.Effort.DEFAULT
    reportLevel = com.github.spotbugs.snom.Confidence.MEDIUM
    excludeFilter = rootProject.file("config/spotbugs/exclude.xml")
}

// Tests are not analyzed (test code may e.g. hard-wire paths)
tasks.named("spotbugsTest") { enabled = false }

tasks.withType<com.github.spotbugs.snom.SpotBugsTask>().configureEach {
    reports.create("html") { required = true }
    reports.create("xml") { required = true }
}

// Test coverage: ./gradlew test jacocoTestReport → build/reports/jacoco/test/html
tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports {
        xml.required = true
        html.required = true
    }
}

tasks.test {
    useJUnitPlatform()
    // messages in tests in German (assertions compare texts); English tests switch themselves
    systemProperty("pptupdater.language", "de")
    // fixed values in the report so that screenshots and docs show no real user and host names
    systemProperty("pptupdater.user", "MUSTER\\mmuster")
    systemProperty("pptupdater.host", "PC-4711")
    // Many tests read examples/ (configuration, template, example database): changes there must
    // trigger the tests again, otherwise Gradle takes outdated results from the cache
    // examples/echtdaten (real presentations, not in Git) is not part of it
    inputs.files(fileTree(rootDir.resolve("examples")) { exclude("echtdaten/**") }).withPropertyName("examples")
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
