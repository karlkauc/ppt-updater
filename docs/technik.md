# PPT Updater – Technische Dokumentation

Fachlicher Überblick: [README](../README.md). Anwenderhandbuch: [Deutsch](de.html) · [English](en.html).

## Überblick

PPT Updater befüllt PowerPoint-Vorlagen über benannte Shapes aus Datenquellen. Die Engine liest die Vorlage mit
Apache POI, führt je Binding eine lesende SQL-Abfrage aus und ersetzt Texte, Tabellen, Chartdaten, Bilder und Formen.
Das Ergebnis ist eine neue `.pptx` (optional PDF über LibreOffice) und ein JSON-Protokoll.

- **Sprache und Plattform:** Java 25, JavaFX 25 (beide LTS), Gradle Wrapper. Zielplattform ist Windows.
- **Versionen der Abhängigkeiten:** `gradle/libs.versions.toml`; gemeinsame Build-Einstellungen in `buildSrc`.
- **Version der App:** nur in `gradle.properties` (`version=…`).

## Module

| Modul | Inhalt |
|---|---|
| `ppt-updater-core` | Konfiguration (`config`), Datenquellen (`data`), Binder (`binding`), POI-Helfer (`pptx`), Lauf und Protokoll (`run`), Engine `PptUpdater`. Ohne Oberfläche, einzeln testbar. |
| `ppt-updater-cli` | Kommandozeile mit picocli: `run`, `validate`, `shapes`, `test-connection`, `password`. Exit-Codes in `ExitCodes`. |
| `ppt-updater-ui` | JavaFX-Oberfläche im Office-Stil (AtlantaFX, Ikonli, RichtextFX): Menüband, Datei-Ansicht, Statusleiste, KeyTips. |
| `ppt-updater-docs` | Generator und Tests für das Anwenderhandbuch; nicht Teil der Auslieferung. |

### Datenquellen

Alle Quellen implementieren `DataSourceConnector` (Abfrage mit `:parameter`, Vorschau, Abbruch, Verbindungstest,
Tabellenliste). `Connectors.create` wählt je `type` der Datenquelle:

- `jdbc` (Standard): `JdbcConnector`. Verbindungen sind schreibgeschützt, Autocommit ist aus. Es werden nur einzelne
  `SELECT`/`WITH`-Abfragen ausgeführt (`ReadOnlySql`), JDBC-URLs werden geprüft (`JdbcUrls`). Treiber, die
  `setReadOnly` ablehnen (z. B. DuckDB), werden mit einem Hinweis im Log trotzdem verwendet. Eigene Treiber kommen
  als JAR in den Ordner `treiber` neben `datasources.json` (`DriverFolder`).
- `excel`, `csv`, `rest`, `inline` (Dateien, HTTP-Schnittstellen und feste Werte): `TabularConnector` lädt die
  Tabellen über einen `TableLoader` (`ExcelLoader` mit POI, `CsvLoader`, `RestLoader` mit `java.net.http` und Jackson,
  feste Werte aus der Konfiguration) mit `H2TableWriter` in eine
  H2-Datenbank im Speicher (Spaltentypen werden abgeleitet, Namen bereinigt). Danach laufen die Abfragen über einen
  inneren `JdbcConnector`. Weitere Quelltypen ohne eigene Datenbank hängen sich hier an.

`RestLoader` lädt je Abfrage nur die Endpunkte, deren Tabellenname in der SQL vorkommt, mit eingesetzten
Laufparametern; Weiterleitungen werden nicht verfolgt. Tests laufen gegen `com.sun.net.httpserver.HttpServer` auf
`127.0.0.1`.

`DataSources` hält je Datenquelle bis zu `maxConnections` Verbindungen pro Lauf. Quellen ohne JDBC nutzen immer genau
eine Verbindung.

### Passwörter

`core/secret`, Reihenfolge: `passwordEnv` (Umgebungsvariable) → Windows-Anmeldeinformationsverwaltung (Eintrag
„PPT Updater/&lt;id&gt;“, JNA in `WindowsCredentialStore`) → ohne Passwort.

### Sprachen

Texte stehen im Code deutsch in `tr("…")` (`core/i18n/I18n`), die englischen Texte in `<modul>-en.txt` je Modul.
`I18nTest` verlangt für jeden Text eine Übersetzung mit gleichen Platzhaltern.

## Bauen und testen

```
./gradlew build                              # alles inkl. Tests, SpotBugs und Doku-Prüfung
./gradlew :ppt-updater-cli:shadowJar         # ausführbares JAR der Kommandozeile
./gradlew :ppt-updater-ui:run                # Oberfläche starten
./gradlew :ppt-updater-core:exampleTemplate  # examples/Monatsreport_Template.pptx neu erzeugen
./gradlew :ppt-updater-core:exampleWorkbook  # examples/beispiel-risiko.xlsx (Demo-Datenquelle risiko) neu erzeugen
./gradlew docs                               # Anwenderhandbuch (DE/EN) inkl. Screenshots neu erzeugen
./gradlew test jacocoTestReport              # Testabdeckung (build/reports/jacoco)
./gradlew dependencyUpdates                  # neuere Versionen der Abhängigkeiten anzeigen
scripts/postgres-test.sh                     # Integrationstest gegen PostgreSQL in Docker
```

- **Toolchain:** Gradle lädt bei Bedarf ein Temurin-JDK 25 (foojay). JDKs mit eingebautem JavaFX (z. B. Liberica
  „full“) sind ausgeschlossen, weil sie die JavaFX-Bibliotheken der Oberfläche verdecken würden.
- **Oberflächentests** laufen headless (TestFX, Monocle) und legen Screenshots unter
  `ppt-updater-ui/build/screenshots/` ab. Tests laufen deutsch; `EnglishScreenshotsTest` erzeugt die englischen
  Screenshots.
- **SpotBugs** läuft in `build` und bricht bei neuen Funden ab. Begründete Ausnahmen stehen in
  `config/spotbugs/exclude.xml`.
- **PostgreSQL-Test:** `scripts/postgres-test.sh` startet einen Container nur auf `127.0.0.1` mit Zufallspasswort,
  führt `PostgresIT` aus und entfernt den Container wieder.
- **Beispieldateien** in `examples/` sind zugleich Testdaten für Ende-zu-Ende-Tests und Doku.

## Windows-Pakete

```
./gradlew :ppt-updater-ui:packageApp         # Programmverzeichnis mit eingebautem Java (jpackage)
./gradlew :ppt-updater-ui:jlinkRuntime       # schlanke Java-Laufzeit (jlink)
./gradlew :ppt-updater-ui:packageInstaller   # MSI (nur unter Windows, WiX 3)
./gradlew :ppt-updater-ui:packagePortable    # Portable-ZIP
./gradlew :ppt-updater-ui:packageWindows     # alles zusammen; unter Windows auch bauen-windows.bat
```

Die Pakete enthalten eine eigene jlink-Laufzeit mit den Modulen aus `runtimeModules` in
`ppt-updater-ui/build.gradle.kts` und den Locales `de,en` (`-PruntimeLocales=…`, `-Pruntime=full` für die volle
Laufzeit). `checkRuntimeModules` prüft mit jdeps, ob ein Modul fehlt. Das Paket-JAR enthält nur die nativen
Bibliotheken der Build-Plattform.

## Freigabe

1. Schwachstellen-Scan: `NVD_API_KEY=… ./gradlew securityCheck` (OWASP Dependency-Check, bricht ab CVSS 7 ab;
   Bericht `ppt-updater-ui/build/reports/dependency-check-report.html`). Funde durch neuere Versionen beheben oder,
   wenn sie PPT Updater nachweislich nicht betreffen, befristet mit Begründung in
   `config/dependency-check/suppressions.xml` aufnehmen. Der NVD-Schlüssel ist kostenlos
   (https://nvd.nist.gov/developers/request-an-api-key) und kommt nie ins Repository.
2. In `gradle.properties` die Version ohne `-SNAPSHOT` setzen, `./gradlew docs` ausführen, committen.
   Optional lokal `./gradlew testNachweis` (Testnachweis in `build/testnachweis`, Teil des Pakets);
   `windows.yml` erzeugt ihn für die Release-Pakete selbst.
3. Tag setzen und hochladen: `git tag v<version> && git push origin v<version>`. Der Workflow `windows.yml` baut MSI
   und portable ZIP und legt ein GitHub-Release an (signiert, wenn `WINDOWS_SIGNING_CERT` und
   `WINDOWS_SIGNING_PASSWORD` hinterlegt sind).
4. Danach die nächste Entwicklungsversion setzen, z. B. `1.1.0-SNAPSHOT`.

## Lizenz

Eigener Code steht unter der Apache License 2.0 (`LICENSE`, `NOTICE` im Wurzelordner). Beide Dateien gehen in die
JARs (`META-INF/LICENSE`, `META-INF/NOTICE`) und als `PPT-Updater-LICENSE.txt` und `PPT-Updater-NOTICE.txt` in den
Ordner `lizenzen` des Pakets (dort ist `NOTICE.txt` die Sammlung der Bibliotheken). Neue Bibliotheken brauchen eine Lizenz aus
`config/licenses/allowed-licenses.txt` (Prüfung `thirdPartyLicenses` in `build`); die Liste enthält nur Lizenzen, die
sich mit Apache-2.0 und der Weitergabe als Binärpaket vertragen.

`ci.yml` baut und testet bei jedem Push auf `main` und bei Pull Requests; `windows.yml` läuft bei Versions-Tags und
auf Knopfdruck. Vor jedem Commit wird trotzdem lokal mit `./gradlew build` geprüft.

## Anwenderhandbuch pflegen

Quellen sind `docs/src/de.html` und `docs/src/en.html` mit gleicher Struktur. `./gradlew docs` erzeugt daraus
`docs/de.html`, `docs/en.html` und `docs/images/*.png` (braucht LibreOffice Impress). Generierte Inhalte wie
Hilfetexte, Ausgaben und Beispieldateien kommen über Marker (`<!--@snippet name-->`, `<!--@file name-->`,
`<!--@version-->`) aus dem `DocsGenerator`, nie von Hand.

`DocsTest` lässt den Build fehlschlagen, wenn die erzeugten Seiten veraltet sind oder ein Befehl, eine Option, ein
Konfigurationsfeld, ein Typ, ein Status oder ein Exit-Code in einer Sprache nicht beschrieben ist. `.gitattributes`
erzwingt LF, weil der Vergleich byte-genau ist.

## Konventionen

- Meldungen für Anwender, Kommentare und Javadoc auf Deutsch; Bezeichner im Code auf Englisch.
- Fehler eines Bindings werden als `BindingException` gemeldet, bevor etwas verändert wird.
- Jede Änderung an Funktionen, Optionen, Konfigurationsfeldern oder Meldungen gehört in beide Sprachen des Handbuchs.

## Stolperfallen mit Apache POI

- Per `addChart` neu angelegte Chart-Rahmen kennt POI erst nach erneutem Einlesen der Präsentation.
- Nie `XSLFChart.saveWorkbook` aufrufen: POI schreibt die Arbeitsmappe beim Speichern selbst; ein zweiter Aufruf macht
  die eingebettete Datei unlesbar.
- `poi-ooxml-full` statt `poi-ooxml-lite`, weil echte PowerPoint-Charts Schema-Typen nutzen, die in lite fehlen.
- Shape-Namen und Folienhintergründe lassen sich nur über das XML setzen; Tabellen werden direkt im XML bearbeitet
  (`TableXml`), weil POIs Tabellenobjekte Zeilen zwischenspeichern.
