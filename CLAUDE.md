# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

# PPT Updater

Desktop app (prototype: command line) that fills PowerPoint templates (also Excel and Word) via named shapes from
data sources: JDBC, Excel/CSV, REST (no OData).
Main target platform is **Windows**; packages are also built for macOS and Linux (x64, arm64).
Repository: public on GitHub, `git@github.com:karlkauc/ppt-updater.git` (Apache-2.0, `LICENSE`/`NOTICE`).

## Build and test

```
./gradlew build                              # everything incl. tests and documentation checks
./gradlew :ppt-updater-core:test --tests '*ChartBinderTest*'   # single test class (--tests '*Class.method')
./gradlew :ppt-updater-cli:shadowJar         # executable JAR
./gradlew :ppt-updater-core:exampleTemplate  # regenerate examples/MonthlyReport_Template.pptx (14 slides) + Disclaimer.pptx
./gradlew :ppt-updater-core:exampleXlsxTemplate  # regenerate examples/RiskReport_Template.xlsx (Excel demo)
./gradlew :ppt-updater-core:exampleDocxTemplate  # regenerate examples/Factsheet_Template.docx (Word demo)
./gradlew :ppt-updater-core:exampleWorkbook  # regenerate examples/sample-risk.xlsx (demo data source risk)
./gradlew :ppt-updater-core:exampleDatabase  # sample data (generated part of sample-database.sql, sample-annual-returns.csv)
./gradlew docs                               # regenerate the documentation site (EN/DE) incl. screenshots
./gradlew :ppt-updater-docs:docsPages        # only the documentation pages, no screenshots
./gradlew :ppt-updater-ui:packageApp         # program folder with bundled Java (jpackage)
./gradlew :ppt-updater-ui:jlinkRuntime        # slim Java runtime (jlink, runtimeModules; -Pruntime=full = full one)
./gradlew :ppt-updater-ui:packageInstaller   # installers of this system: .msi (WiX 3), .dmg, .deb/.rpm
./gradlew :ppt-updater-ui:packagePortable    # portable archive of the program folder (after packageApp; Linux .tar.gz)
./gradlew :ppt-updater-ui:packageAll         # everything for this system (packageWindows = same); bauen-windows.bat
./gradlew test jacocoTestReport              # test coverage (build/reports/jacoco)
./gradlew dependencyUpdates                  # newer versions of the libraries
./gradlew securityCheck                      # vulnerability scan (OWASP Dependency-Check, needs NVD_API_KEY, from CVSS 7)
./gradlew :ppt-updater-ui:thirdPartyLicenses # SBOM (CycloneDX) + third-party licenses, checks config/licenses (in build)
./gradlew testNachweis                       # test evidence (TestEvidenceGenerator) into build/testnachweis, not in git
scripts/postgres-test.sh                     # PostgresIT against Docker PostgreSQL (127.0.0.1, random password);
                                             # without PPT_TEST_POSTGRES_URL PostgresIT is skipped
```

Packages use their own jlink runtime (`runtimeModules` in `ppt-updater-ui/build.gradle.kts`, locales de,en,
`-PruntimeLocales=…`) and the package JAR `packageJar` (only native libraries of the build platform);
`checkRuntimeModules` (jdeps) fails if a module is missing. Without `jdk.localedata` there are only English month names.
On macOS `packageApp` builds `PPT Updater.app` (icon `ppt-updater.icns`, bundle version 1.0.0 while the version starts with 0).
SpotBugs runs in `build` and fails on new findings; justified exclusions in `config/spotbugs/exclude.xml`.
Licenses: `ThirdPartyLicensesTask` (buildSrc) reads the CycloneDX SBOM, writes `THIRD-PARTY-LICENSES.html` and
`licenses.json` (resource for File → About) and fails on a license not approved in `config/licenses/allowed-licenses.txt`.
Packages contain the folder `licenses` (license list, SBOM, `NOTICE.txt`, `libraries/<jar>/`). `LegalFilesTask` (buildSrc)
collects LICENSE/NOTICE of the libraries; shadowJar/packageJar exclude the colliding originals
(`isMergedLegalFile`) and put the collection under `META-INF/third-party`. `securityCheck` is a release step, not part
of `build`; exclusions justified and time-limited in `config/dependency-check/suppressions.xml`.
Java 25 and JavaFX 25 (LTS), Gradle 9.9.4. The toolchain requires Temurin (foojay downloads it if needed); the Gradle
daemon also runs on Temurin 25 (`gradle/gradle-daemon-jvm.properties`, regenerate with `./gradlew updateDaemonJvm
--jvm-version=25 --jvm-vendor=adoptium`), independent of `JAVA_HOME` (some JDKs report versions like `25.0.5.0.3`
that break the Kotlin compiler of the build scripts); Liberica "full" brings its own JavaFX and would hide the
JavaFX libraries. `--enable-native-access=ALL-UNNAMED` (manifest, tests, jpackage).

Version: only in `gradle.properties` (`version=…`); `PptUpdater.VERSION` reads it from the generated
`version.properties`. Release: `securityCheck`, set the version without `-SNAPSHOT`, `./gradlew docs`, commit, push
tag `v<version>` → workflow `release.yml` builds packages for windows-x64, macos-arm64, macos-x64, linux-x64 and
linux-arm64 and creates a GitHub release.
CI (`ci.yml`) runs on push to `main` and for pull requests, `release.yml` for tags and on demand.
Still check locally with `./gradlew build` before every commit.

Java 25, Gradle wrapper, versions in `gradle/libs.versions.toml`, shared settings in `buildSrc`.

## Modules

- `ppt-updater-core`: configuration (`config`), JDBC (`data`), binders (`binding`), POI helpers (`pptx`), run/report (`run`), engine `PptUpdater`.
  Flow of a run (`PptUpdater.execute`, also for `dryRun` without writing): check parameters → load template
  (`.potx` is saved as `.pptx`) → `ShapeIndex` → checks (`checks`) → repeat slides per row (`repeat`) and spread
  tables with `rowsPerSlide` over following slides (then rebuild `ShapeIndex`) → start all queries in parallel
  up front (virtual threads, at most `maxConnections` per source) → bindings one after another via the `Binder` of
  their `BindingType` (`Text`, `Table`, `Chart`, `Slide`, `Image`, `Shape`) → remove/move/append slides → write
  atomically (`io/AtomicFiles`, optionally encrypted) → report `<output>.report.json`.
  New binding type: `BindingType` + `Binder` + entry in `PptUpdater.binders` + docs in both languages (`DocsTest`).
  SQL runs read-only with named parameters (`sql/ReadOnlySql`, `sql/NamedParameterSql`).
- Template formats: `core/document` (`DocumentFormat` from the extension of `template`, `TemplateDocument<T>`,
  `TargetIndex<T>`); `PptxDocument` (`core/pptx`), `XlsxDocument` (`core/xlsx`), `DocxDocument` (`core/docx`).
  Excel targets (`XlsxIndex`, in this order): Excel table → named range (workbook) → object name of the drawing →
  sheet. Tables insert after the last data row; `XlsxRefs` adjusts formulas, names, conditional formatting and chart
  references (`c:f`). Colors in Excel only as ARGB (`XlsxCells.color`), otherwise Excel "repairs" the file.
  Example `examples/risk-report.json` + `RiskReport_Template.xlsx` (`./gradlew :ppt-updater-core:exampleXlsxTemplate`);
  Word targets (`DocxIndex`): tag of a content control → bookmark → table caption (`tblCaption`) → name of a
  picture/chart (`docPr`) → title → `document` (whole document, without named controls/tables).
  `DocxText` replaces placeholders across run boundaries directly in the XML; POI caches XWPF runs/rows, so tests
  read the document again. Example `factsheet.json` + `Factsheet_Template.docx` (`exampleDocxTemplate`).
  Preview in the UI via `TemplatePreview.open` (PPTX `SlidePreview`, simplified `XlsxPreview` per sheet and
  `DocxPreview` with estimated page breaks; target boxes as `SlidePreview.ShapeBox`, renaming only for PPTX).
  `OoxmlSchema.violations` checks PPTX, XLSX and DOCX against the schema.
  Example files: `MonthlyReport_Template.pptx`, `RiskReport_Template.xlsx`, `Factsheet_Template.docx`,
  `sample-database.sql`, `sample-risk.xlsx`, `sample-annual-returns.csv`, `monthly-report.json`, `risk-report.json`,
  `factsheet.json`, `colors.json`, `examples/library` (`bonds/`, `funds/`, `holdings/`, `performance/`, `risk/`).
- `ppt-updater-cli`: picocli commands `run`, `validate`, `shapes`, `test-connection`, `library`, `password`; exit codes in
  `ExitCodes`; language `--lang`/`PPT_UPDATER_LANG`; help texts stay German in the annotations and are translated
  when shown (`HelpTranslation`).
- `ppt-updater-ui`: JavaFX user interface (JavaFX 25, AtlantaFX, Ikonli); `./gradlew :ppt-updater-ui:run` starts it,
  `:ppt-updater-ui:shadowJar` builds a JAR with the JavaFX libraries for Windows **and** the build machine.
  Tests run headless (TestFX + Monocle) and save screenshots under `ppt-updater-ui/build/screenshots/`.
  Structure like MS Office: `Ribbon`/`RibbonGroup` (pages provide their groups via `RibbonPage`, keyboard via
  `PageActions`), `Backstage` (File view, also the start screen), `StatusBar`, `KeyTips`; colors (accent
  PowerPoint orange-red) in `office-light.css`/`office-dark.css`, which `ThemeManager` attaches to the AtlantaFX theme.
  Questions about unsaved changes via `Dialogs.askSave` (Save / Don't save / Cancel).
  Language: texts in code in German in `tr("…")` (`core/i18n/I18n`), English in `<module>-en.txt` per module
  (`core-en.txt`, `cli-en.txt`, `ui-en.txt`; text into the lowest module that uses it; pairs `de:`/`en:`);
  `I18nTest` requires a translation with the same placeholders for every `tr` text (first argument a literal only).
  Without a setting the UI follows the system language (German for a German system, otherwise English).
  Tests run in German (`-Dpptupdater.language=de`); `EnglishScreenshotsTest` creates `en-*` screenshots for the
  English manual. SQL fields: `SqlEditor` (RichTextFX) with `SqlHighlighter`.
- `ppt-updater-docs`: documentation generator and documentation tests (not part of the distribution).
- Passwords: `core/secret` – order `passwordEnv` (environment variable) → Windows Credential Manager
  (entry "PPT Updater/<id>", JNA in `WindowsCredentialStore`, testable on Windows only) → no password.
  UI tests use `InMemorySecretStore` with the label of the Windows store (screenshots).
- Query library: `core/library` – `.sql` files with a comment header (`LibraryQueryParser`, keys `@title.de/en`,
  `@desc.de/en`, `@source`, `@tags`, `@param`, `@column`), ID = path without `.sql`. `libraries.json` next to
  `datasources.json` (without the file: folder `library/`) is loaded by `ConfigLoader.loadDataSources` as
  `DataSourcesConfig.library`. Bindings/checks/series: `libraryQuery` + `arguments`; resolved via
  `LoadedPresentation.resolveQuery` → `ResolvedQuery` (parameters per query, `QueryArguments`). Example:
  `examples/library` (the demo copies `DemoWorkspace.LIBRARY`); tests with their own data sources attach
  `testsupport/ExampleLibrary.of()`. CLI `library`.
  UI: `QuerySourceEditor` (modes inline/file/library, mapping grid, "Add to Library" → `LibraryAdoption`); dialogs
  in `LibraryDialogs`, called via `Dialogs` (tests: `TestDialogs.libraryAnswers`/`adoptAnswer`/`librariesAnswer`).
  Page "Library" (`LibraryView`, Ctrl+5, KeyTip L): tree, editor per `.sql` file (FileStamps), test, usages
  (`Workspace.libraryUsages`), rename with `Workspace.renameLibraryReferences` (call before deleting the old file),
  `libraries.json` via `Dialogs.editLibraries`. Jumps via `MainView` (`openInLibrary`, `openUsage` →
  `PresentationsView.openAt`). `@column` provides column suggestions without a test
  (`PresentationsView.offerLibraryColumns`); `ConfigValidator.hints` reports undescribed columns as a hint
  (no error; `validate` and "Check").
- Workspace of the UI: `core/workspace/Workspace` (`datasources.json`, `colors.json`, `libraries.json`,
  `presentations/`, `templates/`, `output/`, `library/`, `drivers/`). Older workspaces with the German names
  (`praesentationen/`, `vorlagen/`, `ausgabe/`, `bibliothek/`, `treiber/`, `farben.json`, `bibliotheken.json`,
  reports `*.protokoll.json`) keep working: `core/io/LegacyNames` uses the German name only if it exists and the
  English one does not. CI colors (`ColorConfig`) are loaded by `ConfigLoader.loadDataSources` from `colors.json`
  next to it and attached to `DataSourcesConfig.colors` (not stored in datasources.json); `ChartXml` sets the colors
  in the chart. Page "Colors" (`ColorsView`, Ctrl+4) edits `colors.json`; pages with changes implement `UnsavedChanges`.

## Documentation – update with every feature

The documentation (GitHub Pages: https://karlkauc.github.io/ppt-updater/, served from `docs/` on `main`) exists in
English (primary language) and German. Every change to features, options, configuration fields, messages or
behavior belongs in **both** sources:

1. Add text to `ppt-updater-docs/src/site/en.html` **and** `de.html` (same pages `<!--@page name | Title-->`,
   same `<h2>`/`<h3>` structure). If it concerns data flows, security, operation or tests, also the IT handbook
   `it-en.html`/`it-de.html`. Links in the sources stay simple (`#id`, `it-en.html#id`, `de.html#id`); the
   generator inserts the page. Start page `landing.html` (English), frame of all pages `layout.html`,
   search/menu/theme in `docs/assets/docs.js`.
2. Run `./gradlew docs`: writes `docs/index.html`, `docs/{en,de}/*.html`, `docs/{en,de}/search-index.js` and
   `docs/images/*.png` (needs LibreOffice Impress). Only the pages without screenshots: `./gradlew :ppt-updater-docs:docsPages`.
3. Commit the generated files.

Documentation look (`docs/assets/docs.css`) and app icon (`ppt-updater-ui/src/packaging/make-icons.py`, also writes
`docs/assets/icon.png`/`favicon.png`) follow the Office colors of the UI (`office-light.css`/`office-dark.css`).
Help (F1) opens `docs/<lang>/user-interface.html#<anchor>` (`Help.anchor`, `HelpTest` checks the anchors).

Never write generated content (help texts, output, report, example files) by hand into `docs/`, but via markers in
the sources: `<!--@snippet name-->`, `<!--@file name-->`, `<!--@version-->` (see `DocsGenerator`). Add new output as
a snippet in `DocsGenerator.snippets`.

`DocsTest` fails the build if the generated pages are outdated, a link of the site has no target, or a command,
option, configuration field, binding type, status or exit code is not described in one language.
Developer documentation: `DEVELOPMENT.md`.

## Line endings

`.gitattributes` enforces LF (except `.bat`), because `DocsTest` compares the generated pages byte by byte –
also on Windows runners.

## Local databases (security)

Locally started PostgreSQL instances (Docker, Testcontainers, native) must **not be reachable from outside** and
need a **strong password**: bind only to `127.0.0.1` (`-p 127.0.0.1:5432:5432`, never `-p 5432:5432`;
Testcontainers publishes on all interfaces by default), generate the password randomly
(e.g. `openssl rand -base64 32`), pass it only via environment variable, never commit it, no `trust` authentication,
stop the instance after the tests.

## Conventions

- Primary language is **English**: identifiers, comments, Javadoc, commit messages, docs (German second).
  User-facing texts: German source text in `tr("…")` (lookup key), English in `<module>-en.txt`.
- Errors of a binding are reported as `BindingException` **before** anything is changed (F16).
- Do not edit example data by hand, but in `ExampleDatabase` (daily prices with a fixed start value, everything else
  derived from them) or `ExampleWorkbook`; tests check that the committed files match the generator (target names
  and texts of the templates too).
- Example files in `examples/` are test data at the same time (end-to-end tests, docs); configuration, template,
  `sample-database.sql` and docs must fit together.
- After every completed step: build green, then commit after the user's approval.

## Pitfalls (POI)

- POI knows chart frames created with `addChart` only after reading the presentation again.
- Never call `XSLFChart.saveWorkbook`: POI writes the loaded workbook itself when saving; a second call appends a
  copy and makes the embedded file unreadable (`ChartBinderTest` checks this).
- `poi-ooxml-full` instead of `poi-ooxml-lite`, because real PowerPoint charts use schema types missing in lite.
- Shape names and slide backgrounds can only be set via the XML in POI (see `TestDecks`, `ExampleTemplate`).
- Tables are edited directly in the XML (`TableXml`), because POI's table objects cache rows.
