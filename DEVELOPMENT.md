# PPT Updater – Developer documentation

Overview for users: [README](README.md). User manual: <https://karlkauc.github.io/ppt-updater/>
(English and German). How to contribute: [CONTRIBUTING.md](CONTRIBUTING.md).

## Overview

PPT Updater fills PowerPoint templates (and Excel/Word templates) from data sources via named shapes. The engine
reads the template with Apache POI, runs one read-only SQL query per binding and replaces texts, tables, chart data,
images and shapes. The result is a new `.pptx` (optionally a PDF via LibreOffice) and a JSON run report
(`<output>.report.json`).

- **Language and platform:** Java 25, JavaFX 25 (both LTS), Gradle 9.9.4 (wrapper). Main target platform is Windows; packages are also built for macOS and Linux.
- **Dependency versions:** `gradle/libs.versions.toml`; shared build settings in `buildSrc`.
- **App version:** only in `gradle.properties` (`version=…`).

## Modules

| Module | Contents |
|---|---|
| `ppt-updater-core` | Configuration (`config`), data sources (`data`), binders (`binding`), POI helpers (`pptx`, `xlsx`, `docx`), run and report (`run`), engine `PptUpdater`. No user interface, testable on its own. |
| `ppt-updater-cli` | Command line with picocli: `run`, `validate`, `shapes`, `test-connection`, `library`, `password`. Exit codes in `ExitCodes`. |
| `ppt-updater-ui` | JavaFX user interface in Office style (AtlantaFX, Ikonli, RichTextFX): ribbon, backstage (File view), status bar, KeyTips. The JAR contains JavaFX for Windows and for the build machine. |
| `ppt-updater-docs` | Generator and tests for the user manual and IT handbook; not part of the distribution. |

### Data sources

All sources implement `DataSourceConnector` (query with `:parameter`, preview, cancel, connection test, table list).
`Connectors.create` chooses by the `type` of the data source:

- `jdbc` (default): `JdbcConnector`. Connections are read-only, autocommit is off. Only single `SELECT`/`WITH`
  queries are executed (`ReadOnlySql`), JDBC URLs are checked (`JdbcUrls`). Drivers that reject `setReadOnly`
  (e.g. DuckDB) are still used, with a note in the log. Additional drivers go as JARs into the folder `drivers`
  next to `datasources.json` (`DriverFolder`; the former German name `treiber` still works).
- `excel`, `csv`, `rest`, `inline` (files, HTTP interfaces and fixed values): `TabularConnector` loads the tables via a
  `TableLoader` (`ExcelLoader` with POI, `CsvLoader`, `RestLoader` with `java.net.http` and Jackson, fixed values
  from the configuration) with `H2TableWriter` into an in-memory H2 database (column types are inferred, names
  cleaned). The queries then run through an inner `JdbcConnector`. Further source types without their own database
  plug in here.

`RestLoader` loads per query only the endpoints whose table name occurs in the SQL, with run parameters filled in;
redirects are not followed. Tests run against `com.sun.net.httpserver.HttpServer` on `127.0.0.1`.

`DataSources` keeps up to `maxConnections` connections per data source and run. Sources without JDBC always use
exactly one connection.

### Workspace

The user interface works in a workspace (`core/workspace/Workspace`): `datasources.json`, `colors.json`,
`libraries.json`, and the folders `presentations/`, `templates/`, `output/`, `library/` and `drivers/`. Older
workspaces with the German names (`praesentationen/`, `vorlagen/`, `ausgabe/`, `bibliothek/`, `treiber/`,
`farben.json`, `bibliotheken.json`) keep working: `core/io/LegacyNames` uses the German name only if it exists and
the English one does not. Run reports end in `.report.json`/`.report.xlsx`; `RunReports` also lists the former
`.protokoll.*` files.

### Passwords

`core/secret`, in this order: `passwordEnv` (environment variable) → Windows Credential Manager (entry
"PPT Updater/&lt;id&gt;", JNA in `WindowsCredentialStore`) → no password.

### Languages

User-facing texts are written in German in the code inside `tr("…")` (`core/i18n/I18n`; the German text is the
lookup key), the English texts are in `<module>-en.txt` per module. `I18nTest` requires a translation with the same
placeholders for every text. Without a setting the app follows the system language (English unless the system is
German).

## Build and test

```
./gradlew build                              # everything incl. tests, SpotBugs and documentation checks
./gradlew :ppt-updater-cli:shadowJar         # executable JAR of the command line
./gradlew :ppt-updater-ui:shadowJar          # user interface as JAR
./gradlew :ppt-updater-ui:run                # start the user interface
./gradlew :ppt-updater-core:exampleTemplate  # regenerate examples/MonthlyReport_Template.pptx (+ Disclaimer.pptx)
./gradlew :ppt-updater-core:exampleXlsxTemplate  # regenerate examples/RiskReport_Template.xlsx
./gradlew :ppt-updater-core:exampleDocxTemplate  # regenerate examples/Factsheet_Template.docx
./gradlew :ppt-updater-core:exampleWorkbook  # regenerate examples/sample-risk.xlsx (demo data source "risk")
./gradlew :ppt-updater-core:exampleDatabase  # regenerate the demo data (sample-database.sql, sample-annual-returns.csv)
./gradlew docs                               # regenerate the manual (EN/DE) incl. screenshots
./gradlew test jacocoTestReport              # test coverage per module (build/reports/jacoco)
./gradlew dependencyUpdates                  # show newer stable versions of the dependencies
./gradlew securityCheck                      # vulnerability scan (OWASP Dependency-Check, needs NVD_API_KEY)
./gradlew testNachweis                       # test evidence of the version (build/testnachweis)
scripts/postgres-test.sh                     # integration test against PostgreSQL in Docker
```

- **Java for Gradle:** the Gradle daemon always runs on Temurin 25 (`gradle/gradle-daemon-jvm.properties`),
  regardless of `JAVA_HOME`; Gradle downloads it if needed. Some JDKs report versions such as `25.0.5.0.3`, which the
  Kotlin compiler of the build scripts cannot parse. Regenerate the file with
  `./gradlew updateDaemonJvm --jvm-version=25 --jvm-vendor=adoptium`.
- **Toolchain:** the code is compiled and tested with a Temurin JDK 25 that Gradle downloads if needed (foojay).
  JDKs with built-in JavaFX (e.g. Liberica "full") are excluded because they would hide the JavaFX libraries of the
  user interface. `--enable-native-access=ALL-UNNAMED` is set in the manifest, tests and jpackage.
- **UI tests** run headless (TestFX, Monocle) and write screenshots to `ppt-updater-ui/build/screenshots/`. Tests run
  in German (`-Dpptupdater.language=de`); `EnglishScreenshotsTest` produces the English screenshots.
- **SpotBugs** runs in `build` and fails on new findings. Justified exclusions are in `config/spotbugs/exclude.xml`.
- **PostgreSQL test:** `scripts/postgres-test.sh` starts a container bound to `127.0.0.1` only, with a random
  password, loads the example data, runs `PostgresIT` (data types, read-only protection, cancellation, example end to
  end) and removes the container again. Without its environment variables the test is skipped.
- **Example files** in `examples/` are test data for end-to-end tests and the documentation at the same time. Change
  them only through their generators (`ExampleTemplate`, `ExampleXlsxTemplate`, `ExampleDocxTemplate`,
  `ExampleWorkbook`, `ExampleDatabase`); tests check that the committed files match the generators.
- **Icon and documentation look:** `python3 ppt-updater-ui/src/packaging/make-icons.py` (Pillow) draws the app icon
  in all sizes (`.ico`, `.icns`, PNG, window icons) plus logo and favicon of the documentation. The colors of the icon
  and of `docs/assets/docs.css` follow the Office colors of the user interface (`office-light.css`, `office-dark.css`).

## Packages

```
./gradlew :ppt-updater-ui:packageApp         # program folder with bundled Java (jpackage)
./gradlew :ppt-updater-ui:jlinkRuntime       # only the slim Java runtime (build/jlink/runtime)
./gradlew :ppt-updater-ui:packageInstaller   # installers of this system: .msi (WiX 3), .dmg, .deb/.rpm
./gradlew :ppt-updater-ui:packagePortable    # portable archive of the program folder (.zip, Linux .tar.gz)
./gradlew :ppt-updater-ui:packageAll         # all of the above for this system (packageWindows: same, older name)
```

Packages are built for the system and architecture of the build machine; all files are named
`PPT-Updater-<version>-<platform>.<type>` in `ppt-updater-ui/build/jpackage` with the platforms `windows-x64`,
`macos-arm64`, `macos-x64`, `linux-x64` and `linux-arm64`. The single installer tasks are `packageMsi`,
`packageDmg`, `packageDeb` and `packageRpm`; a task is skipped with a note if a program it needs is not on the
`PATH` (WiX 3 `candle`/`light`, `dpkg-deb` and `fakeroot`, `rpmbuild`). JavaFX and JNA are resolved for the
architecture of the build machine (`hostArch`, `javafxClassifier`, `jnaFolder` in `ppt-updater-ui/build.gradle.kts`).

- **Windows:** double-click `bauen-windows.bat` (or run `gradlew.bat :ppt-updater-ui:packageWindows`). Result in
  `ppt-updater-ui\build\jpackage`: the folder `PPT Updater` with `PPT Updater.exe` (user interface) and
  `ppt-updater.exe` (command line), both with bundled Java, plus `PPT-Updater-<version>-windows-x64-portable.zip`
  and, if WiX Toolset 3 is on the `PATH`, the `.msi`. Without WiX only the installer is skipped.
- **macOS:** the bundle `PPT Updater.app` (icon `ppt-updater.icns`), the command line in
  `Contents/MacOS/ppt-updater`; `.dmg` and portable ZIP. macOS does not allow a version starting with 0, so the
  bundle carries version 1.0.0 until version 1.0; the program shows its real version. Signed only if
  `MAC_SIGNING_IDENTITY` (and optionally `MAC_SIGNING_KEYCHAIN`) is set, see *Signing* below; otherwise confirm
  the first start under System Settings → Privacy & Security → "Open Anyway".
- **Linux:** program folder `PPT Updater` with `bin/PPT Updater` and `bin/ppt-updater`; `.deb` and `.rpm`
  (package name `ppt-updater`, installs to `/opt/ppt-updater`, menu entry) and portable `.tar.gz`. jpackage takes
  the package dependencies of the `.deb` from the build system, so the release builds them on Ubuntu 22.04
  (its package names are also provided by newer releases).
- **Portable archives** contain `README-portable.txt` (start instructions per system, English and German).
- **Bundled Java:** the packages contain their own slim runtime built with jlink: the modules from `runtimeModules` in
  `ppt-updater-ui/build.gradle.kts` and the locales `de,en`, compressed (about 130 MB instead of 210 MB).
  `checkRuntimeModules` uses jdeps to check that no required module is missing. More languages:
  `-PruntimeLocales=de,en,fr` (or `*`); full runtime: `-Pruntime=full`. Without `jdk.localedata` there are only
  English month names. The package JAR (`packageJar`) contains only the native libraries of the build platform.
- **Licenses:** packages contain the folder `licenses` (license list, SBOM, `NOTICE.txt`, `libraries/<jar>/`, plus
  `PPT-Updater-LICENSE.txt` and `PPT-Updater-NOTICE.txt`).

## License

Own code is under the Apache License 2.0 (`LICENSE`, `NOTICE` in the root folder). Both files go into the JARs
(`META-INF/LICENSE`, `META-INF/NOTICE`) and as `PPT-Updater-LICENSE.txt` and `PPT-Updater-NOTICE.txt` into the
folder `licenses` of the package (there `NOTICE.txt` is the collection of the libraries' notices). New libraries need
a license from `config/licenses/allowed-licenses.txt` (check `thirdPartyLicenses` in `build`); the list contains only
licenses compatible with Apache-2.0 and distribution as a binary package. `ThirdPartyLicensesTask` (buildSrc) reads
the CycloneDX SBOM and writes `THIRD-PARTY-LICENSES.html` and `licenses.json`; `LegalFilesTask` collects the
LICENSE/NOTICE files of the libraries.

## Continuous integration and release

- **CI** (`.github/workflows/ci.yml`): on every push to `main` and for pull requests, builds and runs all tests on
  Linux. Every commit is still checked locally with `./gradlew build` first.
- **Release** (`.github/workflows/release.yml`): for version tags and on demand (*Actions → Release → Run
  workflow*). One job per platform: `windows-latest` (windows-x64), `macos-latest` (macos-arm64), `macos-15-intel`
  (macos-x64), `ubuntu-22.04` (linux-x64) and `ubuntu-22.04-arm` (linux-arm64). The Windows job also runs all tests
  (including the Credential Manager and the user interface) and the test evidence. Every job builds program folder,
  installers and portable archive, checks the bundled command line with a demo run and uploads the packages as the
  artifact `ppt-updater-<platform>`. For a tag, the job `release` then creates the GitHub release with all files.
- **Signing:** if the secrets `WINDOWS_SIGNING_CERT` (PFX file as Base64) and `WINDOWS_SIGNING_PASSWORD` are set, the
  Windows job signs installer and programs with a timestamp.
- **macOS signing and notarization:** with the secrets `MACOS_SIGNING_CERT` (certificate "Developer ID Application"
  with private key, exported from the keychain as `.p12`, Base64), `MACOS_SIGNING_PASSWORD` (password of the
  `.p12`), `APPLE_API_KEY` (content of the App Store Connect API key `.p8`), `APPLE_API_KEY_ID` and
  `APPLE_API_ISSUER`, the macOS jobs import the certificate into a temporary keychain and set
  `MAC_SIGNING_IDENTITY`/`MAC_SIGNING_KEYCHAIN`. The build then signs the native libraries inside the package JAR
  (`signMacNatives`, `SignMacNativesTask` in buildSrc: JavaFX `.dylib`, JNA `.jnilib`; notarization checks them
  too) and jpackage signs runtime, launchers and bundle (hardened runtime). The workflow notarizes the app with
  `notarytool`, staples the ticket, signs, notarizes and staples the `.dmg` and checks both with `spctl`. Without
  the secrets the macOS packages stay unsigned. Set the secrets with
  `gh secret set MACOS_SIGNING_CERT < <(base64 -i cert.p12)`, `gh secret set APPLE_API_KEY < AuthKey_XXXX.p8` etc.

Releasing a version:

1. Vulnerability scan: `NVD_API_KEY=… ./gradlew securityCheck` (OWASP Dependency-Check, fails from CVSS 7; report
   `ppt-updater-ui/build/reports/dependency-check-report.html`). Fix findings with newer versions or, if they
   demonstrably do not affect PPT Updater, add them with reason and expiry date to
   `config/dependency-check/suppressions.xml`. The NVD key is free
   (<https://nvd.nist.gov/developers/request-an-api-key>) and never goes into the repository.
2. Set the version without `-SNAPSHOT` in `gradle.properties`, run `./gradlew docs`, commit. Optionally run
   `./gradlew testNachweis` locally (test evidence in `build/testnachweis`, part of the package); `release.yml`
   creates it for the Windows packages itself.
3. Create and push the tag: `git tag v<version> && git push origin v<version>`. `release.yml` checks that tag and
   version match, builds the packages for all five platforms and creates a GitHub release with them.
4. Then set the next development version, e.g. `1.1.0-SNAPSHOT`.

## Updating the documentation

The user manual and the IT handbook exist in English and German. Sources in `ppt-updater-docs/src/site/`:

| File | Contents |
|---|---|
| `en.html`, `de.html` | User manual, one file per language. `<!--@page name \| Title-->` before an `<h2>` starts a new page `name.html`; both languages have the same pages in the same order. |
| `it-en.html`, `it-de.html` | IT handbook (data flows, security, operations, test evidence). |
| `landing.html` | English start page (`docs/index.html`). |
| `layout.html` | Shared layout: title bar, language switch to the same page, sidebar with all pages and the headings of the current page, previous/next, search, light/dark theme. |

`./gradlew docs` writes `docs/index.html`, `docs/en/*.html`, `docs/de/*.html`, the search indexes
`docs/en/search-index.js` and `docs/de/search-index.js`, `docs/assets/` and the screenshots in `docs/images/`. The
generator runs the demo and inserts help texts, output, the run report and example files through markers
(`<!--@snippet name-->`, `<!--@file name-->`, `<!--@version-->`); never write generated content by hand. Links inside
the sources use `#id`; the generator turns them into `page.html#id`. LibreOffice Impress (`soffice`, path optionally
via the environment variable `SOFFICE`) renders the slide screenshots; the UI screenshots come from the UI tests.

GitHub Pages serves `docs/` from `main` at <https://karlkauc.github.io/ppt-updater/> (`docs/.nojekyll`, no workflow).
The packages contain the same pages for *Help* (F1 opens the matching section of the user interface page).

`DocsTest` fails the build when

- the committed pages differ from what the generator produces now (run `./gradlew docs` and commit the result),
- a command, option, configuration field, binding type, status or exit code is not described in both languages,
- the two languages differ in pages or headings, or
- a link in the generated pages points to a page or section that does not exist.

`.gitattributes` enforces LF line endings because the comparison is byte-exact, also on Windows runners. Every change
to features, options, configuration fields, messages or behavior belongs into both languages; data flows, security,
operation and tests also into the IT handbook.

## Conventions

- Primary language is English: identifiers, comments, Javadoc, commit messages, documentation (German second).
  User-facing texts: German source text in `tr("…")`, English in `<module>-en.txt`.
- Errors of a binding are reported as `BindingException` before anything is changed.
- SQL runs read-only with named parameters (`sql/ReadOnlySql`, `sql/NamedParameterSql`).
- New binding type: `BindingType` + `Binder` + entry in `PptUpdater.binders` + documentation in both languages.

## Pitfalls with Apache POI

- POI only knows chart frames newly created with `addChart` after reading the presentation again.
- Never call `XSLFChart.saveWorkbook`: POI writes the workbook itself when saving; a second call appends a copy and
  makes the embedded file unreadable (`ChartBinderTest` checks this).
- `poi-ooxml-full` instead of `poi-ooxml-lite`, because real PowerPoint charts use schema types missing in lite.
- Shape names and slide backgrounds can only be set through the XML; tables are edited directly in the XML
  (`TableXml`) because POI's table objects cache rows.
- POI caches XWPF runs and rows: Word tests read the document again before checking it.
- Colors in Excel only as ARGB (`XlsxCells.color`), otherwise Excel "repairs" the file.
