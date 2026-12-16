# PPT Updater

> **English:** PPT Updater fills recurring PowerPoint, Excel and Word reports with current figures from databases
> (JDBC), Excel/CSV files and REST services – texts, tables, native charts and images, in the layout of your own
> template. Windows desktop app (JavaFX) plus command line, user interface and manual in German and English
> ([manual](https://karlkauc.github.io/ppt-updater/)). Open source under the [Apache License 2.0](LICENSE).

**Wiederkehrende PowerPoint-Berichte automatisch mit aktuellen Zahlen befüllen – ohne Copy & Paste.**

Monatsreports, Fondsberichte, Kennzahlen-Übersichten: Viele Präsentationen sehen jeden Monat gleich aus, nur die Zahlen
ändern sich. Das Übertragen von Werten, Tabellen und Diagrammdaten kostet Zeit und ist fehleranfällig. PPT Updater
übernimmt diese Arbeit. Einmal eingerichtet, entsteht für jeden Stichtag mit einem Klick eine neue, vollständig
befüllte Präsentation – im Layout der eigenen Vorlage.

<p>
  <img src="docs/images/template-3.png" alt="Vorlage: Liniendiagramm mit sechs Monaten Beispieldaten" width="49%">
  <img src="docs/images/result-3.png" alt="Ergebnis: Liniendiagramm mit zwölf Monaten NAV und Benchmark" width="49%">
</p>
<p align="center"><em>Links die Vorlage mit Beispieldaten, rechts das Ergebnis eines Laufs: echtes PowerPoint-Diagramm mit den
aktuellen Werten, Farben und Legende aus der Vorlage.</em></p>

## Worum es geht

- **Das Layout bleibt in PowerPoint.** Gestaltet wird wie gewohnt in PowerPoint. Die App ersetzt nur Inhalte: Texte,
  Tabellenzellen, Diagrammdaten und Bilder. Schriften, Farben und Positionen kommen aus der Vorlage.
- **Echte PowerPoint-Diagramme.** Diagramme bleiben bearbeitbar; „Daten bearbeiten“ zeigt die neuen Werte.
- **Die Vorlage bleibt unverändert.** Jeder Lauf schreibt eine neue Datei, auf Wunsch zusätzlich als PDF.
- **Nachvollziehbar.** Zu jeder Präsentation gibt es ein Protokoll: welcher Wert aus welcher Quelle und Abfrage kam,
  wie viele Zeilen geliefert wurden, was auffällig war.
- **Robust.** Ein Fehler bei einem einzelnen Element bricht den Lauf nicht ab. Das Element bleibt wie in der Vorlage,
  das Protokoll nennt den Grund.

## Für wen

| Rolle | Aufgabe | Voraussetzung |
|---|---|---|
| **Fachbereich** | Präsentation wählen, Stichtag setzen, Lauf starten, Ergebnis und Protokoll prüfen | keine SQL-Kenntnisse |
| **Power-User** | Vorlage vorbereiten, Datenquellen und Verknüpfungen einrichten, Abfragen testen | SQL, Kenntnis der Datenmodelle |
| **IT und Betrieb** | Verteilung, Datenbankzugänge mit Leserechten, geplante Läufe | – |

## So funktioniert es

1. **Vorlage vorbereiten.** In PowerPoint erhalten die Elemente, die befüllt werden sollen, einen Namen
   (Auswahlbereich, z. B. `chart_nav` oder `tbl_key_figures`). Texte können Platzhalter wie `{asOfDate}` enthalten.
2. **Verknüpfen.** Ein Power-User legt in der App fest, welches Element mit welcher Abfrage befüllt wird. Mit
   *Abfrage testen* und der Folienvorschau lässt sich das sofort prüfen.
3. **Erzeugen.** Der Fachbereich wählt Präsentation und Stichtag und startet den Lauf. Heraus kommen die fertige
   Präsentation und das Protokoll.

![Hauptfenster von PPT Updater](docs/images/ui-main.png)

## Was befüllt werden kann

- **Texte** mit Platzhaltern in Folien, Tabellenzellen, Diagrammtiteln, Master und Sprechernotizen, mit Zahlen- und
  Datumsformaten (z. B. `{rendite:0.00%}`, `{asOfDate:MMMM yyyy}`) und Aufzählungen je Datenzeile.
- **Tabellen**, die mit den Daten wachsen oder schrumpfen, auf Wunsch über mehrere Folien verteilt, mit
  Formatregeln (z. B. negative Werte rot).
- **Diagramme** – Linien, Balken, Torten, Flächen, Blasen und mehr – mit beliebig vielen Kategorien und Reihen, festen
  CI-Farben je Reihe oder Kategorie und steuerbarer Achsenskalierung.
- **Bilder**, z. B. das Logo eines Fonds oder eine extern erzeugte Grafik.
- **Formen** als Ampel, Fortschrittsbalken oder Link.
- **Folien** abhängig von den Daten entfernen, ausblenden, verschieben oder je Datenzeile vervielfältigen
  (z. B. eine Folie je Region).
- **Manuell gepflegte Inhalte** wie Kommentare bleiben unangetastet.

## Weitere fachliche Funktionen

- **Laufparameter** wie Stichtag oder Fonds, auch relativ: `endOfMonth(-1)` ist immer der letzte Tag des Vormonats.
  Damit brauchen geplante Läufe kein festes Datum.
- **Serienlauf:** eine Präsentation je Fonds, Region oder Kunde in einem Durchgang.
- **Prüfregeln** sichern die Daten vor dem Lauf ab, z. B. „Allokation ergibt 100 %“ oder „Kennzahlen zum Stichtag
  sind geladen“. Auf Wunsch verhindert ein Befund den Lauf.
- **CI-Farben** zentral pflegen und in Diagrammen und Formatregeln über ihren Namen verwenden.
- **Ausgabe:** Dateiname mit Platzhaltern (z. B. `MonthlyReport_{fundId}_{asOfDate}.pptx`), PDF-Export,
  Dokumenteigenschaften, Kennwortschutz, Kennzeichnung als abgeschlossen.
- **Deutsch und Englisch** in Oberfläche, Meldungen und Protokoll.

## Datenquellen

- **Datenbanken** über JDBC: PostgreSQL, Oracle, SQL Server und MariaDB/MySQL sind enthalten, weitere lassen sich
  nachrüsten – z. B. DuckDB, um CSV- und Parquet-Dateien direkt mit SQL auszuwerten.
- **Excel- und CSV-Dateien**, z. B. Planungsmappen oder Exporte aus anderen Systemen: Blätter und Excel-Tabellen
  werden wie Datenbanktabellen abgefragt.
- **REST-Schnittstellen** mit JSON-Antworten, z. B. interne Kennzahlen-Services; Stichtag oder Fonds werden in die
  Adresse eingesetzt.
- **Feste Werte** direkt in der Konfiguration, z. B. Zielwerte, Schwellen oder Kommentare, die in keiner Datenbank
  stehen.

Zugriffe sind ausschließlich lesend. Passwörter stehen nie in Konfigurationsdateien, sondern verschlüsselt in der
Windows-Anmeldeinformationsverwaltung oder in Umgebungsvariablen.

## Oberfläche und Automatisierung

Die Oberfläche ist an Microsoft Office angelehnt (Menüband, Datei-Ansicht, Tastenkürzel, helles und dunkles Design).
Für Batch-Betrieb und Windows-Aufgabenplanung gibt es dieselben Läufe über die Kommandozeile.

<p>
  <img src="docs/images/ui-presentations-bindings.png" alt="Verknüpfung eines Diagramms mit Abfrage und Datenvorschau" width="49%">
  <img src="docs/images/ui-run-result.png" alt="Ergebnis eines Laufs mit Protokoll je Element" width="49%">
</p>

## Installation

Für Windows gibt es einen Installer (`.msi`, ohne Administratorrechte) und eine portable ZIP-Datei, beide mit
eingebautem Java. Die Pakete stehen unter [Releases](../../releases). Eine Demo mit Beispielvorlage,
Beispieldatenbank und Excel-Mappe lässt sich direkt in der App starten (*Demo ausprobieren*).

## Dokumentation

- **Anwenderhandbuch:** [Deutsch](https://karlkauc.github.io/ppt-updater/de/) · [English](https://karlkauc.github.io/ppt-updater/en/) – Bedienung, Konfiguration, alle
  Verknüpfungsarten, Formate, Meldungen und häufige Fragen. Die Seiten liegen im Ordner `docs/` und werden im Browser
  geöffnet (z. B. nach dem Herunterladen oder Klonen des Repositorys).
- **Technische Dokumentation:** [DEVELOPMENT.md](DEVELOPMENT.md) – Aufbau, Bauen und Testen, Pakete, Freigabe
  und Konventionen.

## Mitmachen

Fehlermeldungen, Ideen und Pull Requests sind willkommen. Bauen, Testen und Konventionen beschreibt
[CONTRIBUTING.md](CONTRIBUTING.md); Sicherheitslücken bitte vertraulich melden, siehe [SECURITY.md](SECURITY.md).

## Lizenz

PPT Updater steht unter der [Apache License 2.0](LICENSE), siehe auch [NOTICE](NOTICE). Mitgelieferte Bibliotheken
behalten ihre eigenen Lizenzen; die vollständige Liste mit Stückliste (SBOM) zeigt die App unter *Datei → Info* und
liegt im Ordner `licenses` des Programmverzeichnisses. Der enthaltene Oracle-JDBC-Treiber steht unter den
*Oracle Free Use Terms and Conditions*: Er darf frei genutzt und weitergegeben werden, ist aber selbst nicht Open Source.
