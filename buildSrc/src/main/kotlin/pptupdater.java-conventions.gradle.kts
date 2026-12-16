// Gemeinsame Einstellungen für alle Java-Module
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
        // Temurin wie in den Workflows; JDKs mit eingebautem JavaFX (z. B. Liberica full) würden die
        // JavaFX-Bibliotheken der Oberfläche verdecken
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

// Statische Analyse: findet typische Fehler (null, Ressourcen, Gleichheit, Nebenläufigkeit)
spotbugs {
    ignoreFailures = false
    effort = com.github.spotbugs.snom.Effort.DEFAULT
    reportLevel = com.github.spotbugs.snom.Confidence.MEDIUM
    excludeFilter = rootProject.file("config/spotbugs/exclude.xml")
}

// Tests werden nicht analysiert (Testcode darf z. B. Pfade fest verdrahten)
tasks.named("spotbugsTest") { enabled = false }

tasks.withType<com.github.spotbugs.snom.SpotBugsTask>().configureEach {
    reports.create("html") { required = true }
    reports.create("xml") { required = true }
}

// Testabdeckung: ./gradlew test jacocoTestReport → build/reports/jacoco/test/html
tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports {
        xml.required = true
        html.required = true
    }
}

tasks.test {
    useJUnitPlatform()
    // Meldungen in Tests deutsch (Prüfungen vergleichen Texte); englische Tests schalten selbst um
    systemProperty("pptupdater.language", "de")
    // feste Angaben im Protokoll, damit Screenshots und Doku keine echten Benutzer- und Rechnernamen zeigen
    systemProperty("pptupdater.user", "MUSTER\\mmuster")
    systemProperty("pptupdater.host", "PC-4711")
    // Viele Tests lesen examples/ (Konfiguration, Vorlage, Beispieldatenbank): Änderungen dort müssen die
    // Tests neu auslösen, sonst nimmt Gradle veraltete Ergebnisse aus dem Cache
    // examples/echtdaten (echte Präsentationen, nicht im Git) gehört nicht dazu
    inputs.files(fileTree(rootDir.resolve("examples")) { exclude("echtdaten/**") }).withPropertyName("examples")
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
