plugins {
    id("pptupdater.java-conventions")
    `java-library`
}

dependencies {
    api(libs.poi.ooxml) {
        exclude(group = "org.apache.poi", module = "poi-ooxml-lite")
    }
    api(libs.poi.ooxml.full)
    api(libs.jackson.databind)
    implementation(libs.jackson.jsr310)
    api(libs.slf4j.api)
    implementation(libs.jna)
    implementation(libs.batik.all)

    // Quellen ohne eigene Datenbank (z. B. feste Werte) werden in H2 im Speicher abgefragt
    runtimeOnly(libs.h2)
    testImplementation(libs.h2)
    // nur für den PostgreSQL-Integrationstest (scripts/postgres-test.sh)
    testRuntimeOnly(libs.postgresql)
    testRuntimeOnly(libs.slf4j.simple)
    testRuntimeOnly(libs.log4j.to.slf4j)
}

// Version der App für Laufzeit und Protokolle (eine Quelle: gradle.properties)
tasks.processResources {
    val appVersion = project.version.toString()
    inputs.property("version", appVersion)
    filesMatching("com/pptupdater/core/version.properties") {
        expand("version" to appVersion)
    }
}

// Erzeugt die Beispielvorlage examples/MonthlyReport_Template.pptx
tasks.register<JavaExec>("exampleTemplate") {
    group = "examples"
    description = "Erzeugt examples/MonthlyReport_Template.pptx"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "com.pptupdater.core.testsupport.ExampleTemplate"
    args(rootDir.resolve("examples/MonthlyReport_Template.pptx").absolutePath)
}

// Erzeugt die Excel-Vorlage examples/RiskReport_Template.xlsx (Demo risk-report.json)
tasks.register<JavaExec>("exampleXlsxTemplate") {
    group = "examples"
    description = "Erzeugt examples/RiskReport_Template.xlsx"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "com.pptupdater.core.testsupport.ExampleXlsxTemplate"
    args(rootDir.resolve("examples/RiskReport_Template.xlsx").absolutePath)
}

// Erzeugt die Word-Vorlage examples/Factsheet_Template.docx (Demo factsheet.json)
tasks.register<JavaExec>("exampleDocxTemplate") {
    group = "examples"
    description = "Erzeugt examples/Factsheet_Template.docx"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "com.pptupdater.core.testsupport.ExampleDocxTemplate"
    args(rootDir.resolve("examples/Factsheet_Template.docx").absolutePath)
}

// Erzeugt die Beispiel-Arbeitsmappe examples/sample-risk.xlsx (Datenquelle „risiko“ der Demo)
tasks.register<JavaExec>("exampleWorkbook") {
    group = "examples"
    description = "Erzeugt examples/sample-risk.xlsx"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "com.pptupdater.core.testsupport.ExampleWorkbook"
    args(rootDir.resolve("examples/sample-risk.xlsx").absolutePath)
}

// Erzeugt die Beispieldaten: den markierten Teil von examples/sample-database.sql (tägliche Kurse und alles,
// was daraus abgeleitet ist) und examples/sample-annual-returns.csv
tasks.register<JavaExec>("exampleDatabase") {
    group = "examples"
    description = "Erzeugt die Beispieldaten in examples/sample-database.sql und sample-annual-returns.csv"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "com.pptupdater.core.testsupport.ExampleDatabase"
    args(rootDir.resolve("examples/sample-database.sql").absolutePath)
}
