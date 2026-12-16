// JavaFX user interface (phase 2)
plugins {
    id("pptupdater.java-conventions")
    application
    alias(libs.plugins.shadow)
    alias(libs.plugins.cyclonedx)
    alias(libs.plugins.dependency.check)
}

val javafxVersion: String = libs.versions.javafx.get()
val javafxModules = listOf("base", "graphics", "controls")

// platform of the build machine, for development and tests
val hostPlatform = System.getProperty("os.name").lowercase().let {
    when {
        it.contains("win") -> "win"
        it.contains("mac") -> "mac"
        else -> "linux"
    }
}

// target platform Windows: its JavaFX libraries always go into the distributable JAR
val windowsRuntime: Configuration = configurations.create("windowsRuntime")

dependencies {
    implementation(project(":ppt-updater-core"))
    // command line in the same package: second launcher "ppt-updater"
    implementation(project(":ppt-updater-cli"))
    implementation(libs.atlantafx)
    implementation(libs.ikonli.javafx)
    implementation(libs.ikonli.feather)
    implementation(libs.richtextfx)
    for (module in javafxModules) {
        implementation("org.openjfx:javafx-$module:$javafxVersion:$hostPlatform")
        windowsRuntime("org.openjfx:javafx-$module:$javafxVersion:win")
    }
    runtimeOnly(libs.postgresql)
    runtimeOnly(libs.ojdbc)
    runtimeOnly(libs.mssql)
    runtimeOnly(libs.mariadb)
    runtimeOnly(libs.h2)
    runtimeOnly(libs.slf4j.simple)
    runtimeOnly(libs.log4j.to.slf4j)

    testImplementation(libs.testfx.junit5)
    testImplementation(libs.hamcrest)
    testRuntimeOnly(libs.testfx.monocle)
    testRuntimeOnly(libs.h2)
}

// example files for the demo workspace
tasks.processResources {
    from(rootDir.resolve("examples")) {
        include("MonthlyReport_Template.pptx", "Disclaimer.pptx", "monthly-report.json", "RiskReport_Template.xlsx",
            "risk-report.json", "Factsheet_Template.docx", "factsheet.json", "sample-database.sql",
            "sample-risk.xlsx", "sample-annual-returns.csv", "colors.json", "logos/*.svg", "library/**/*.sql")
        into("com/pptupdater/ui/demo")
    }
    // third-party licenses for "About" → "Third-party licenses"
    from(thirdPartyLicenses.flatMap { it.json }) {
        into("com/pptupdater/ui")
    }
}

// --- Bill of materials and third-party licenses (everything shipped with the app) --------------

// ./gradlew :ppt-updater-ui:cyclonedxBom → build/reports/sbom/ppt-updater.cdx.json (and .xml)
tasks.named<org.cyclonedx.gradle.CyclonedxDirectTask>("cyclonedxDirectBom") {
    includeConfigs = listOf("runtimeClasspath")
    projectType = org.cyclonedx.model.Component.Type.APPLICATION
    jsonOutput = layout.buildDirectory.file("reports/sbom/ppt-updater.cdx.json")
    xmlOutput = layout.buildDirectory.file("reports/sbom/ppt-updater.cdx.xml")
}

// ./gradlew :ppt-updater-ui:thirdPartyLicenses → build/reports/licenses/ (part of build)
// fails if a library has no license or one that is not approved
val sbomFile = layout.buildDirectory.file("reports/sbom/ppt-updater.cdx.json")
val thirdPartyLicenses = tasks.register<ThirdPartyLicensesTask>("thirdPartyLicenses") {
    group = "verification"
    description = "Writes the list of third-party licenses from the bill of materials and checks it against the approved list"
    dependsOn("cyclonedxDirectBom")
    sbom = sbomFile
    allowedLicenses = rootProject.layout.projectDirectory.file("config/licenses/allowed-licenses.txt")
    ownGroup = project.group.toString()
    title = "PPT Updater"
    // the bundled Java runtime (jlink) does not come via Gradle dependencies
    additional = listOf("Eclipse Temurin (Java-Laufzeit / Java runtime)|25|GPL-2.0-with-classpath-exception|"
        + "https://adoptium.net/")
    html = layout.buildDirectory.file("reports/licenses/THIRD-PARTY-LICENSES.html")
    json = layout.buildDirectory.file("reports/licenses/licenses.json")
}
tasks.named("check") { dependsOn(thirdPartyLicenses) }

// Vulnerability scan of the shipped libraries against the NVD (OWASP Dependency-Check), run via
// ./gradlew securityCheck → ppt-updater-ui/build/reports/dependency-check-report.html.
// Not part of build (needs network, the first run downloads the NVD data); release step.
// NVD API key (free, https://nvd.nist.gov/developers/request-an-api-key) via NVD_API_KEY.
val nvdApiKey: String? = System.getenv("NVD_API_KEY")?.takeIf { it.isNotBlank() }
dependencyCheck {
    failBuildOnCVSS = 7.0f
    suppressionFile = rootProject.file("config/dependency-check/suppressions.xml").absolutePath
    formats = listOf("HTML", "JSON")
    scanConfigurations = listOf("runtimeClasspath")
    nvdApiKey?.let { nvd.apiKey = it }
    analyzers.ossIndex.enabled = false
    analyzers.assemblyEnabled = false
    analyzers.nodeEnabled = false
    analyzers.nodeAudit.enabled = false
    analyzers.retirejs.enabled = false
}
tasks.named("dependencyCheckAnalyze") {
    notCompatibleWithConfigurationCache("Plugin unterstützt den Konfigurationscache nicht")
    val keyPresent = nvdApiKey != null
    doFirst {
        if (!keyPresent) {
            throw GradleException("Für den Schwachstellen-Scan wird ein NVD-API-Schlüssel gebraucht (kostenlos: "
                + "https://nvd.nist.gov/developers/request-an-api-key); in der Umgebungsvariable NVD_API_KEY setzen.")
        }
    }
}

application {
    mainClass = "com.pptupdater.ui.Launcher"
    applicationName = "ppt-updater-ui"
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

// the project's own license (Apache-2.0) and NOTICE: into the JARs (META-INF/) and into the package
val ownLegalFiles = listOf(rootDir.resolve("LICENSE"), rootDir.resolve("NOTICE")).map { it.absoluteFile }

// license and NOTICE files per library (in the merged JAR, files with the same name would collide)
val legalFiles = tasks.register<LegalFilesTask>("legalFiles") {
    classpath.from(configurations.runtimeClasspath, windowsRuntime)
    outputDir = layout.buildDirectory.dir("reports/licenses/legal")
}

tasks.shadowJar {
    archiveBaseName = "ppt-updater-ui"
    archiveClassifier = "all"
    // runtime dependencies plus the Windows libraries of JavaFX (add() would replace the default list)
    configurations.set(listOf(project.configurations.runtimeClasspath.get(), windowsRuntime))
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

tasks.test {
    // without a display: JavaFX via Monocle headless, software rendering
    systemProperty("testfx.robot", "glass")
    systemProperty("testfx.headless", "true")
    systemProperty("glass.platform", "Monocle")
    systemProperty("monocle.platform", "Headless")
    systemProperty("prism.order", "sw")
    systemProperty("prism.text", "t2k")
    systemProperty("java.awt.headless", "true")
    systemProperty("examples.dir", rootDir.resolve("examples").absolutePath)
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    // screenshots of the user interface (visual check, documentation)
    outputs.dir(layout.buildDirectory.dir("screenshots"))
}

// --- Distribution with jpackage (program with bundled Java) ------------------------------------

val appName = "PPT Updater"
val isWindows = hostPlatform == "win"
val isMac = hostPlatform == "mac"
// jpackage requires a purely numeric version; on macOS the first number must not be 0
// (CFBundleVersion), so 0.x.y becomes 1.0.0 there – the app itself shows its real version
val appVersion = project.version.toString().substringBefore("-").let {
    if (isMac && it.substringBefore(".").toIntOrNull() == 0) "1.0.0" else it
}
val packagingDir = layout.projectDirectory.dir("src/packaging")
val jpackageInput = layout.buildDirectory.dir("jpackage/input")
val jpackageOutput = layout.buildDirectory.dir("jpackage")
// JDK of the toolchain (Temurin 25) for jpackage, jlink and jdeps
val jdkHome = javaToolchains.launcherFor {
    languageVersion = JavaLanguageVersion.of(25)
    vendor = JvmVendorSpec.ADOPTIUM
}.map { it.metadata.installationPath.asFile.absolutePath }
val exe = if (isWindows) ".exe" else ""
val jpackageTool = jdkHome.map { "$it/bin/jpackage$exe" }

// --- Slim package: own JAR without other platforms, own Java runtime (jlink) ----------------------

// package JAR: like shadowJar, but only with the native libraries of the build platform (= target platform of the package);
// the distributable shadowJar (JavaFX for Windows and the build machine) stays unchanged
val jnaPrefix = when (hostPlatform) {
    "win" -> "win32-"
    "mac" -> "darwin-"
    else -> "linux-"
}
val foreignNatives = when (hostPlatform) {
    "win" -> listOf("**/*.so", "**/*.dylib", "**/*.jnilib", "nativelib/**")
    "mac" -> listOf("**/*.so", "**/*.dll", "nativelib/**")
    else -> listOf("**/*.dll", "**/*.dylib", "**/*.jnilib")
}
val packageJar = tasks.register<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("packageJar") {
    group = "distribution"
    description = "JAR for the program folder: only native libraries of the build platform"
    archiveBaseName = "ppt-updater-ui"
    archiveClassifier = "app"
    from(sourceSets.main.get().output)
    configurations.set(listOf(project.configurations.runtimeClasspath.get()))
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    mergeServiceFiles()
    // local copy: the lambda must not capture a script object (configuration cache)
    val own = ownLegalFiles
    exclude { LegalFilesTask.isExcludedLegalFile(it, own) }
    from(legalFiles) { into("META-INF/third-party") }
    from(ownLegalFiles) { into("META-INF") }
    exclude(foreignNatives)
    // signatures of the libraries no longer match the merged JAR
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/*.EC", "META-INF/maven/**",
        "module-info.class", "META-INF/versions/*/module-info.class")
    val prefix = jnaPrefix
    // JNA ships libraries for ~20 platforms (com/sun/jna/<platform>/…)
    exclude { e ->
        val parts = e.relativePath.segments
        parts.size >= 4 && parts[0] == "com" && parts[1] == "sun" && parts[2] == "jna"
            && (parts.size > 4 || !e.isDirectory) && parts[3].contains('-') && !parts[3].startsWith(prefix)
    }
    manifest.attributes(
        "Main-Class" to "com.pptupdater.ui.Launcher",
        "Enable-Native-Access" to "ALL-UNNAMED",
    )
}

// Modules of the own Java runtime: what jdeps finds (checkRuntimeModules checks this) plus modules that are only
// loaded via reflection or ServiceLoader
val runtimeModules = listOf(
    // laut jdeps
    "java.base", "java.compiler", "java.desktop", "java.instrument", "java.management", "java.naming",
    "java.prefs", "java.scripting", "java.sql", "java.xml.crypto", "jdk.jfr", "jdk.net", "jdk.security.jgss",
    // month and day names (e.g. "October" in German); without this module only English
    "jdk.localedata",
    // more character sets (Windows code pages, databases)
    "jdk.charsets",
    // sun.misc.Unsafe for JavaFX and JNA
    "jdk.unsupported",
    // Kerberos/SASL login of the JDBC drivers
    "jdk.security.auth", "java.security.sasl",
    "jdk.zipfs",
    // HTTP client for data sources of type rest
    "java.net.http",
)
// -Pruntime=full: full Java runtime as before (default modules of jpackage) plus month names in all
// languages – fallback in case a module is missing after all
val fullRuntime = providers.gradleProperty("runtime").getOrElse("minimal") == "full"
val fullRuntimeModules = listOf(
    "java.base", "java.compiler", "java.datatransfer", "java.xml", "java.prefs", "java.desktop", "java.instrument",
    "java.logging", "java.management", "java.security.sasl", "java.naming", "java.rmi", "java.management.rmi",
    "java.net.http", "java.scripting", "java.security.jgss", "java.smartcardio", "java.transaction.xa", "java.sql",
    "java.sql.rowset", "java.xml.crypto", "jdk.accessibility", "jdk.internal.jvmstat", "jdk.attach",
    "jdk.internal.opt", "jdk.zipfs", "jdk.compiler", "jdk.dynalink", "jdk.httpserver",
    "jdk.internal.ed", "jdk.internal.le", "jdk.internal.md", "jdk.jartool", "jdk.javadoc", "jdk.management",
    "jdk.management.agent", "jdk.jconsole", "jdk.jdwp.agent", "jdk.jdi", "jdk.jfr", "jdk.jshell", "jdk.jsobject",
    "jdk.management.jfr", "jdk.net", "jdk.nio.mapmode", "jdk.sctp", "jdk.security.auth", "jdk.security.jgss",
    "jdk.unsupported", "jdk.unsupported.desktop", "jdk.xml.dom", "jdk.localedata", "jdk.charsets",
)
val linkedModules = if (fullRuntime) fullRuntimeModules else runtimeModules
// languages for month and day names; more with -PruntimeLocales=de,en,fr (or * for all)
val runtimeLocales = providers.gradleProperty("runtimeLocales").getOrElse(if (fullRuntime) "*" else "de,en")
val jlinkOutput = layout.buildDirectory.dir("jlink/runtime")

// ./gradlew :ppt-updater-ui:checkRuntimeModules → fails if the package JAR needs a module that is missing
val checkRuntimeModules = tasks.register<Exec>("checkRuntimeModules") {
    group = "verification"
    description = "Checks with jdeps that the own Java runtime contains all modules the program needs"
    dependsOn(packageJar)
    val jar = packageJar.flatMap { it.archiveFile }
    val modules = linkedModules
    inputs.file(jar)
    val report = layout.buildDirectory.file("jlink/jdeps-modules.txt").get().asFile
    outputs.file(report)
    doFirst {
        report.parentFile.mkdirs()
        standardOutput = report.outputStream()
    }
    executable(jdkHome.get() + "/bin/jdeps" + exe)
    argumentProviders.add(CommandLineArgumentProvider {
        listOf("--multi-release", "25", "--ignore-missing-deps", "--print-module-deps", "-q",
            jar.get().asFile.absolutePath)
    })
    doLast {
        standardOutput.close()
        val needed = report.readText().trim().lines().last().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val missing = needed - modules.toSet()
        if (missing.isNotEmpty()) {
            throw GradleException("Die Java-Laufzeit braucht zusätzlich: ${missing.joinToString(", ")} – in "
                + "runtimeModules (ppt-updater-ui/build.gradle.kts) ergänzen")
        }
        println("Java-Laufzeit: alle ${needed.size} Module von jdeps enthalten")
    }
}

// ./gradlew :ppt-updater-ui:jlinkRuntime → build/jlink/runtime (only the required modules)
val jlinkRuntime = tasks.register<Exec>("jlinkRuntime") {
    group = "distribution"
    description = "Own slim Java runtime built with jlink (only the modules the program needs)"
    dependsOn(checkRuntimeModules)
    val target = jlinkOutput.get().asFile
    inputs.property("modules", linkedModules)
    inputs.property("locales", runtimeLocales)
    outputs.dir(target)
    doFirst {
        // jlink creates read-only files and requires an empty target
        if (target.exists()) {
            target.walkBottomUp().forEach { it.setWritable(true) }
            target.deleteRecursively()
        }
    }
    executable(jdkHome.get() + "/bin/jlink" + exe)
    args(
        "--add-modules", linkedModules.joinToString(","),
        "--include-locales", runtimeLocales,
        "--strip-debug", "--no-man-pages", "--no-header-files",
        // launchers come from jpackage; java, keytool etc. are not needed
        "--strip-native-commands",
        "--compress", "zip-9",
        "--output", target.absolutePath,
    )
}

val prepareJpackageInput = tasks.register<Sync>("prepareJpackageInput") {
    from(packageJar)
    into(jpackageInput)
}

// documentation for "Help" (F1) and the IT handbook (docs/: start page, en/, de/, images, assets);
// plus the test evidence if ./gradlew testNachweis ran before (build/testnachweis)
val jpackageContent = layout.buildDirectory.dir("jpackage/content/docs")
val prepareJpackageContent = tasks.register<Sync>("prepareJpackageContent") {
    from(rootDir.resolve("docs"))
    from(rootDir.resolve("build/testnachweis"))
    mustRunAfter(":ppt-updater-docs:testNachweis")
    into(jpackageContent)
}

// third-party licenses and SBOM into the package: folder "licenses" in the program directory
val jpackageLicenses = layout.buildDirectory.dir("jpackage/content/licenses")
val prepareJpackageLicenses = tasks.register<Sync>("prepareJpackageLicenses") {
    from(thirdPartyLicenses.flatMap { it.html })
    from(sbomFile) { rename { "ppt-updater-sbom.cdx.json" } }
    // NOTICE.txt and libraries/<library>/ with the license and NOTICE files of the libraries
    from(legalFiles)
    // the program's own license (NOTICE.txt is already the collection of the libraries)
    from(ownLegalFiles) { rename { "PPT-Updater-$it.txt" } }
    dependsOn("cyclonedxDirectBom")
    into(jpackageLicenses)
}

/** Shared arguments for program folder and installer (fixed values, configuration cache compatible). */
val jpackageCommon: List<String> = listOf(
    "--name", appName,
    "--app-version", appVersion,
    "--vendor", "PPT Updater",
    "--description", "Aktualisiert PowerPoint-Präsentationen aus Datenbanken",
    "--input", jpackageInput.get().asFile.absolutePath,
    "--main-jar", "ppt-updater-ui-${project.version}-app.jar",
    "--main-class", "com.pptupdater.ui.Launcher",
    "--icon", packagingDir.file(when (hostPlatform) {
        "win" -> "ppt-updater.ico"
        "mac" -> "ppt-updater.icns"
        else -> "ppt-updater.png"
    }).asFile.absolutePath,
    // second launcher: command line (on Windows with a console window)
    "--add-launcher", "ppt-updater=" + packagingDir.file(
        if (isWindows) "cli-launcher-win.properties" else "cli-launcher.properties").asFile.absolutePath,
    "--java-options", "-Xmx2g",
    "--java-options", "--enable-native-access=ALL-UNNAMED",
    "--app-content", jpackageContent.get().asFile.absolutePath,
    "--app-content", jpackageLicenses.get().asFile.absolutePath,
    "--dest", jpackageOutput.get().asFile.absolutePath,
    // own runtime from jlinkRuntime instead of the default modules of jpackage
    "--runtime-image", jlinkOutput.get().asFile.absolutePath,
)
// on macOS jpackage creates an application bundle "PPT Updater.app"
val appImageName = if (isMac) "$appName.app" else appName
val appImageDir = jpackageOutput.get().dir(appImageName).asFile

// ./gradlew :ppt-updater-ui:packageApp → build/jpackage/PPT Updater/ (runnable, with Java)
tasks.register<Exec>("packageApp") {
    group = "distribution"
    description = "Program folder with bundled Java (jpackage app image)"
    dependsOn(prepareJpackageInput, prepareJpackageContent, prepareJpackageLicenses, jlinkRuntime)
    val target = appImageDir
    doFirst {
        // jlink creates read-only files; on Windows they could not be deleted otherwise
        if (target.exists()) {
            target.walkBottomUp().forEach { it.setWritable(true) }
            target.deleteRecursively()
        }
        if (target.exists()) {
            throw GradleException("Programmverzeichnis lässt sich nicht löschen: $target – läuft das Programm noch "
                + "oder ist eine Datei daraus geöffnet?")
        }
    }
    executable(jpackageTool.get())
    args(listOf("--type", "app-image") + jpackageCommon)
}

// ./gradlew :ppt-updater-ui:packageInstaller → build/jpackage/PPT Updater-<version>.msi (Windows only)
tasks.register<Exec>("packageInstaller") {
    group = "distribution"
    description = "Windows installer (.msi) with bundled Java; installs without administrator rights"
    dependsOn(prepareJpackageInput, prepareJpackageContent, prepareJpackageLicenses, jlinkRuntime)
    val windows = isWindows
    onlyIf("nur unter Windows") { windows }
    executable(jpackageTool.get())
    args(listOf("--type", "msi") + jpackageCommon + listOf(
        "--win-menu", "--win-menu-group", appName,
        "--win-shortcut", "--win-shortcut-prompt",
        "--win-dir-chooser", "--win-per-user-install",
        // fixed ID so that new versions replace the old one
        "--win-upgrade-uuid", "6f2c3a1e-58b4-4f0e-9d0a-2b7c1e5a9f31",
    ))
}

// ./gradlew :ppt-updater-ui:packagePortable → build/jpackage/PPT-Updater-<version>-<system>-portable.zip
// (program folder from packageApp; unzip and start "PPT Updater.exe", no installation)
val portableZip = "PPT-Updater-${project.version}-" + (if (isWindows) "windows" else hostPlatform) + "-portable.zip"
tasks.register<Zip>("packagePortable") {
    group = "distribution"
    description = "Portable ZIP file with the program folder (runs without installation)"
    // after packageApp, but without triggering it again if it already ran (e.g. after signing in the workflow)
    mustRunAfter("packageApp")
    val source = appImageDir
    onlyIf("Programmverzeichnis vorhanden (zuerst packageApp)") { source.isDirectory }
    from(source) { into(appImageName) }
    // on macOS next to the application bundle, not inside (otherwise the .app bundle changes)
    from(packagingDir.file("LIESMICH-portabel.txt")) { if (!isMac) into(appName) }
    archiveFileName = portableZip
    destinationDirectory = jpackageOutput
    isPreserveFileTimestamps = true
    // executable files (launchers, bundled Java) stay executable on Linux/macOS
    eachFile {
        if (file.canExecute()) {
            permissions { unix("rwxr-xr-x") }
        }
    }
}

// WiX 3 (candle.exe, light.exe) must be on the PATH for the MSI
fun wixAvailable(): Boolean = System.getenv("PATH").orEmpty().split(File.pathSeparator)
    .any { File(it, "candle.exe").isFile && File(it, "light.exe").isFile }

// ./gradlew :ppt-updater-ui:packageWindows → program folder, portable ZIP and (with WiX 3) MSI
tasks.register("packageWindows") {
    group = "distribution"
    description = "Everything for Windows: program folder with EXE, portable ZIP and, if WiX 3 is installed, MSI"
    dependsOn("packageApp", "packagePortable")
    if (isWindows && wixAvailable()) {
        dependsOn("packageInstaller")
    }
    val dir = jpackageOutput.get().asFile
    val wix = isWindows && wixAvailable()
    val app = File(dir, appName)
    val zip = File(dir, portableZip)
    doLast {
        println("Programmverzeichnis: $app")
        println("Portable ZIP:        $zip")
        println(if (wix) "Installer (MSI):     $dir" else "Installer (MSI):     übersprungen – WiX Toolset 3 nicht im PATH")
    }
}
tasks.named("packageInstaller") { mustRunAfter("packageApp") }
