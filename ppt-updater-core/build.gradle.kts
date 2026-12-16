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

    // sources without their own database (e.g. fixed values) are queried in an in-memory H2
    runtimeOnly(libs.h2)
    testImplementation(libs.h2)
    // only for the PostgreSQL integration test (scripts/postgres-test.sh)
    testRuntimeOnly(libs.postgresql)
    testRuntimeOnly(libs.slf4j.simple)
    testRuntimeOnly(libs.log4j.to.slf4j)
}

// version of the app for runtime and reports (single source: gradle.properties)
tasks.processResources {
    val appVersion = project.version.toString()
    inputs.property("version", appVersion)
    filesMatching("com/pptupdater/core/version.properties") {
        expand("version" to appVersion)
    }
}

// Generates the example template examples/MonthlyReport_Template.pptx
tasks.register<JavaExec>("exampleTemplate") {
    group = "examples"
    description = "Generates examples/MonthlyReport_Template.pptx"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "com.pptupdater.core.testsupport.ExampleTemplate"
    args(rootDir.resolve("examples/MonthlyReport_Template.pptx").absolutePath)
}

// Generates the Excel template examples/RiskReport_Template.xlsx (demo risk-report.json)
tasks.register<JavaExec>("exampleXlsxTemplate") {
    group = "examples"
    description = "Generates examples/RiskReport_Template.xlsx"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "com.pptupdater.core.testsupport.ExampleXlsxTemplate"
    args(rootDir.resolve("examples/RiskReport_Template.xlsx").absolutePath)
}

// Generates the Word template examples/Factsheet_Template.docx (demo factsheet.json)
tasks.register<JavaExec>("exampleDocxTemplate") {
    group = "examples"
    description = "Generates examples/Factsheet_Template.docx"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "com.pptupdater.core.testsupport.ExampleDocxTemplate"
    args(rootDir.resolve("examples/Factsheet_Template.docx").absolutePath)
}

// Generates the example workbook examples/sample-risk.xlsx (data source "risk" of the demo)
tasks.register<JavaExec>("exampleWorkbook") {
    group = "examples"
    description = "Generates examples/sample-risk.xlsx"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "com.pptupdater.core.testsupport.ExampleWorkbook"
    args(rootDir.resolve("examples/sample-risk.xlsx").absolutePath)
}

// Generates the example data: the marked part of examples/sample-database.sql (daily prices and everything
// derived from them) and examples/sample-annual-returns.csv
tasks.register<JavaExec>("exampleDatabase") {
    group = "examples"
    description = "Generates the example data in examples/sample-database.sql and sample-annual-returns.csv"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "com.pptupdater.core.testsupport.ExampleDatabase"
    args(rootDir.resolve("examples/sample-database.sql").absolutePath)
}
