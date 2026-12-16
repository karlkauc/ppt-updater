// Dokumentationsgenerator: nicht Teil der Auslieferung
plugins {
    id("pptupdater.java-conventions")
}

dependencies {
    implementation(project(":ppt-updater-cli"))
    implementation(project(":ppt-updater-core"))
    implementation(libs.picocli)
    implementation(libs.pdfbox)
}

val uiScreenshots = project(":ppt-updater-ui").layout.buildDirectory.dir("screenshots")
val docsArgs = listOf("--root", rootDir.absolutePath)

// ./gradlew docs: erzeugt docs/de.html, docs/en.html und die Screenshots in docs/images
tasks.register<JavaExec>("docs") {
    group = "documentation"
    description = "Erzeugt die HTML-Dokumentation (DE/EN) inkl. Screenshots"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "com.pptupdater.docs.DocsGenerator"
    // Screenshots der Oberfläche entstehen in den UI-Tests, die den Ablauf durchspielen
    dependsOn(":ppt-updater-ui:test")
    args(docsArgs + listOf("--ui-screenshots", uiScreenshots.get().asFile.absolutePath))
    // feste Angaben im Protokoll (wie in den Tests)
    systemProperty("pptupdater.user", "MUSTER\\mmuster")
    systemProperty("pptupdater.host", "PC-4711")
}

tasks.test {
    // Aktualitäts- und Vollständigkeitsprüfung der Dokumentation
    systemProperty("project.root", rootDir.absolutePath)
    inputs.dir(rootDir.resolve("docs"))
    inputs.dir(rootDir.resolve("examples"))
}

// ./gradlew testNachweis: Testnachweis der Version aus den Ergebnissen des Builds (build/testnachweis, nicht im Git)
val testEvidenceDir = rootProject.layout.buildDirectory.dir("testnachweis")
tasks.register<JavaExec>("testNachweis") {
    group = "verification"
    description = "Erzeugt build/testnachweis/testnachweis-{de,en}.html aus Tests, Abdeckung und Prüfungen"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "com.pptupdater.docs.TestEvidenceGenerator"
    val modules = listOf(":ppt-updater-core", ":ppt-updater-cli", ":ppt-updater-ui", ":ppt-updater-docs")
    // check: Tests, SpotBugs und (in ppt-updater-ui) Lizenzprüfung; dazu die Abdeckung je Modul
    dependsOn(modules.flatMap { listOf("$it:check", "$it:jacocoTestReport") })
    // Schwachstellen-Scan nur, wenn er im selben Aufruf läuft (./gradlew securityCheck testNachweis)
    mustRunAfter(":ppt-updater-ui:dependencyCheckAnalyze")
    args(docsArgs + listOf("--out", testEvidenceDir.get().asFile.absolutePath))
    outputs.dir(testEvidenceDir)
    outputs.upToDateWhen { false }
}
