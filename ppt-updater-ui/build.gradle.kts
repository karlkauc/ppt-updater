// JavaFX-Oberfläche (Phase 2)
plugins {
    id("pptupdater.java-conventions")
    application
    alias(libs.plugins.shadow)
    alias(libs.plugins.cyclonedx)
    alias(libs.plugins.dependency.check)
}

val javafxVersion: String = libs.versions.javafx.get()
val javafxModules = listOf("base", "graphics", "controls")

// Plattform des Build-Rechners für Entwicklung und Tests
val hostPlatform = System.getProperty("os.name").lowercase().let {
    when {
        it.contains("win") -> "win"
        it.contains("mac") -> "mac"
        else -> "linux"
    }
}

// Zielplattform Windows: deren JavaFX-Bibliotheken kommen immer ins verteilbare JAR
val windowsRuntime: Configuration = configurations.create("windowsRuntime")

dependencies {
    implementation(project(":ppt-updater-core"))
    // Kommandozeile im selben Paket: zweiter Starter „ppt-updater“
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

// Beispieldateien für das Demo-Arbeitsverzeichnis
tasks.processResources {
    from(rootDir.resolve("examples")) {
        include("Monatsreport_Template.pptx", "Disclaimer.pptx", "monatsreport.json", "Risikobericht_Template.xlsx",
            "risikobericht.json", "Factsheet_Template.docx", "factsheet.json", "beispiel-datenbank.sql",
            "beispiel-risiko.xlsx", "beispiel-jahresrenditen.csv", "farben.json", "logos/*.svg", "bibliothek/**/*.sql")
        into("com/pptupdater/ui/demo")
    }
    // Drittlizenzen für „Info“ → „Drittlizenzen“
    from(thirdPartyLicenses.flatMap { it.json }) {
        into("com/pptupdater/ui")
    }
}

// --- Stückliste und Drittlizenzen (alles, was mit der App ausgeliefert wird) ----------------

// ./gradlew :ppt-updater-ui:cyclonedxBom → build/reports/sbom/ppt-updater.cdx.json (und .xml)
tasks.named<org.cyclonedx.gradle.CyclonedxDirectTask>("cyclonedxDirectBom") {
    includeConfigs = listOf("runtimeClasspath")
    projectType = org.cyclonedx.model.Component.Type.APPLICATION
    jsonOutput = layout.buildDirectory.file("reports/sbom/ppt-updater.cdx.json")
    xmlOutput = layout.buildDirectory.file("reports/sbom/ppt-updater.cdx.xml")
}

// ./gradlew :ppt-updater-ui:thirdPartyLicenses → build/reports/licenses/ (Teil von build)
// bricht ab, wenn eine Bibliothek keine oder eine nicht freigegebene Lizenz hat
val sbomFile = layout.buildDirectory.file("reports/sbom/ppt-updater.cdx.json")
val thirdPartyLicenses = tasks.register<ThirdPartyLicensesTask>("thirdPartyLicenses") {
    group = "verification"
    description = "Liste der Drittlizenzen aus der Stückliste erzeugen und gegen die Freigabeliste prüfen"
    dependsOn("cyclonedxDirectBom")
    sbom = sbomFile
    allowedLicenses = rootProject.layout.projectDirectory.file("config/licenses/allowed-licenses.txt")
    ownGroup = project.group.toString()
    title = "PPT Updater"
    // eingebaute Java-Laufzeit (jlink) kommt nicht über Gradle-Abhängigkeiten
    additional = listOf("Eclipse Temurin (Java-Laufzeit / Java runtime)|25|GPL-2.0-with-classpath-exception|"
        + "https://adoptium.net/")
    html = layout.buildDirectory.file("reports/licenses/THIRD-PARTY-LICENSES.html")
    json = layout.buildDirectory.file("reports/licenses/licenses.json")
}
tasks.named("check") { dependsOn(thirdPartyLicenses) }

// Schwachstellen-Scan der ausgelieferten Bibliotheken gegen die NVD (OWASP Dependency-Check), Aufruf über
// ./gradlew securityCheck → ppt-updater-ui/build/reports/dependency-check-report.html.
// Nicht Teil von build (braucht Netz, der erste Lauf lädt die NVD-Daten); Freigabe-Schritt.
// NVD-API-Schlüssel (kostenlos, https://nvd.nist.gov/developers/request-an-api-key) über NVD_API_KEY.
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

// eigene Lizenz (Apache-2.0) und NOTICE des Projekts: in die JARs (META-INF/) und ins Paket
val ownLegalFiles = listOf(rootDir.resolve("LICENSE"), rootDir.resolve("NOTICE")).map { it.absoluteFile }

// Lizenz- und NOTICE-Dateien je Bibliothek (im zusammengeführten JAR würden gleichnamige Dateien kollidieren)
val legalFiles = tasks.register<LegalFilesTask>("legalFiles") {
    classpath.from(configurations.runtimeClasspath, windowsRuntime)
    outputDir = layout.buildDirectory.dir("reports/licenses/legal")
}

tasks.shadowJar {
    archiveBaseName = "ppt-updater-ui"
    archiveClassifier = "all"
    // Laufzeit-Abhängigkeiten plus Windows-Bibliotheken von JavaFX (add() würde die Standardliste ersetzen)
    configurations.set(listOf(project.configurations.runtimeClasspath.get(), windowsRuntime))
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

tasks.test {
    // Ohne Bildschirm: JavaFX über Monocle headless, Software-Rendering
    systemProperty("testfx.robot", "glass")
    systemProperty("testfx.headless", "true")
    systemProperty("glass.platform", "Monocle")
    systemProperty("monocle.platform", "Headless")
    systemProperty("prism.order", "sw")
    systemProperty("prism.text", "t2k")
    systemProperty("java.awt.headless", "true")
    systemProperty("examples.dir", rootDir.resolve("examples").absolutePath)
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    // Screenshots der Oberfläche (Sichtprüfung, Dokumentation)
    outputs.dir(layout.buildDirectory.dir("screenshots"))
}

// --- Verteilung mit jpackage (Programm mit eingebautem Java) ------------------------------------

val appName = "PPT Updater"
val isWindows = hostPlatform == "win"
val isMac = hostPlatform == "mac"
// jpackage verlangt eine rein numerische Version; unter macOS darf die erste Zahl nicht 0 sein
// (CFBundleVersion), dort wird aus 0.x.y deshalb 1.0.0 – die App selbst zeigt ihre echte Version an
val appVersion = project.version.toString().substringBefore("-").let {
    if (isMac && it.substringBefore(".").toIntOrNull() == 0) "1.0.0" else it
}
val packagingDir = layout.projectDirectory.dir("src/packaging")
val jpackageInput = layout.buildDirectory.dir("jpackage/input")
val jpackageOutput = layout.buildDirectory.dir("jpackage")
// JDK der Toolchain (Temurin 25) für jpackage, jlink und jdeps
val jdkHome = javaToolchains.launcherFor {
    languageVersion = JavaLanguageVersion.of(25)
    vendor = JvmVendorSpec.ADOPTIUM
}.map { it.metadata.installationPath.asFile.absolutePath }
val exe = if (isWindows) ".exe" else ""
val jpackageTool = jdkHome.map { "$it/bin/jpackage$exe" }

// --- Schlankes Paket: eigenes JAR ohne fremde Plattformen, eigene Java-Laufzeit (jlink) --------

// Paket-JAR: wie shadowJar, aber nur mit den nativen Bibliotheken der Build-Plattform (= Zielplattform des Pakets);
// das verteilbare shadowJar (JavaFX für Windows und den Build-Rechner) bleibt unverändert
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
    description = "JAR für das Programmverzeichnis: nur native Bibliotheken der Build-Plattform"
    archiveBaseName = "ppt-updater-ui"
    archiveClassifier = "app"
    from(sourceSets.main.get().output)
    configurations.set(listOf(project.configurations.runtimeClasspath.get()))
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    mergeServiceFiles()
    // lokale Kopie: die Lambda darf kein Skriptobjekt festhalten (Konfigurations-Cache)
    val own = ownLegalFiles
    exclude { LegalFilesTask.isExcludedLegalFile(it, own) }
    from(legalFiles) { into("META-INF/third-party") }
    from(ownLegalFiles) { into("META-INF") }
    exclude(foreignNatives)
    // Signaturen der Bibliotheken passen nicht mehr zum zusammengeführten JAR
    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/*.EC", "META-INF/maven/**",
        "module-info.class", "META-INF/versions/*/module-info.class")
    val prefix = jnaPrefix
    // JNA bringt Bibliotheken für ~20 Plattformen mit (com/sun/jna/<plattform>/…)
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

// Module der eigenen Java-Laufzeit: was jdeps findet (checkRuntimeModules prüft das) plus Module, die nur per
// Reflexion oder ServiceLoader geladen werden
val runtimeModules = listOf(
    // laut jdeps
    "java.base", "java.compiler", "java.desktop", "java.instrument", "java.management", "java.naming",
    "java.prefs", "java.scripting", "java.sql", "java.xml.crypto", "jdk.jfr", "jdk.net", "jdk.security.jgss",
    // Monats- und Tagesnamen (z. B. „Oktober“); ohne das Modul nur Englisch
    "jdk.localedata",
    // weitere Zeichensätze (Windows-Codepages, Datenbanken)
    "jdk.charsets",
    // sun.misc.Unsafe für JavaFX und JNA
    "jdk.unsupported",
    // Kerberos/SASL-Anmeldung der JDBC-Treiber
    "jdk.security.auth", "java.security.sasl",
    "jdk.zipfs",
    // HTTP-Client für Datenquellen vom Typ rest
    "java.net.http",
)
// -Pruntime=full: volle Java-Laufzeit wie früher (Standardmodule von jpackage) plus Monatsnamen in allen
// Sprachen – Rückfall, falls doch ein Modul fehlt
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
// Sprachen für Monats- und Tagesnamen; weitere mit -PruntimeLocales=de,en,fr (oder * für alle)
val runtimeLocales = providers.gradleProperty("runtimeLocales").getOrElse(if (fullRuntime) "*" else "de,en")
val jlinkOutput = layout.buildDirectory.dir("jlink/runtime")

// ./gradlew :ppt-updater-ui:checkRuntimeModules → bricht ab, wenn das Paket-JAR ein Modul braucht, das fehlt
val checkRuntimeModules = tasks.register<Exec>("checkRuntimeModules") {
    group = "verification"
    description = "Prüft mit jdeps, ob die eigene Java-Laufzeit alle Module enthält, die das Programm braucht"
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

// ./gradlew :ppt-updater-ui:jlinkRuntime → build/jlink/runtime (nur die benötigten Module)
val jlinkRuntime = tasks.register<Exec>("jlinkRuntime") {
    group = "distribution"
    description = "Eigene, schlanke Java-Laufzeit mit jlink (nur die Module, die das Programm braucht)"
    dependsOn(checkRuntimeModules)
    val target = jlinkOutput.get().asFile
    inputs.property("modules", linkedModules)
    inputs.property("locales", runtimeLocales)
    outputs.dir(target)
    doFirst {
        // jlink legt Dateien schreibgeschützt an und verlangt ein leeres Ziel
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
        // Starter kommen von jpackage; java, keytool usw. werden nicht gebraucht
        "--strip-native-commands",
        "--compress", "zip-9",
        "--output", target.absolutePath,
    )
}

val prepareJpackageInput = tasks.register<Sync>("prepareJpackageInput") {
    from(packageJar)
    into(jpackageInput)
}

// Dokumentation für „Hilfe“ (F1) und IT-Handbuch ins Paket, ohne die Quellen unter docs/src;
// dazu der Testnachweis, falls vorher ./gradlew testNachweis lief (build/testnachweis)
val jpackageContent = layout.buildDirectory.dir("jpackage/content/docs")
val prepareJpackageContent = tasks.register<Sync>("prepareJpackageContent") {
    from(rootDir.resolve("docs")) {
        exclude("src/**")
    }
    from(rootDir.resolve("build/testnachweis"))
    mustRunAfter(":ppt-updater-docs:testNachweis")
    into(jpackageContent)
}

// Drittlizenzen und Stückliste (SBOM) ins Paket: Ordner „lizenzen“ im Programmverzeichnis
val jpackageLicenses = layout.buildDirectory.dir("jpackage/content/lizenzen")
val prepareJpackageLicenses = tasks.register<Sync>("prepareJpackageLicenses") {
    from(thirdPartyLicenses.flatMap { it.html })
    from(sbomFile) { rename { "ppt-updater-sbom.cdx.json" } }
    // NOTICE.txt und bibliotheken/<Bibliothek>/ mit den Lizenz- und NOTICE-Dateien der Bibliotheken
    from(legalFiles)
    // eigene Lizenz des Programms (NOTICE.txt ist schon die Sammlung der Bibliotheken)
    from(ownLegalFiles) { rename { "PPT-Updater-$it.txt" } }
    dependsOn("cyclonedxDirectBom")
    into(jpackageLicenses)
}

/** Gemeinsame Argumente für Programmverzeichnis und Installer (feste Werte, Konfigurations-Cache-tauglich). */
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
    // zweiter Starter: Kommandozeile (unter Windows mit Konsolenfenster)
    "--add-launcher", "ppt-updater=" + packagingDir.file(
        if (isWindows) "cli-launcher-win.properties" else "cli-launcher.properties").asFile.absolutePath,
    "--java-options", "-Xmx2g",
    "--java-options", "--enable-native-access=ALL-UNNAMED",
    "--app-content", jpackageContent.get().asFile.absolutePath,
    "--app-content", jpackageLicenses.get().asFile.absolutePath,
    "--dest", jpackageOutput.get().asFile.absolutePath,
    // eigene Laufzeit aus jlinkRuntime statt der Standardmodule von jpackage
    "--runtime-image", jlinkOutput.get().asFile.absolutePath,
)
// unter macOS legt jpackage ein Programmpaket „PPT Updater.app“ an
val appImageName = if (isMac) "$appName.app" else appName
val appImageDir = jpackageOutput.get().dir(appImageName).asFile

// ./gradlew :ppt-updater-ui:packageApp → build/jpackage/PPT Updater/ (lauffähig, mit Java)
tasks.register<Exec>("packageApp") {
    group = "distribution"
    description = "Programmverzeichnis mit eingebautem Java (jpackage app-image)"
    dependsOn(prepareJpackageInput, prepareJpackageContent, prepareJpackageLicenses, jlinkRuntime)
    val target = appImageDir
    doFirst {
        // jlink legt Dateien schreibgeschützt an; unter Windows lassen sie sich sonst nicht löschen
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

// ./gradlew :ppt-updater-ui:packageInstaller → build/jpackage/PPT Updater-<version>.msi (nur unter Windows)
tasks.register<Exec>("packageInstaller") {
    group = "distribution"
    description = "Windows-Installer (.msi) mit eingebautem Java; Installation ohne Administratorrechte"
    dependsOn(prepareJpackageInput, prepareJpackageContent, prepareJpackageLicenses, jlinkRuntime)
    val windows = isWindows
    onlyIf("nur unter Windows") { windows }
    executable(jpackageTool.get())
    args(listOf("--type", "msi") + jpackageCommon + listOf(
        "--win-menu", "--win-menu-group", appName,
        "--win-shortcut", "--win-shortcut-prompt",
        "--win-dir-chooser", "--win-per-user-install",
        // feste ID, damit neue Versionen die alte ersetzen
        "--win-upgrade-uuid", "6f2c3a1e-58b4-4f0e-9d0a-2b7c1e5a9f31",
    ))
}

// ./gradlew :ppt-updater-ui:packagePortable → build/jpackage/PPT-Updater-<version>-<system>-portable.zip
// (Programmverzeichnis aus packageApp; entpacken und „PPT Updater.exe“ starten, ohne Installation)
val portableZip = "PPT-Updater-${project.version}-" + (if (isWindows) "windows" else hostPlatform) + "-portable.zip"
tasks.register<Zip>("packagePortable") {
    group = "distribution"
    description = "Portable ZIP-Datei mit dem Programmverzeichnis (ohne Installation lauffähig)"
    // nach packageApp, aber ohne es erneut auszulösen, wenn es schon lief (z. B. nach dem Signieren im Workflow)
    mustRunAfter("packageApp")
    val source = appImageDir
    onlyIf("Programmverzeichnis vorhanden (zuerst packageApp)") { source.isDirectory }
    from(source) { into(appImageName) }
    // unter macOS neben das Programmpaket, nicht hinein (sonst verändert sich das .app-Paket)
    from(packagingDir.file("LIESMICH-portabel.txt")) { if (!isMac) into(appName) }
    archiveFileName = portableZip
    destinationDirectory = jpackageOutput
    isPreserveFileTimestamps = true
    // ausführbare Dateien (Starter, eingebautes Java) bleiben unter Linux/macOS ausführbar
    eachFile {
        if (file.canExecute()) {
            permissions { unix("rwxr-xr-x") }
        }
    }
}

// WiX 3 (candle.exe, light.exe) muss für das MSI im PATH liegen
fun wixAvailable(): Boolean = System.getenv("PATH").orEmpty().split(File.pathSeparator)
    .any { File(it, "candle.exe").isFile && File(it, "light.exe").isFile }

// ./gradlew :ppt-updater-ui:packageWindows → Programmverzeichnis, Portable-ZIP und (mit WiX 3) MSI
tasks.register("packageWindows") {
    group = "distribution"
    description = "Alles für Windows: Programmverzeichnis mit EXE, Portable-ZIP und, falls WiX 3 installiert ist, MSI"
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
