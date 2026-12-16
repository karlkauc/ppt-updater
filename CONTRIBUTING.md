# Mitmachen / Contributing

*English below.*

Danke für dein Interesse an PPT Updater! Fehlermeldungen, Ideen und Pull Requests sind willkommen.

## Fehler melden und Ideen

- Über [Issues](../../issues) mit der passenden Vorlage. Bitte Version (*Datei → Info*), Betriebssystem, Schritte zum
  Nachstellen und – wenn möglich – das Protokoll `<ausgabe>.report.json` angeben.
- **Keine echten Daten, Präsentationen, Zugangsdaten oder Verbindungs-URLs** in Issues hochladen. Ein kleines
  Beispiel mit erfundenen Daten genügt, etwa auf Basis von `examples/`.
- Sicherheitslücken nicht öffentlich melden, sondern wie in [SECURITY.md](SECURITY.md) beschrieben.

## Entwickeln

Voraussetzung: JDK 25 (Temurin; Gradle lädt es bei Bedarf). Die Pakete selbst werden unter Windows gebaut.

```
./gradlew build                     # alles inkl. Tests, SpotBugs, Lizenz- und Doku-Prüfung
./gradlew :ppt-updater-ui:run       # Oberfläche starten
./gradlew docs                      # Handbuch und Screenshots neu erzeugen (braucht LibreOffice Impress)
```

Aufbau, Pakete und Freigabe beschreibt [DEVELOPMENT.md](DEVELOPMENT.md) (englisch).

## Konventionen

- Bezeichner, Kommentare, Javadoc und Commit-Messages auf Englisch; Meldungen für Anwender zweisprachig (siehe unten).
- Texte der Oberfläche stehen deutsch in `tr("…")`, die englische Übersetzung in `<modul>-en.txt`
  (`I18nTest` prüft beides).
- Jede Änderung an Funktionen, Optionen oder Meldungen gehört in das Handbuch **beider** Sprachen
  (`ppt-updater-docs/src/site/de.html`, `en.html`); danach `./gradlew docs` und die erzeugten Dateien mit einchecken.
- Beispieldaten nicht von Hand ändern, sondern über die Generatoren (`ExampleDatabase`, `ExampleWorkbook`, …).
- Neue Bibliotheken nur mit einer Lizenz aus `config/licenses/allowed-licenses.txt`.
- Vor dem Pull Request: `./gradlew build` grün.

## Lizenz der Beiträge

Mit einem Beitrag stimmst du zu, dass er unter der [Apache License 2.0](LICENSE) des Projekts steht
(Abschnitt 5 der Lizenz).

---

## English

Thank you for your interest in PPT Updater! Bug reports, ideas and pull requests are welcome.

- Report bugs and ideas via [Issues](../../issues). Include the version (*File → About*), operating system, steps
  to reproduce and, if possible, the run log `<output>.report.json`. **Never upload real data, presentations,
  credentials or connection URLs** – a small example with made-up data is enough.
- Report security issues privately as described in [SECURITY.md](SECURITY.md).
- Build with JDK 25: `./gradlew build` must pass before a pull request. Architecture and release process:
  [DEVELOPMENT.md](DEVELOPMENT.md).
- Conventions: identifiers, comments, Javadoc and commit messages in English; UI texts in German in
  `tr("…")` with the English translation in `<module>-en.txt`; every change to features or messages goes into the
  manual in both languages (`ppt-updater-docs/src/site/en.html`, `de.html`, then `./gradlew docs`).
- Contributions are licensed under the project's [Apache License 2.0](LICENSE) (section 5).
