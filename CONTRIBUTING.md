# Contributing

Thank you for your interest in PPT Updater! Bug reports, ideas and pull requests are welcome.
*Deutsch: siehe unten.*

## Reporting bugs and ideas

- Use [Issues](../../issues) with the matching template. Please include the version (*File → About*), the operating
  system, steps to reproduce and – if possible – the run report `<output>.report.json`.
- **Never upload real data, presentations, credentials or connection URLs.** A small example with made-up data is
  enough, e.g. based on `examples/`.
- Do not report security issues publicly; follow [SECURITY.md](SECURITY.md).

## Development

Prerequisite: any JDK 17 or newer to start Gradle. The build itself runs on Temurin 25, which Gradle downloads if
needed (also for the Gradle daemon, see `gradle/gradle-daemon-jvm.properties`). The packages are built on Windows.

```
./gradlew build                     # everything incl. tests, SpotBugs, license and documentation checks
./gradlew :ppt-updater-ui:run       # start the user interface
./gradlew docs                      # regenerate the manual and screenshots (needs LibreOffice Impress)
```

Architecture, packages and release are described in [DEVELOPMENT.md](DEVELOPMENT.md).

## Conventions

- Identifiers, comments, Javadoc and commit messages in English.
- Texts of the user interface are written in German in `tr("…")` (the German text is the lookup key); the English
  translation goes into `<module>-en.txt` (`I18nTest` checks both).
- Every change to features, options or messages goes into the manual in **both** languages
  (`ppt-updater-docs/src/site/en.html` and `de.html`); then run `./gradlew docs` and commit the generated files.
- Do not edit example data by hand; use the generators (`ExampleDatabase`, `ExampleWorkbook`, …).
- New libraries only with a license listed in `config/licenses/allowed-licenses.txt`.
- Before a pull request: `./gradlew build` passes.

## License of contributions

By contributing you agree that your contribution is licensed under the project's [Apache License 2.0](LICENSE)
(section 5 of the license).

---

## Deutsch

Fehlermeldungen, Ideen und Pull Requests sind willkommen – gern auch auf Deutsch.

- Fehler und Ideen über [Issues](../../issues) melden, mit Version (*Datei → Info*), Betriebssystem, Schritten zum
  Nachstellen und wenn möglich dem Protokoll `<ausgabe>.report.json`. **Keine echten Daten, Präsentationen,
  Zugangsdaten oder Verbindungs-URLs** hochladen.
- Sicherheitslücken vertraulich melden, siehe [SECURITY.md](SECURITY.md).
- Vor einem Pull Request muss `./gradlew build` grün sein. Konventionen wie oben: Code, Kommentare und
  Commit-Messages englisch, Texte der Oberfläche deutsch in `tr("…")` mit Übersetzung in `<modul>-en.txt`, Handbuch
  in beiden Sprachen.
- Beiträge stehen unter der [Apache License 2.0](LICENSE) des Projekts.
