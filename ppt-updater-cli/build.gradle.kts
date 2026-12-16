plugins {
    id("pptupdater.java-conventions")
    application
    alias(libs.plugins.shadow)
}

dependencies {
    implementation(project(":ppt-updater-core"))
    implementation(libs.picocli)
    runtimeOnly(libs.postgresql)
    runtimeOnly(libs.ojdbc)
    runtimeOnly(libs.mssql)
    runtimeOnly(libs.mariadb)
    // H2 für die Demo-Datenquellen (examples/datasources-demo.json)
    runtimeOnly(libs.h2)
    runtimeOnly(libs.slf4j.simple)
    runtimeOnly(libs.log4j.to.slf4j)

    testImplementation(libs.jackson.databind)
}

tasks.test {
    // Demo-Datenbank und Beispielvorlage liegen im Projektverzeichnis
    systemProperty("examples.dir", rootDir.resolve("examples").absolutePath)
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

application {
    mainClass = "com.pptupdater.cli.Main"
    applicationName = "ppt-updater"
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

// eigene Lizenz (Apache-2.0) und NOTICE des Projekts: in die JARs (META-INF/) und ins Paket
val ownLegalFiles = listOf(rootDir.resolve("LICENSE"), rootDir.resolve("NOTICE")).map { it.absoluteFile }

// Lizenz- und NOTICE-Dateien je Bibliothek (im zusammengeführten JAR würden gleichnamige Dateien kollidieren)
val legalFiles = tasks.register<LegalFilesTask>("legalFiles") {
    classpath.from(configurations.runtimeClasspath)
    outputDir = layout.buildDirectory.dir("reports/licenses/legal")
}

tasks.shadowJar {
    archiveBaseName = "ppt-updater"
    archiveClassifier = "all"
    // INCLUDE, damit mergeServiceFiles() alle META-INF/services-Einträge zusammenführt
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    mergeServiceFiles()
    // Rechtstexte je Bibliothek statt kollidierender META-INF/LICENSE und NOTICE
    // lokale Kopie: die Lambda darf kein Skriptobjekt festhalten (Konfigurations-Cache)
    val own = ownLegalFiles
    exclude { LegalFilesTask.isExcludedLegalFile(it, own) }
    from(legalFiles) { into("META-INF/third-party") }
    from(ownLegalFiles) { into("META-INF") }
    // Java 24+: native Bibliotheken (JavaFX, JNA) ohne Warnung laden
    manifest.attributes("Enable-Native-Access" to "ALL-UNNAMED")
}
