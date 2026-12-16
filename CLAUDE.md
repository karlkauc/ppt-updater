# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

# PPT Updater

Desktop-App (Prototyp: Kommandozeile), die PowerPoint-Vorlagen über benannte Shapes aus JDBC-Datenbanken befüllt.
Datenquellen: JDBC, Excel/CSV, REST (kein OData).
Zielplattform ist **Windows**.
Repository: öffentlich auf GitHub, `git@github.com:karlkauc/ppt-updater.git` (Apache-2.0, `LICENSE`/`NOTICE`).

## Bauen und testen

```
./gradlew build                              # alles inkl. Tests und Doku-Prüfung
./gradlew :ppt-updater-core:test --tests '*ChartBinderTest*'   # einzelne Testklasse (--tests '*Klasse.methode')
./gradlew :ppt-updater-cli:shadowJar         # ausführbares JAR
./gradlew :ppt-updater-core:exampleTemplate  # examples/MonthlyReport_Template.pptx (14 Folien) + Disclaimer.pptx neu erzeugen
./gradlew :ppt-updater-core:exampleXlsxTemplate  # examples/RiskReport_Template.xlsx (Excel-Demo) neu erzeugen
./gradlew :ppt-updater-core:exampleDocxTemplate  # examples/Factsheet_Template.docx (Word-Demo) neu erzeugen
./gradlew :ppt-updater-core:exampleWorkbook  # examples/sample-risk.xlsx (Demo-Datenquelle risiko) neu erzeugen
./gradlew :ppt-updater-core:exampleDatabase  # Beispieldaten (erzeugter Teil von sample-database.sql, sample-annual-returns.csv)
./gradlew docs                               # Dokumentation (DE/EN) inkl. Screenshots neu erzeugen
./gradlew :ppt-updater-ui:packageApp         # Programmverzeichnis mit eingebautem Java (jpackage)
./gradlew :ppt-updater-ui:jlinkRuntime        # schlanke Java-Laufzeit (jlink, runtimeModules; -Pruntime=full = volle)
./gradlew :ppt-updater-ui:packageInstaller   # Windows-MSI (nur unter Windows, WiX 3)
./gradlew :ppt-updater-ui:packagePortable    # Portable-ZIP aus dem Programmverzeichnis (nach packageApp)
./gradlew :ppt-updater-ui:packageWindows     # alles: Programmverzeichnis, Portable-ZIP, MSI (falls WiX); bauen-windows.bat
./gradlew test jacocoTestReport              # Testabdeckung (build/reports/jacoco)
./gradlew dependencyUpdates                  # neuere Versionen der Bibliotheken
./gradlew securityCheck                      # Schwachstellen-Scan (OWASP Dependency-Check, NVD_API_KEY nötig, ab CVSS 7)
./gradlew :ppt-updater-ui:thirdPartyLicenses # SBOM (CycloneDX) + Drittlizenzen, prüft config/licenses (in build)
./gradlew testNachweis                       # Testnachweis (TestEvidenceGenerator) nach build/testnachweis, nicht im Git
scripts/postgres-test.sh                     # PostgresIT gegen Docker-PostgreSQL (127.0.0.1, Zufallspasswort);
                                             # ohne PPT_TEST_POSTGRES_URL wird PostgresIT übersprungen
```

Pakete nutzen eine eigene jlink-Laufzeit (`runtimeModules` in `ppt-updater-ui/build.gradle.kts`, Locales de,en,
`-PruntimeLocales=…`) und das Paket-JAR `packageJar` (nur native Bibliotheken der Build-Plattform);
`checkRuntimeModules` (jdeps) bricht ab, wenn ein Modul fehlt. Ohne `jdk.localedata` gibt es nur englische Monatsnamen.
Unter macOS baut `packageApp` `PPT Updater.app` (Icon `ppt-updater.icns`, Paketversion 1.0.0 solange die Version mit 0 beginnt).
SpotBugs läuft in `build` und bricht bei neuen Funden ab; begründete Ausnahmen in `config/spotbugs/exclude.xml`.
Lizenzen: `ThirdPartyLicensesTask` (buildSrc) liest die CycloneDX-SBOM, schreibt `THIRD-PARTY-LICENSES.html` und
`licenses.json` (Ressource für Datei → Info) und bricht bei nicht freigegebener Lizenz ab (`config/licenses/allowed-licenses.txt`).
Pakete enthalten den Ordner `licenses` (Lizenzliste, SBOM, `NOTICE.txt`, `libraries/<jar>/`). `LegalFilesTask` (buildSrc)
sammelt LICENSE/NOTICE der Bibliotheken; shadowJar/packageJar schließen die kollidierenden Originale aus
(`isMergedLegalFile`) und legen die Sammlung unter `META-INF/third-party` ab. `securityCheck` ist Freigabe-Schritt, nicht Teil von `build`;
Ausnahmen begründet und befristet in `config/dependency-check/suppressions.xml`.
Java 25 und JavaFX 25 (LTS), Gradle 9.9.4. Toolchain verlangt Temurin (foojay lädt es bei Bedarf); auch der
Gradle-Daemon läuft auf Temurin 25 (`gradle/gradle-daemon-jvm.properties`, neu mit `./gradlew updateDaemonJvm
--jvm-version=25 --jvm-vendor=adoptium`), unabhängig von `JAVA_HOME` (manche JDKs melden Versionen wie
`25.0.5.0.3`, an denen der Kotlin-Compiler der Build-Skripte scheitert); Liberica „full“ bringt eigenes
JavaFX mit und würde die JavaFX-Bibliotheken verdecken. `--enable-native-access=ALL-UNNAMED` (Manifest, Tests, jpackage).

Version: nur in `gradle.properties` (`version=…`); `PptUpdater.VERSION` liest sie aus der erzeugten
`version.properties`. Freigabe: `securityCheck`, Version ohne `-SNAPSHOT` setzen, `./gradlew docs`, committen, Tag `v<version>`
pushen → Workflow `windows.yml` baut MSI und portable ZIP und legt ein GitHub-Release an.
CI (`ci.yml`) läuft bei Push auf `main` und bei Pull Requests, `windows.yml` bei Tags und auf Knopfdruck.
Vor jedem Commit trotzdem lokal mit `./gradlew build` prüfen.

Java 25, Gradle Wrapper, Versionen in `gradle/libs.versions.toml`, gemeinsame Einstellungen in `buildSrc`.

## Module

- `ppt-updater-core`: Konfiguration (`config`), JDBC (`data`), Binder (`binding`), POI-Helfer (`pptx`), Lauf/Protokoll (`run`), Engine `PptUpdater`
  Ablauf eines Laufs (`PptUpdater.execute`, auch für `dryRun` ohne Schreiben): Parameter prüfen → Vorlage laden
  (`.potx` wird als `.pptx` gespeichert) → `ShapeIndex` → Prüfungen (`checks`) → Folien je Zeile vervielfältigen
  (`repeat`) und Tabellen mit `rowsPerSlide` auf Folgefolien verteilen (danach `ShapeIndex` neu) → alle Abfragen
  vorab parallel starten (virtuelle Threads, je Quelle höchstens `maxConnections`) → Bindings nacheinander über den
  `Binder` ihres `BindingType` (`Text`, `Table`, `Chart`, `Slide`, `Image`, `Shape`) → Folien entfernen/verschieben/
  anhängen → atomar schreiben (`io/AtomicFiles`, optional verschlüsselt) → Protokoll `<ausgabe>.protokoll.json`.
  Neuer Binding-Typ: `BindingType` + `Binder` + Eintrag in `PptUpdater.binders` + Doku beider Sprachen (`DocsTest`).
  SQL läuft nur lesend mit benannten Parametern (`sql/ReadOnlySql`, `sql/NamedParameterSql`).
- Vorlagenformate: `core/document` (`DocumentFormat` aus der Endung von `template`, `TemplateDocument<T>`,
  `TargetIndex<T>`); `PptxDocument` (`core/pptx`), `XlsxDocument` (`core/xlsx`), `DocxDocument` (`core/docx`).
  Excel-Ziele (`XlsxIndex`, Reihenfolge): Excel-Tabelle → benannter Bereich (Arbeitsmappe) → Objektname der
  Zeichnung → Blatt. Tabellen fügen hinter der letzten Datenzeile ein; `XlsxRefs` zieht Formeln, Namen, bedingte
  Formatierung und Chart-Bezüge (`c:f`) nach. Farben in Excel nur als ARGB (`XlsxCells.color`), sonst „Reparatur“.
  Beispiel `examples/risk-report.json` + `RiskReport_Template.xlsx` (`./gradlew :ppt-updater-core:exampleXlsxTemplate`);
  Word-Ziele (`DocxIndex`): Tag eines Inhaltssteuerelements → Textmarke → Tabellen-Titel (`tblCaption`) → Name
  eines Bilds/Charts (`docPr`) → Titel → `document` (ganzes Dokument, ohne benannte Steuerelemente/Tabellen).
  `DocxText` ersetzt Platzhalter über Run-Grenzen direkt im XML; POI hält XWPF-Runs/-Zeilen zwischengespeichert,
  Tests lesen daher neu ein. Beispiel `factsheet.json` + `Factsheet_Template.docx` (`exampleDocxTemplate`).
  Vorschau in der Oberfläche über `TemplatePreview.open` (PPTX `SlidePreview`, vereinfacht `XlsxPreview` je Blatt
  und `DocxPreview` mit geschätztem Seitenumbruch; Zielkästen als `SlidePreview.ShapeBox`, Umbenennen nur PPTX).
  `OoxmlSchema.violations` prüft PPTX, XLSX und DOCX gegen das Schema.
- `ppt-updater-cli`: picocli-Befehle `run`, `validate`, `shapes`, `test-connection`, `library`, `password`; Exit-Codes in `ExitCodes`; Sprache `--lang`/`PPT_UPDATER_LANG`,
  Hilfetexte bleiben deutsch in den Annotationen und werden beim Anzeigen übersetzt (`HelpTranslation`)
- `ppt-updater-ui`: JavaFX-Oberfläche (JavaFX 25, AtlantaFX, Ikonli); `./gradlew :ppt-updater-ui:run` startet sie,
  `:ppt-updater-ui:shadowJar` baut ein JAR mit den JavaFX-Bibliotheken für Windows **und** den Build-Rechner.
  Tests laufen headless (TestFX + Monocle) und legen Screenshots unter `ppt-updater-ui/build/screenshots/` ab.
  Aufbau wie MS Office: `Ribbon`/`RibbonGroup` (Seiten liefern ihre Gruppen über `RibbonPage`, Tastatur über
  `PageActions`), `Backstage` (Datei-Ansicht, auch Startbildschirm), `StatusBar`, `KeyTips`; Farben (Akzent
  PowerPoint-Orangerot) in `office-light.css`/`office-dark.css`, die `ThemeManager` an das AtlantaFX-Theme hängt.
  Rückfragen zu ungespeicherten Änderungen über `Dialogs.askSave` (Speichern / Nicht speichern / Abbrechen).
  Sprache: Texte im Code deutsch in `tr("…")` (`core/i18n/I18n`), englisch in `<modul>-en.txt` je Modul
  (`core-en.txt`, `cli-en.txt`, `ui-en.txt`; Text ins unterste Modul, das ihn nutzt; Paare `de:`/`en:`);
  `I18nTest` verlangt für jeden `tr`-Text eine Übersetzung mit gleichen Platzhaltern (erstes Argument nur Literal).
  Tests laufen deutsch (`-Dpptupdater.language=de`); `EnglishScreenshotsTest` erzeugt `en-*`-Screenshots für das englische Handbuch.
  SQL-Felder: `SqlEditor` (RichTextFX) mit `SqlHighlighter`.
- `ppt-updater-docs`: Dokumentationsgenerator und Doku-Tests (nicht Teil der Auslieferung)
- Passwörter: `core/secret` – Reihenfolge `passwordEnv` (Umgebungsvariable) → Windows-Anmeldeinformationsverwaltung
  (Eintrag „PPT Updater/<id>“, JNA in `WindowsCredentialStore`, nur unter Windows testbar) → ohne Passwort.
  UI-Tests nutzen `InMemorySecretStore` mit der Bezeichnung des Windows-Speichers (Screenshots).
- Abfrage-Bibliothek: `core/library` – `.sql`-Dateien mit Kommentarkopf (`LibraryQueryParser`, Schlüssel `@title.de/en`,
  `@desc.de/en`, `@source`, `@tags`, `@param`, `@column`), ID = Pfad ohne `.sql`. `bibliotheken.json` neben
  `datasources.json` (ohne Datei: Ordner `bibliothek/`) lädt `ConfigLoader.loadDataSources` als `DataSourcesConfig.library`.
  Bindings/Prüfregeln/Serie: `libraryQuery` + `arguments`; aufgelöst über `LoadedPresentation.resolveQuery` →
  `ResolvedQuery` (Parameter je Abfrage, `QueryArguments`). Beispiel: `examples/bibliothek` (Demo kopiert
  `DemoWorkspace.LIBRARY`); Tests mit eigenen Datenquellen hängen `testsupport/ExampleLibrary.of()` an. CLI `library`.
  UI: `QuerySourceEditor` (Modi Direkt/Datei/Bibliothek, Zuordnungsraster, „In Bibliothek übernehmen“ →
  `LibraryAdoption`); Dialoge in `LibraryDialogs`, aufgerufen über `Dialogs` (Tests: `TestDialogs.libraryAnswers`/`adoptAnswer`/
  `librariesAnswer`). Seite „Bibliothek“ (`LibraryView`, Strg+5, KeyTip L): Baum, Editor je `.sql`-Datei (FileStamps),
  Test, Verwendungen (`Workspace.libraryUsages`), Umbenennen mit `Workspace.renameLibraryReferences` (vor dem
  Löschen der alten Datei aufrufen), `bibliotheken.json` über `Dialogs.editLibraries`. Sprünge über `MainView`
  (`openInLibrary`, `openUsage` → `PresentationsView.openAt`). `@column` liefert Spaltenvorschläge ohne Test
  (`PresentationsView.offerLibraryColumns`); `ConfigValidator.hints` meldet nicht beschriebene Spalten als Hinweis
  (kein Fehler; `validate` und „Prüfen“).
- Arbeitsverzeichnis der Oberfläche: `core/workspace/Workspace` (`datasources.json`, `farben.json`, `praesentationen/`,
  `vorlagen/`, `ausgabe/`). CI-Farben (`ColorConfig`) lädt `ConfigLoader.loadDataSources` aus `farben.json` daneben und
  hängt sie an `DataSourcesConfig.colors` (nicht in datasources.json gespeichert); Farben im Chart setzt `ChartXml`.
  Seite „Farben“ (`ColorsView`, Strg+4) bearbeitet `farben.json`; Seiten mit Änderungen implementieren `UnsavedChanges`.

## Dokumentation – bei jedem Feature aktualisieren

Die Dokumentation (GitHub Pages: https://karlkauc.github.io/ppt-updater/, aus `docs/` auf `main`) gibt es auf
Englisch (Hauptsprache) und Deutsch. Jede Änderung an Funktionen, Optionen, Konfigurationsfeldern, Meldungen oder
Verhalten gehört in **beide** Quellen:

1. Text in `ppt-updater-docs/src/site/en.html` **und** `de.html` ergänzen (gleiche Seiten `<!--@page name | Titel-->`,
   gleiche `<h2>`/`<h3>`-Struktur). Betrifft es Datenflüsse, Sicherheit, Betrieb oder Tests, auch das IT-Handbuch
   `it-en.html`/`it-de.html`. Verweise in den Quellen bleiben einfach (`#id`, `it-en.html#id`, `de.html#id`); der
   Generator setzt die Seite ein. Startseite `landing.html` (englisch), Rahmen aller Seiten `layout.html`,
   Suche/Menü/Theme in `docs/assets/docs.js`.
2. `./gradlew docs` ausführen: erzeugt `docs/index.html`, `docs/{en,de}/*.html`, `docs/{en,de}/search-index.js` und
   `docs/images/*.png` (braucht LibreOffice Impress). Nur die Seiten ohne Screenshots: `./gradlew :ppt-updater-docs:docsPages`.
3. Erzeugte Dateien mit einchecken.

Doku-Look (`docs/assets/docs.css`) und App-Icon (`ppt-updater-ui/src/packaging/make-icons.py`, schreibt auch
`docs/assets/icon.png`/`favicon.png`) folgen den Office-Farben der Oberfläche (`office-light.css`/`office-dark.css`).
Hilfe (F1) öffnet `docs/<sprache>/user-interface.html#<anker>` (`Help.anchor`, `HelpTest` prüft die Anker).

Generierte Inhalte (Hilfetexte, Ausgaben, Protokoll, Beispieldateien) nie von Hand in `docs/` schreiben,
sondern über Marker in den Quellen: `<!--@snippet name-->`, `<!--@file name-->`, `<!--@version-->`
(siehe `DocsGenerator`). Neue Ausgaben als Snippet in `DocsGenerator.snippets` aufnehmen.

`DocsTest` lässt den Build fehlschlagen, wenn die erzeugten Seiten veraltet sind, ein Link der Seite kein Ziel hat
oder ein Befehl, eine Option, ein Konfigurationsfeld, ein Binding-Typ, ein Status oder ein Exit-Code in einer
Sprache nicht beschrieben ist. Entwicklerdoku: `DEVELOPMENT.md`.

## Zeilenenden

`.gitattributes` erzwingt LF (außer `.bat`), weil `DocsTest` die erzeugten Seiten byte-genau vergleicht –
auch auf Windows-Runnern.

## Lokale Datenbanken (Sicherheit)

Lokal gestartete PostgreSQL-Instanzen (Docker, Testcontainers, nativ) dürfen **nicht von außen erreichbar** sein
und brauchen ein **starkes Passwort**: nur an `127.0.0.1` binden (`-p 127.0.0.1:5432:5432`, nie `-p 5432:5432`;
Testcontainers veröffentlicht standardmäßig auf allen Schnittstellen), Passwort zufällig erzeugen
(z. B. `openssl rand -base64 32`), nur über Umgebungsvariable übergeben, nie committen, keine `trust`-Anmeldung,
Instanz nach den Tests stoppen.

## Konventionen

- Primary language is **English**: identifiers, comments, Javadoc, commit messages, docs (German second).
  User-facing texts: German source text in `tr("…")` (lookup key), English in `<modul>-en.txt`.
- Fehler eines Bindings werden als `BindingException` gemeldet, **bevor** etwas verändert wird (F16).
- Beispieldaten nicht von Hand ändern, sondern in `ExampleDatabase` (tägliche Kurse mit festem Startwert, alles
  Weitere daraus abgeleitet) bzw. `ExampleWorkbook`; Tests prüfen, dass eingecheckte Dateien zum Generator passen.
- Beispiel-Dateien in `examples/` sind zugleich Testdaten (Ende-zu-Ende-Tests, Doku); Konfiguration, Vorlage,
  `sample-database.sql` und Doku müssen zusammenpassen.
- Nach jedem abgeschlossenen Schritt: Build grün, dann auf Freigabe des Nutzers committen.

## Stolperfallen (POI)

- POI kennt per `addChart` neu angelegte Chart-Rahmen erst nach erneutem Einlesen der Präsentation.
- Nie `XSLFChart.saveWorkbook` aufrufen: POI schreibt die geladene Arbeitsmappe beim Speichern selbst;
  ein zweiter Aufruf hängt eine Kopie an und macht die eingebettete Datei unlesbar (`ChartBinderTest` prüft das).
- `poi-ooxml-full` statt `poi-ooxml-lite`, weil echte PowerPoint-Charts Schema-Typen nutzen, die in lite fehlen.
- Shape-Namen und Folienhintergründe lassen sich in POI nur über das XML setzen (siehe `TestDecks`, `ExampleTemplate`).
- Tabellen werden direkt im XML bearbeitet (`TableXml`), weil POIs Tabellenobjekte Zeilen zwischenspeichern.
