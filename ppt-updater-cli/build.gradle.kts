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
    // H2 for the demo data sources (examples/datasources-demo.json)
    runtimeOnly(libs.h2)
    runtimeOnly(libs.slf4j.simple)
    runtimeOnly(libs.log4j.to.slf4j)

    testImplementation(libs.jackson.databind)
}

tasks.test {
    // demo database and example template are in the project folder
    systemProperty("examples.dir", rootDir.resolve("examples").absolutePath)
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

application {
    mainClass = "com.pptupdater.cli.Main"
    applicationName = "ppt-updater"
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

// the project's own license (Apache-2.0) and NOTICE: into the JARs (META-INF/) and into the package
val ownLegalFiles = listOf(rootDir.resolve("LICENSE"), rootDir.resolve("NOTICE")).map { it.absoluteFile }

// license and NOTICE files per library (in the merged JAR, files with the same name would collide)
val legalFiles = tasks.register<LegalFilesTask>("legalFiles") {
    classpath.from(configurations.runtimeClasspath)
    outputDir = layout.buildDirectory.dir("reports/licenses/legal")
}

tasks.shadowJar {
    archiveBaseName = "ppt-updater"
    archiveClassifier = "all"
    // INCLUDE so that mergeServiceFiles() merges all META-INF/services entries
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    mergeServiceFiles()
    // legal texts per library instead of colliding META-INF/LICENSE and NOTICE
    // local copy: the lambda must not capture a script object (configuration cache)
    val own = ownLegalFiles
    exclude { LegalFilesTask.isExcludedLegalFile(it, own) }
    from(legalFiles) { into("META-INF/third-party") }
    from(ownLegalFiles) { into("META-INF") }
    // Java 24+: load native libraries (JavaFX, JNA) without a warning
    manifest.attributes("Enable-Native-Access" to "ALL-UNNAMED")
}
