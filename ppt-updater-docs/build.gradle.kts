// Documentation generator: not part of the distribution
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

// ./gradlew docs: writes the site in docs/ (index.html, en/, de/) and the screenshots in docs/images
tasks.register<JavaExec>("docs") {
    group = "documentation"
    description = "Writes the documentation site (EN/DE) including screenshots"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "com.pptupdater.docs.DocsGenerator"
    // screenshots of the user interface are produced by the UI tests that play through the workflow
    dependsOn(":ppt-updater-ui:test")
    args(docsArgs + listOf("--ui-screenshots", uiScreenshots.get().asFile.absolutePath))
    // fixed values in the report (as in the tests)
    systemProperty("pptupdater.user", "MUSTER\\mmuster")
    systemProperty("pptupdater.host", "PC-4711")
}

tasks.test {
    // freshness and completeness check of the documentation
    systemProperty("project.root", rootDir.absolutePath)
    inputs.dir(rootDir.resolve("docs"))
    inputs.dir(rootDir.resolve("examples"))
    inputs.dir(layout.projectDirectory.dir("src/site"))
}

// ./gradlew testNachweis: test evidence of the version from the build results (build/testnachweis, not in Git)
val testEvidenceDir = rootProject.layout.buildDirectory.dir("testnachweis")
tasks.register<JavaExec>("testNachweis") {
    group = "verification"
    description = "Generates build/testnachweis/testnachweis-{de,en}.html from tests, coverage and checks"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "com.pptupdater.docs.TestEvidenceGenerator"
    val modules = listOf(":ppt-updater-core", ":ppt-updater-cli", ":ppt-updater-ui", ":ppt-updater-docs")
    // check: tests, SpotBugs and (in ppt-updater-ui) license check; plus the coverage per module
    dependsOn(modules.flatMap { listOf("$it:check", "$it:jacocoTestReport") })
    // vulnerability scan only if it runs in the same invocation (./gradlew securityCheck testNachweis)
    mustRunAfter(":ppt-updater-ui:dependencyCheckAnalyze")
    args(docsArgs + listOf("--out", testEvidenceDir.get().asFile.absolutePath))
    outputs.dir(testEvidenceDir)
    outputs.upToDateWhen { false }
}

// ./gradlew docsPages: only the pages (no UI tests, no slide screenshots), e.g. while writing the manual
tasks.register<JavaExec>("docsPages") {
    group = "documentation"
    description = "Writes the documentation pages without regenerating screenshots"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "com.pptupdater.docs.DocsGenerator"
    args(docsArgs + listOf("--no-images"))
    systemProperty("pptupdater.user", "MUSTER\\mmuster")
    systemProperty("pptupdater.host", "PC-4711")
}
